package com.salazarignacio.pos.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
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
 * Autorizaciones en la caja: un administrador o encargado escribe su usuario y contraseña y el servidor
 * devuelve una autorización firmada que la app manda junto con la operación (venta, retiro, anulación...).
 *
 * - Vence a los 10 minutos y sirve para UNA sola operación: una vez usada no vale más.
 * - Qué puede autorizar cada uno lo decide PermisoService al momento de usarla (no al darla), así que si
 *   el administrador le quita un permiso al encargado, sus autorizaciones dejan de servir para eso.
 * - Una autorización NO sirve como sesión: SecurityConfig no le da ningún permiso.
 */
@Service
public class AutorizacionService {

    public static final String CLAIM_TIPO = "tipo";
    public static final String TIPO = "autorizacion";
    /** La operación para la que se dio (el motivo que vio quien autorizó): no sirve para otra. */
    public static final String CLAIM_MOTIVO = "motivo";
    private static final Duration DURACION = Duration.ofMinutes(10);

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    // Autorizaciones ya usadas (id → vencimiento). Se limpian al vencer: después ya no pasan la firma.
    private final Map<String, Instant> usadas = new ConcurrentHashMap<>();

    public AutorizacionService(JwtEncoder encoder, JwtDecoder decoder) {
        this.encoder = encoder;
        this.decoder = decoder;
    }

    public static boolean esAutorizacion(Jwt jwt) {
        return TIPO.equals(jwt.getClaimAsString(CLAIM_TIPO));
    }

    /**
     * Emite una autorización a nombre de quien autoriza (ya validado con su contraseña), para una sola operación:
     * la del motivo que se le mostró. Así no se puede pedir para un retiro de $100 y usarla para uno de $90.000.
     */
    public String emitir(String quienAutoriza, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("Falta la operación a autorizar");
        }
        Instant ahora = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .id(UUID.randomUUID().toString())
                .issuer("pos-api")
                .subject(quienAutoriza)
                .claim(CLAIM_TIPO, TIPO)
                .claim(CLAIM_MOTIVO, motivo)
                .issuedAt(ahora)
                .expiresAt(ahora.plus(DURACION))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    /**
     * Usa (consume) una autorización y devuelve quién autorizó. Tira AutorizacionRequeridaException si falta,
     * venció, ya se usó, no es una autorización o quien la dio no puede autorizar esto (puedeAutorizar).
     * Si no se acepta, no se consume: se puede usar para otra cosa mientras no venza.
     */
    public String usar(String autorizacion, String motivo, Predicate<String> puedeAutorizar) {
        if (autorizacion == null || autorizacion.isBlank()) {
            throw new AutorizacionRequeridaException(motivo, motivo);
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(autorizacion);
        } catch (JwtException e) {
            throw new AutorizacionRequeridaException("La autorización venció o no es válida. " + motivo, motivo);
        }
        if (!esAutorizacion(jwt) || jwt.getId() == null) {
            throw new AutorizacionRequeridaException(motivo, motivo);
        }
        if (usadas.containsKey(jwt.getId())) {
            throw new AutorizacionRequeridaException("Esa autorización ya se usó. " + motivo, motivo);
        }
        if (!motivo.equals(jwt.getClaimAsString(CLAIM_MOTIVO))) {
            throw new AutorizacionRequeridaException("Esa autorización era para otra operación. " + motivo, motivo);
        }
        String quien = jwt.getSubject();
        if (!puedeAutorizar.test(quien)) {
            throw new AutorizacionRequeridaException(
                    quien + " no puede autorizar esto: tiene que hacerlo un administrador. " + motivo, motivo);
        }
        limpiarVencidas();
        Instant vence = jwt.getExpiresAt() == null ? Instant.now().plus(DURACION) : jwt.getExpiresAt();
        // putIfAbsent: si llegan dos pedidos a la vez con la misma autorización, solo uno la usa
        if (usadas.putIfAbsent(jwt.getId(), vence) != null) {
            throw new AutorizacionRequeridaException("Esa autorización ya se usó. " + motivo, motivo);
        }
        return quien;
    }

    private void limpiarVencidas() {
        Instant ahora = Instant.now();
        usadas.values().removeIf(vence -> vence.isBefore(ahora));
    }
}
