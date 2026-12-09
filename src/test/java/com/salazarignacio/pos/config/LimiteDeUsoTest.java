package com.salazarignacio.pos.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class LimiteDeUsoTest {

    @Test
    void permiteHastaElMaximoYDespuesCorta() {
        LimiteDeUso limite = new LimiteDeUso(3);

        assertThat(limite.permitir("1.1.1.1")).isTrue();
        assertThat(limite.permitir("1.1.1.1")).isTrue();
        assertThat(limite.permitir("1.1.1.1")).isTrue();
        assertThat(limite.permitir("1.1.1.1")).isFalse();
    }

    @Test
    void cadaClaveTieneSuPropioLimite() {
        LimiteDeUso limite = new LimiteDeUso(1);

        assertThat(limite.permitir("1.1.1.1")).isTrue();
        assertThat(limite.permitir("2.2.2.2")).isTrue();
        assertThat(limite.permitir("1.1.1.1")).isFalse();
    }

    @Test
    void usaLaIpQuePoneElProxyDeFly() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.16.0.1");
        assertThat(LimiteDeUso.ipDe(request)).isEqualTo("172.16.0.1");

        request.addHeader("Fly-Client-IP", "200.1.2.3");
        // En Fly la pone su proxy; en otro lado (la PC del negocio) la podría inventar cualquiera
        assertThat(LimiteDeUso.ipDe(request, true)).isEqualTo("200.1.2.3");
        assertThat(LimiteDeUso.ipDe(request, false)).isEqualTo("172.16.0.1");
    }

    @Test
    void agotadoNoSumaIntentos() {
        LimiteDeUso limite = new LimiteDeUso(2);
        assertThat(limite.agotado("u:juan")).isFalse();
        limite.permitir("u:juan");
        assertThat(limite.agotado("u:juan")).isFalse();
        limite.permitir("u:juan");
        assertThat(limite.agotado("u:juan")).isTrue();
        assertThat(limite.agotado("u:otro")).isFalse();
    }
}
