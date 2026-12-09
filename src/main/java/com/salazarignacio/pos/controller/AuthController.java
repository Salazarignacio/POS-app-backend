package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.config.LimiteDeUso;
import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.service.AutorizacionService;
import com.salazarignacio.pos.service.PermisoService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(String usuario, String contrasena) {}

    private final AuthenticationManager authManager;
    private final JwtEncoder jwtEncoder;
    private final Duration duracion;
    // Frena a quien intente adivinar la contraseña: 5 intentos por minuto por IP
    private final LimiteDeUso intentos = new LimiteDeUso(5);
    private final LimiteDeUso intentosAutorizar = new LimiteDeUso(5);
    private final AutorizacionService autorizacionService;
    private final PermisoService permisos;

    public AuthController(AuthenticationManager authManager, JwtEncoder jwtEncoder,
            @Value("${app.auth.token-hours:12}") long horas, AutorizacionService autorizacionService,
            PermisoService permisos) {
        this.autorizacionService = autorizacionService;
        this.permisos = permisos;
        this.authManager = authManager;
        this.jwtEncoder = jwtEncoder;
        this.duracion = Duration.ofHours(horas);
    }

    /** Valida usuario y contraseña y devuelve un token JWT para mandar en el header Authorization. */
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest request) {
        if (!intentos.permitir(LimiteDeUso.ipDe(request))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Demasiados intentos. Esperá un minuto y probá de nuevo."));
        }
        if (req == null || req.usuario() == null || req.contrasena() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faltan usuario o contraseña"));
        }
        Authentication auth;
        try {
            auth = authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.usuario().trim(), req.contrasena()));
        } catch (DisabledException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Este usuario está desactivado. Pedile al administrador que lo active."));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Usuario o contraseña incorrectos"));
        }

        Instant ahora = Instant.now();
        Instant vence = ahora.plus(duracion);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("pos-api")
                .subject(auth.getName())
                .issuedAt(ahora)
                .expiresAt(vence)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        // Solo para que la app muestre lo que corresponde: los permisos los controla el servidor en cada pedido
        String rol = auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .findFirst()
                .orElse("");

        return ResponseEntity.ok(Map.of(
                "token", token,
                "usuario", auth.getName(),
                "rol", rol,
                "permisos", permisos.deRol(rol),
                "vence", vence.toString()));
    }

    /**
     * Un administrador o encargado autoriza en la caja algo que pidió otro (descuento, retiro, anulación...):
     * escribe su usuario y contraseña y recibe una autorización para una sola operación, que vence en 10 minutos.
     * Si un encargado puede autorizar esa operación en particular se decide al usarla (ver PermisoService).
     * No inicia sesión: el cajero sigue siendo el usuario de la caja.
     */
    @PostMapping("/autorizar")
    public ResponseEntity<?> autorizar(@RequestBody LoginRequest req, HttpServletRequest request) {
        if (!intentosAutorizar.permitir(LimiteDeUso.ipDe(request))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Demasiados intentos. Esperá un minuto y probá de nuevo."));
        }
        if (req == null || req.usuario() == null || req.contrasena() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faltan usuario o contraseña"));
        }
        Authentication quien;
        try {
            quien = authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.usuario().trim(), req.contrasena()));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Usuario o contraseña incorrectos"));
        }
        if (!PermisoService.autoriza(SecurityConfig.rolDe(quien))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Solo un administrador o encargado puede autorizar"));
        }
        return ResponseEntity.ok(Map.of(
                "autorizacion", autorizacionService.emitir(quien.getName()),
                "usuario", quien.getName()));
    }
}
