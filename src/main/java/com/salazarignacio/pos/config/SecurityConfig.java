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
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.service.AutorizacionService;
import com.salazarignacio.pos.service.PermisoService;
import com.salazarignacio.pos.service.SinPermisoException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import com.salazarignacio.pos.service.UsuarioService;
import org.springframework.security.core.Authentication;

/**
 * La API funciona como demo pública de solo lectura:
 * cualquiera puede consultar (GET) y usar la IA con un límite de uso,
 * pero crear, editar, borrar o vender requiere iniciar sesión (token JWT).
 *
 * Roles:
 * - ADMIN: todo, siempre.
 * - ENCARGADO y CAJERO: lo que el administrador les habilite (ver Accion y PermisoService).
 *   Las rutas de acciones configurables se controlan acá con permiso(...); las operaciones de caja que
 *   pueden ir "con autorización" (descuentos, retiros, anulaciones...) se controlan en cada servicio.
 * - Usuarios, permisos, datos del negocio y facturación: siempre solo ADMIN.
 * El rol y los permisos se leen en cada pedido, así un cambio del administrador vale al instante.
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    private static final String ADMIN = Usuario.ADMIN;
    private static final String ENCARGADO = Usuario.ENCARGADO;
    private static final String CAJERO = Usuario.CAJERO;
    private static final String[] TODOS = {ADMIN, ENCARGADO, CAJERO};

    /** Rol del usuario del pedido (según el rol actual, leído de la base en cada pedido), o null. */
    public static String rolDe(Authentication auth) {
        if (auth == null) {
            return null;
        }
        return auth.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .findFirst()
                .orElse(null);
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UsuarioService usuarioService, PermisoService permisos,
            @Value("${app.ventas-publicas:false}") boolean ventasPublicas) throws Exception {
        // Una ruta que se habilita según los permisos configurados (el administrador siempre pasa)
        java.util.function.Function<Accion, AuthorizationManager<RequestAuthorizationContext>> permiso =
                accion -> (quien, ctx) -> new AuthorizationDecision(permisos.permitido(rolDe(quien.get()), accion));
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
                        // Un administrador o encargado autoriza en la caja (con su usuario y contraseña) algo que pide otro
                        .requestMatchers(HttpMethod.POST, "/api/auth/autorizar").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.POST, "/api/ia/**").permitAll() // con límite de uso, ver IaService
                        // Usuarios y permisos: solo un administrador (va antes del GET público).
                        // Cada uno sí puede consultar sus propios permisos, para que la app muestre lo que corresponde.
                        .requestMatchers("/api/usuarios/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/permisos/mios").hasAnyRole(TODOS)
                        .requestMatchers("/api/permisos/**").hasRole(ADMIN)
                        // Estado de las copias de seguridad (dónde están y si fallaron): solo un administrador
                        .requestMatchers("/api/backups/**").hasRole(ADMIN)
                        // Caja: cada usuario maneja la suya; ver las de todos y cerrar la de otro, según permisos
                        .requestMatchers(HttpMethod.GET, "/api/turnos/actual").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.POST, "/api/turnos", "/api/turnos/actual/**").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.POST, "/api/turnos/*/cierre").access(permiso.apply(Accion.CAJA_CERRAR_OTRA))
                        .requestMatchers(HttpMethod.GET, "/api/turnos", "/api/turnos/**").access(permiso.apply(Accion.CAJAS_VER))
                        .requestMatchers("/api/turnos/**").hasRole(ADMIN)
                        // Factura electrónica: la caja reintenta una factura y busca clientes; el resto es de administrador
                        .requestMatchers(HttpMethod.POST, "/api/facturacion/comprobantes/*/reintentar").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.GET, "/api/facturacion/clientes", "/api/facturacion/condiciones")
                        .hasAnyRole(TODOS)
                        .requestMatchers("/api/facturacion/**").hasRole(ADMIN)
                        // Control de stock (entradas, conteos y movimientos): según permisos, nunca público
                        .requestMatchers(HttpMethod.POST, "/api/stock/entradas").access(permiso.apply(Accion.STOCK_ENTRADA))
                        .requestMatchers(HttpMethod.POST, "/api/stock/conteos").access(permiso.apply(Accion.STOCK_CONTEO))
                        .requestMatchers(HttpMethod.GET, "/api/stock/**").access(permiso.apply(Accion.STOCK_VER))
                        .requestMatchers("/api/stock/**").hasRole(ADMIN)
                        // Clientes de fiado (nombre, teléfono y deuda): solo con sesión, nunca públicos
                        .requestMatchers(HttpMethod.GET, "/api/clientes/**").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.GET, "/api/ventas/**")
                        .access((quien, ctx) -> new AuthorizationDecision(
                                ventasPublicas || permisos.permitido(rolDe(quien.get()), Accion.VENTAS_VER)))
                        // Conciliación de tarjetas, QR y transferencias: verla con el permiso de ver ventas;
                        // cargar lo que dice el posnet o la billetera, solo un administrador
                        .requestMatchers(HttpMethod.GET, "/api/conciliacion")
                        .access(permiso.apply(Accion.VENTAS_VER))
                        .requestMatchers("/api/conciliacion", "/api/conciliacion/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/**").permitAll()
                        // Productos que se sacaron del carrito o carritos cancelados: los registra la caja
                        .requestMatchers(HttpMethod.POST, "/api/anulaciones").hasAnyRole(TODOS)
                        // Lo que se hace en la caja: vender, anular, fiar (creando el cliente) y cobrar fiado.
                        // Descuentos, anulaciones y clientes nuevos se controlan en el servicio (pueden ir con autorización).
                        .requestMatchers(HttpMethod.POST, "/api/ventas", "/api/ventas/*/anular").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.POST, "/api/clientes").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.POST, "/api/clientes/*/pagos").hasAnyRole(TODOS)
                        .requestMatchers(HttpMethod.PUT, "/api/clientes/**").access(permiso.apply(Accion.CLIENTE_EDITAR))
                        .requestMatchers(HttpMethod.DELETE, "/api/clientes/**").access(permiso.apply(Accion.CLIENTE_EDITAR))
                        // Proveedores y productos: según permisos
                        .requestMatchers(HttpMethod.POST, "/api/proveedores").access(permiso.apply(Accion.PROVEEDOR_CREAR))
                        .requestMatchers(HttpMethod.PUT, "/api/proveedores/**").access(permiso.apply(Accion.PROVEEDOR_EDITAR))
                        .requestMatchers(HttpMethod.DELETE, "/api/proveedores/**").access(permiso.apply(Accion.PROVEEDOR_EDITAR))
                        .requestMatchers(HttpMethod.POST, "/api/productos", "/api/productos/importar").access(permiso.apply(Accion.PRODUCTO_EDITAR))
                        .requestMatchers(HttpMethod.PUT, "/api/productos/**").access(permiso.apply(Accion.PRODUCTO_EDITAR))
                        .requestMatchers(HttpMethod.DELETE, "/api/productos/**").access(permiso.apply(Accion.PRODUCTO_BORRAR))
                        .anyRequest().hasRole(ADMIN))
                .exceptionHandling(e -> e.accessDeniedHandler((req, res, ex) -> {
                    // 403 con el mismo formato que los servicios, para que la app muestre un mensaje claro
                    res.setStatus(403);
                    res.setContentType("application/json;charset=UTF-8");
                    res.getWriter().write("{\"codigo\":\"" + SinPermisoException.CODIGO
                            + "\",\"error\":\"No tenés permiso para hacer esto.\"}");
                }))
                .oauth2ResourceServer(o -> o.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    // Sin rol (usuario desactivado o borrado) el token sigue siendo válido pero no habilita nada.
                    // Una autorización de la caja no es una sesión: tampoco habilita nada.
                    String rol = AutorizacionService.esAutorizacion(token) ? null : usuarioService.rolActual(token.getSubject());
                    List<SimpleGrantedAuthority> roles = rol == null
                            ? List.of()
                            : List.of(new SimpleGrantedAuthority("ROLE_" + rol));
                    return new JwtAuthenticationToken(token, roles, token.getSubject());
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
        // El navegador recuerda 2 horas (el máximo de Chrome) que puede hacer estos pedidos. Sin esto repite la
        // consulta previa (OPTIONS) cada 5 segundos: una ida y vuelta extra al servidor en casi cada clic.
        config.setMaxAge(7200L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
