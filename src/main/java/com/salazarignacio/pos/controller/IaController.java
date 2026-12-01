package com.salazarignacio.pos.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.salazarignacio.pos.config.LimiteDeUso;
import com.salazarignacio.pos.service.IaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Proxy de IA: el frontend llama acá y el servidor agrega la API key. */
@RestController
@RequestMapping("/api/ia")
public class IaController {

    private final IaService iaService;

    public IaController(IaService iaService) {
        this.iaService = iaService;
    }

    /** Mismo cuerpo que la API de chat de Groq (compatible con OpenAI): model, messages, temperature... */
    @PostMapping("/groq")
    public ResponseEntity<?> groq(@RequestBody ObjectNode cuerpo, Authentication auth, HttpServletRequest request) {
        ResponseEntity<?> limite = iaService.verificarLimite(autenticado(auth), LimiteDeUso.ipDe(request));
        return limite != null ? limite : iaService.groq(cuerpo);
    }

    /** { model, contents } con el formato de generateContent de Gemini. Se usa para leer PDF. */
    @PostMapping("/gemini")
    public ResponseEntity<?> gemini(@RequestBody ObjectNode cuerpo, Authentication auth, HttpServletRequest request) {
        ResponseEntity<?> limite = iaService.verificarLimite(autenticado(auth), LimiteDeUso.ipDe(request));
        return limite != null ? limite : iaService.gemini(cuerpo);
    }

    private static boolean autenticado(Authentication auth) {
        return auth instanceof JwtAuthenticationToken && auth.isAuthenticated();
    }
}
