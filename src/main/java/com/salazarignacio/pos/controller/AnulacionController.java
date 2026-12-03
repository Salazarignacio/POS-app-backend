package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.model.Anulacion;
import com.salazarignacio.pos.service.AnulacionService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/anulaciones")
public class AnulacionController {

    public record CancelacionRequest(List<Anulacion> items) {}

    private final AnulacionService anulacionService;

    public AnulacionController(AnulacionService anulacionService) {
        this.anulacionService = anulacionService;
    }

    /** Carrito cancelado sin cobrar: { "items": [ { "articulo", "codigo", "productoId", "cantidad", "precioUnitario" } ] } */
    @PostMapping
    public ResponseEntity<?> cancelacion(@RequestBody CancelacionRequest req, Authentication auth) {
        try {
            int guardadas = anulacionService.registrarCancelacion(req == null ? null : req.items(), auth.getName());
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("guardadas", guardadas));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }
}
