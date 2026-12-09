package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class AutorizacionServiceTest {

    private AutorizacionService servicio;

    @BeforeEach
    void preparar() {
        SecretKey clave = new SecretKeySpec(
                "clave-jwt-de-prueba-con-mas-de-32-caracteres".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        servicio = new AutorizacionService(new NimbusJwtEncoder(new ImmutableSecret<>(clave)),
                NimbusJwtDecoder.withSecretKey(clave).macAlgorithm(MacAlgorithm.HS256).build());
    }

    @Test
    void unaAutorizacionSirveParaUnaSolaOperacion() {
        String a = servicio.emitir("marta");
        assertThat(servicio.usar(a, "retiro", quien -> true)).isEqualTo("marta");
        assertThatThrownBy(() -> servicio.usar(a, "retiro", quien -> true))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessageContaining("ya se usó");
    }

    @Test
    void siQuienAutorizoNoPuedeNoSeGastaLaAutorizacion() {
        String a = servicio.emitir("pedro");
        assertThatThrownBy(() -> servicio.usar(a, "retiro de $5000", quien -> false))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessageContaining("pedro no puede autorizar esto")
                .hasMessageContaining("retiro de $5000");
        // Sigue sirviendo para algo que sí puede autorizar
        assertThat(servicio.usar(a, "otra cosa", quien -> true)).isEqualTo("pedro");
    }

    @Test
    void sinAutorizacionOConUnaFalsaPideAutorizacion() {
        assertThatThrownBy(() -> servicio.usar(null, "motivo", quien -> true))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessage("motivo");
        assertThatThrownBy(() -> servicio.usar("no.es.valida", "motivo", quien -> true))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessageContaining("venció o no es válida");
    }
}
