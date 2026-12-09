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
        String a = servicio.emitir("marta", "retiro");
        assertThat(servicio.usar(a, "retiro", quien -> true)).isEqualTo("marta");
        assertThatThrownBy(() -> servicio.usar(a, "retiro", quien -> true))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessageContaining("ya se usó");
    }

    @Test
    void siQuienAutorizoNoPuedeNoSeGastaLaAutorizacion() {
        String a = servicio.emitir("pedro", "retiro de $5000");
        assertThatThrownBy(() -> servicio.usar(a, "retiro de $5000", quien -> false))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessageContaining("pedro no puede autorizar esto")
                .hasMessageContaining("retiro de $5000");
        // Si después le dan el permiso, sigue sirviendo para esa operación
        assertThat(servicio.usar(a, "retiro de $5000", quien -> true)).isEqualTo("pedro");
    }

    @Test
    void laAutorizacionSoloSirveParaLaOperacionQueSeAutorizo() {
        String a = servicio.emitir("marta", "Hace falta autorización: retiro de $100.");
        assertThatThrownBy(() -> servicio.usar(a, "Hace falta autorización: retiro de $90000.", quien -> true))
                .isInstanceOf(AutorizacionRequeridaException.class)
                .hasMessageContaining("era para otra operación")
                .satisfies(e -> assertThat(((AutorizacionRequeridaException) e).getMotivo())
                        .isEqualTo("Hace falta autorización: retiro de $90000."));
        // No se gastó: sirve para la operación que sí se autorizó
        assertThat(servicio.usar(a, "Hace falta autorización: retiro de $100.", quien -> true)).isEqualTo("marta");
    }

    @Test
    void sinOperacionNoSeEmite() {
        assertThatThrownBy(() -> servicio.emitir("marta", " ")).isInstanceOf(IllegalArgumentException.class);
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
