package com.salazarignacio.pos.service;

import com.salazarignacio.pos.model.Usuario;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

/**
 * Autorizaciones de un administrador para que un cajero haga algo que normalmente no puede
 * (vender por debajo del precio de lista, aplicar un descuento, retirar efectivo).
 *
 * El administrador escribe su usuario y contraseña en la caja; el servidor devuelve una autorización
 * firmada que vence en pocos minutos y que la app manda junto con la venta o el retiro.
 * Una autorización NO sirve como sesión: SecurityConfig no le da ningún permiso.
 */
@Service
public class AutorizacionService {

    public static final String CLAIM_TIPO = "tipo";
    public static final String TIPO = "autorizacion";
    private static final Duration DURACION = Duration.ofMinutes(10);

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final UsuarioService usuarioService;

    public AutorizacionService(JwtEncoder encoder, JwtDecoder decoder, UsuarioService usuarioService) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.usuarioService = usuarioService;
    }

    public static boolean esAutorizacion(Jwt jwt) {
        return TIPO.equals(jwt.getClaimAsString(CLAIM_TIPO));
    }

    /** Emite una autorización a nombre de un administrador (ya validado con su contraseña). */
    public String emitir(String administrador) {
        Instant ahora = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("pos-api")
                .subject(administrador)
                .claim(CLAIM_TIPO, TIPO)
                .issuedAt(ahora)
                .expiresAt(ahora.plus(DURACION))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    /**
     * Devuelve el administrador que autorizó, o tira AutorizacionRequeridaException si no hay autorización,
     * venció, no es una autorización o quien la dio ya no es administrador.
     */
    public String validar(String autorizacion, String motivo) {
        if (autorizacion == null || autorizacion.isBlank()) {
            throw new AutorizacionRequeridaException(motivo);
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(autorizacion);
        } catch (JwtException e) {
            throw new AutorizacionRequeridaException("La autorización venció o no es válida. " + motivo);
        }
        if (!esAutorizacion(jwt) || !Usuario.ADMIN.equals(usuarioService.rolActual(jwt.getSubject()))) {
            throw new AutorizacionRequeridaException(motivo);
        }
        return jwt.getSubject();
    }
}
