package com.salazarignacio.pos.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import com.salazarignacio.pos.dao.UsuarioDAO;
import com.salazarignacio.pos.model.Usuario;
import com.salazarignacio.pos.service.AutorizacionService;
import com.salazarignacio.pos.service.UsuarioService;
import org.springframework.security.core.Authentication;

/**
 * La API funciona como demo pública de solo lectura:
 * cualquiera puede consultar (GET) y usar la IA con un límite de uso,
 * pero crear, editar, borrar o vender requiere iniciar sesión (token JWT).
 *
 * Roles:
 * - CAJERO: vende, fía y registra pagos de fiado.
 * - ADMIN: todo lo demás (productos, proveedores, clientes, usuarios, datos del negocio).
 * El rol se lee de la base en cada pedido, así desactivar a un cajero vale al instante.
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    private static final String ADMIN = Usuario.ADMIN;
    private static final String CAJERO = Usuario.CAJERO;

    /** ¿El usuario del pedido es administrador? (según el rol actual, leído de la base en cada pedido) */
    public static boolean esAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + ADMIN));
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UsuarioService usuarioService,
            @Value("${app.ventas-publicas:false}") boolean ventasPublicas) throws Exception {
        // Ventas y cajas son privadas: si un cajero pudiera ver las ventas del día, sabría cuánto efectivo
        // "debería haber" y el cierre ciego no serviría. VENTAS_PUBLICAS=true las deja abiertas (demo).
        http
                .cors(cors -> {})
                // Sin cookies ni sesión: el token viaja en el header Authorization, así que CSRF no aplica
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Spring manda los errores a /error: si no se permite, cualquier error llega como 401
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        // Un administrador autoriza en la caja (con su usuario y contraseña) algo que pide un cajero
                        .requestMatchers(HttpMethod.POST, "/api/auth/autorizar").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers(HttpMethod.POST, "/api/ia/**").permitAll() // con límite de uso, ver IaService
                        // Los usuarios solo los ve y los maneja un administrador (va antes del GET público)
                        .requestMatchers("/api/usuarios/**").hasRole(ADMIN)
                        // Caja: cada usuario maneja la suya; ver todas o cerrar la de otro es de administrador
                        .requestMatchers(HttpMethod.GET, "/api/turnos/actual").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers(HttpMethod.POST, "/api/turnos", "/api/turnos/actual/**").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers("/api/turnos/**").hasRole(ADMIN)
                        // Factura electrónica: la caja reintenta una factura y busca clientes; el resto es de administrador
                        .requestMatchers(HttpMethod.POST, "/api/facturacion/comprobantes/*/reintentar").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers(HttpMethod.GET, "/api/facturacion/clientes", "/api/facturacion/condiciones")
                        .hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers("/api/facturacion/**").hasRole(ADMIN)
                        // Control de stock (movimientos, entradas y conteos): solo administradores
                        .requestMatchers("/api/stock/**").hasRole(ADMIN)
                        // Clientes de fiado (nombre, teléfono y deuda): solo con sesión, nunca públicos
                        .requestMatchers(HttpMethod.GET, "/api/clientes/**").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers(HttpMethod.GET, "/api/ventas/**")
                        .access((quien, ctx) -> new org.springframework.security.authorization.AuthorizationDecision(
                                ventasPublicas || esAdmin(quien.get())))
                        .requestMatchers(HttpMethod.GET, "/api/**").permitAll()
                        // Productos que se sacaron del carrito o carritos cancelados: los registra la caja
                        .requestMatchers(HttpMethod.POST, "/api/anulaciones").hasAnyRole(ADMIN, CAJERO)
                        // Lo que hace un cajero en la caja: vender, fiar (creando el cliente si no existe) y cobrar fiado
                        .requestMatchers(HttpMethod.POST, "/api/ventas").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers(HttpMethod.POST, "/api/clientes").hasAnyRole(ADMIN, CAJERO)
                        .requestMatchers(HttpMethod.POST, "/api/clientes/*/pagos").hasAnyRole(ADMIN, CAJERO)
                        // Un cajero puede dar de alta un proveedor (por ejemplo, al recibir mercadería);
                        // editarlo o borrarlo sigue siendo de administrador
                        .requestMatchers(HttpMethod.POST, "/api/proveedores").hasAnyRole(ADMIN, CAJERO)
                        .anyRequest().hasRole(ADMIN))
                .oauth2ResourceServer(o -> o.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    // Sin rol (usuario desactivado o borrado) el token sigue siendo válido pero no habilita nada.
                    // Una autorización de administrador no es una sesión: tampoco habilita nada.
                    String rol = AutorizacionService.esAutorizacion(token) ? null : usuarioService.rolActual(token.getSubject());
                    List<SimpleGrantedAuthority> permisos = rol == null
                            ? List.of()
                            : List.of(new SimpleGrantedAuthority("ROLE_" + rol));
                    return new JwtAuthenticationToken(token, permisos, token.getSubject());
                })));
        return http.build();
    }

    @Bean
    public SecretKey jwtKey(@Value("${app.auth.jwt-secret:}") String secreto) {
        byte[] bytes;
        if (secreto == null || secreto.isBlank()) {
            bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            log.warn("JWT_SECRET no está definido: se generó una clave temporal. Los tokens dejan de valer al reiniciar.");
        } else {
            bytes = secreto.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                throw new IllegalStateException("JWT_SECRET tiene que tener al menos 32 caracteres");
            }
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtKey));
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtKey) {
        return NimbusJwtDecoder.withSecretKey(jwtKey).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Login: el administrador principal (ADMIN_USER / ADMIN_PASSWORD) o un usuario activo de la base.
     */
    @Bean
    public UserDetailsService usuarios(
            @Value("${app.auth.username}") String usuario,
            @Value("${app.auth.password:}") String contrasena,
            PasswordEncoder encoder,
            UsuarioService usuarioService) {
        if (contrasena == null || contrasena.isBlank()) {
            byte[] azar = new byte[12];
            new SecureRandom().nextBytes(azar);
            contrasena = Base64.getUrlEncoder().withoutPadding().encodeToString(azar);
            log.warn("ADMIN_PASSWORD no está definida. Contraseña temporal para '{}': {}", usuario, contrasena);
        }
        String hashPrincipal = encoder.encode(contrasena);
        return nombre -> {
            // Siempre un objeto nuevo: Spring borra la contraseña del usuario después de cada login
            if (usuarioService.esAdminPrincipal(nombre)) {
                return User.withUsername(usuario).password(hashPrincipal).roles(ADMIN).build();
            }
            UsuarioDAO.ConHash u = usuarioService.buscarParaLogin(nombre);
            if (u == null) {
                throw new UsernameNotFoundException("No existe el usuario");
            }
            return User.withUsername(u.usuario().getNombre())
                    .password(u.hash())
                    .roles(u.usuario().getRol())
                    .disabled(!Boolean.TRUE.equals(u.usuario().getActivo()))
                    .build();
        };
    }

    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService usuarios, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(usuarios);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.origins}") String origenes) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(Arrays.stream(origenes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
