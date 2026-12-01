package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Validaciones que se hacen antes de llamar a Groq o Gemini (no sale ningún pedido a internet). */
class IaServiceTest {

    private final ObjectMapper json = new ObjectMapper();

    private IaService servicio(String groqKey) {
        return new IaService(groqKey, "", "modelo-permitido", "gemini-permitido", 2, 3);
    }

    private ObjectNode pedido(String modelo) {
        ObjectNode n = json.createObjectNode();
        n.put("model", modelo);
        n.putArray("messages");
        return n;
    }

    @SuppressWarnings("unchecked")
    private static String mensaje(ResponseEntity<?> r) {
        return ((Map<String, Map<String, String>>) r.getBody()).get("error").get("message");
    }

    @Test
    void sinKeyResponde503() {
        ResponseEntity<?> r = servicio("").groq(pedido("modelo-permitido"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(mensaje(r)).contains("GROQ_API_KEY");
    }

    @Test
    void rechazaModelosQueNoEstanPermitidos() {
        ResponseEntity<?> r = servicio("key").groq(pedido("otro-modelo-caro"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(mensaje(r)).contains("otro-modelo-caro");
    }

    @Test
    void geminiSinKeyResponde503() {
        ObjectNode n = json.createObjectNode();
        n.put("model", "gemini-permitido");
        assertThat(servicio("key").gemini(n).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void sinSesionAplicaElLimitePorIpYElTotal() {
        IaService ia = servicio("key"); // 2 por IP, 3 en total

        assertThat(ia.verificarLimite(false, "1.1.1.1")).isNull();
        assertThat(ia.verificarLimite(false, "1.1.1.1")).isNull();
        assertThat(ia.verificarLimite(false, "1.1.1.1").getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        assertThat(ia.verificarLimite(false, "2.2.2.2")).isNull();
        // Ya se usaron los 3 del total (el pedido rechazado no cuenta para el total)
        assertThat(ia.verificarLimite(false, "3.3.3.3").getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void conSesionNoHayLimite() {
        IaService ia = servicio("key");
        for (int i = 0; i < 20; i++) {
            assertThat(ia.verificarLimite(true, "1.1.1.1")).isNull();
        }
    }
}
