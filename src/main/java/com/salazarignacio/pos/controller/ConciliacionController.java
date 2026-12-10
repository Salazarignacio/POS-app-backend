package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.service.ConciliacionService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Conciliación diaria de los cobros que no son en efectivo. Verla pide el permiso de ver ventas; cargar lo que
 * dice el posnet o la billetera es solo del administrador (ver SecurityConfig).
 */
@RestController
@RequestMapping("/api/conciliacion")
public class ConciliacionController {

    /** { "fecha": "2026-12-10", "medio": "DEBITO", "montoReal": 152000 } (montoReal null lo borra). */
    public record CargaRequest(String fecha, String medio, Double montoReal) {}

    private final ConciliacionService service;

    public ConciliacionController(ConciliacionService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<?> dia(@RequestParam(required = false) String fecha) {
        try {
            return ResponseEntity.ok(service.dia(fecha == null ? service.hoy() : LocalDate.parse(fecha)));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        }
    }

    @PutMapping
    public ResponseEntity<?> cargar(@RequestBody CargaRequest req, Authentication auth) {
        try {
            LocalDate fecha = req == null || req.fecha() == null ? null : LocalDate.parse(req.fecha());
            return ResponseEntity.ok(service.guardar(fecha, req == null ? null : req.medio(),
                    req == null ? null : req.montoReal(), auth.getName()));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}
