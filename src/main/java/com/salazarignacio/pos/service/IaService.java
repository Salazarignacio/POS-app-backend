package com.salazarignacio.pos.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.salazarignacio.pos.config.LimiteDeUso;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Reenvía los pedidos de IA del frontend a Groq y a Gemini agregando la API key,
 * que solo existe en el servidor. Las respuestas vuelven tal cual (mismo status y
 * mismo JSON), así el frontend las procesa igual que cuando llamaba directo.
 */
@Service
public class IaService {

    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/{modelo}:generateContent";
    private static final int MAX_TOKENS = 32768;

    private final String groqKey;
    private final String geminiKey;
    private final Set<String> modelosGroq;
    private final Set<String> modelosGemini;
    private final LimiteDeUso limitePorIp;
    private final LimiteDeUso limiteTotal;
    private final RestClient http;

    public IaService(
            @Value("${app.ia.groq-key:}") String groqKey,
            @Value("${app.ia.gemini-key:}") String geminiKey,
            @Value("${app.ia.groq-models}") String modelosGroq,
            @Value("${app.ia.gemini-models}") String modelosGemini,
            @Value("${app.ia.anon-per-ip-per-minute:10}") int porIp,
            @Value("${app.ia.anon-total-per-minute:30}") int total) {
        this.groqKey = groqKey == null ? "" : groqKey.trim();
        this.geminiKey = geminiKey == null ? "" : geminiKey.trim();
        this.modelosGroq = lista(modelosGroq);
        this.modelosGemini = lista(modelosGemini);
        this.limitePorIp = new LimiteDeUso(porIp);
        this.limiteTotal = new LimiteDeUso(total);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(120)); // leer un PDF largo puede tardar
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    /** Quien no inició sesión tiene un límite por IP y otro total, para que nadie gaste la cuota de la demo. */
    public ResponseEntity<?> verificarLimite(boolean autenticado, String ip) {
        if (autenticado) {
            return null;
        }
        if (!limitePorIp.permitir(ip) || !limiteTotal.permitir("total")) {
            return error(HttpStatus.TOO_MANY_REQUESTS,
                    "La demo llegó al límite de consultas a la IA por minuto. Esperá un momento o iniciá sesión.");
        }
        return null;
    }

    public ResponseEntity<?> groq(ObjectNode cuerpo) {
        if (groqKey.isEmpty()) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "La IA no está configurada en el servidor (falta GROQ_API_KEY)");
        }
        String modelo = cuerpo.path("model").asText("");
        if (!modelosGroq.contains(modelo)) {
            return error(HttpStatus.BAD_REQUEST, "Modelo no permitido: " + modelo);
        }
        // Solo se reenvían los campos que usa la app, con un tope de tokens
        ObjectNode limpio = cuerpo.objectNode();
        limpio.put("model", modelo);
        limpio.set("messages", cuerpo.get("messages"));
        for (String campo : new String[] {"temperature", "response_format"}) {
            if (cuerpo.has(campo)) {
                limpio.set(campo, cuerpo.get(campo));
            }
        }
        if (cuerpo.has("max_tokens")) {
            limpio.put("max_tokens", Math.min(Math.max(cuerpo.path("max_tokens").asInt(1), 1), MAX_TOKENS));
        }

        return reenviar(http.post().uri(GROQ_URL)
                .header("Authorization", "Bearer " + groqKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(limpio));
    }

    public ResponseEntity<?> gemini(ObjectNode cuerpo) {
        if (geminiKey.isEmpty()) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "Leer PDF no está configurado en el servidor (falta GEMINI_API_KEY)");
        }
        String modelo = cuerpo.path("model").asText("");
        if (!modelosGemini.contains(modelo)) {
            return error(HttpStatus.BAD_REQUEST, "Modelo no permitido: " + modelo);
        }
        ObjectNode limpio = cuerpo.objectNode();
        limpio.set("contents", cuerpo.get("contents"));

        return reenviar(http.post().uri(GEMINI_URL, modelo)
                .header("x-goog-api-key", geminiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(limpio));
    }

    /** Ejecuta el pedido y devuelve la respuesta del proveedor sin tocarla, aunque sea un error. */
    private ResponseEntity<?> reenviar(RestClient.RequestBodySpec pedido) {
        try {
            return pedido.<ResponseEntity<?>>exchange((req, res) -> {
                // Un 401/403 del proveedor es un problema de la key del servidor, no del usuario:
                // si pasara tal cual, el frontend lo tomaría como "iniciá sesión".
                if (res.getStatusCode().value() == 401 || res.getStatusCode().value() == 403) {
                    return error(HttpStatus.BAD_GATEWAY, "La API key de IA configurada en el servidor no es válida");
                }
                return ResponseEntity.status(res.getStatusCode())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(res.getBody().readAllBytes());
            });
        } catch (RuntimeException e) {
            return error(HttpStatus.BAD_GATEWAY, "No se pudo conectar con el servicio de IA");
        }
    }

    /** Mismo formato de error que usan Groq y Gemini: { "error": { "message": "..." } } */
    private static ResponseEntity<?> error(HttpStatus status, String mensaje) {
        return ResponseEntity.status(status).body(java.util.Map.of("error", java.util.Map.of("message", mensaje)));
    }

    private static Set<String> lista(String valores) {
        return Arrays.stream(valores.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
