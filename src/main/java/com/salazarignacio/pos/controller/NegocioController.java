package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.model.Negocio;
import com.salazarignacio.pos.service.NegocioService;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nombre, dirección y teléfono del negocio. Leerlos es público (van impresos en cada ticket);
 * cambiarlos es de administrador (ver SecurityConfig).
 */
@RestController
@RequestMapping("/api/negocio")
public class NegocioController {

    @Autowired
    private NegocioService negocioService;

    @GetMapping
    public Negocio leer() throws Exception {
        return negocioService.leer();
    }

    @PutMapping
    public ResponseEntity<?> guardar(@RequestBody Negocio negocio) throws Exception {
        try {
            return ResponseEntity.ok(negocioService.guardar(negocio));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
