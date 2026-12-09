package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.model.Conteo;
import com.salazarignacio.pos.model.StockCarga;
import com.salazarignacio.pos.service.StockService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Control de stock. Cada ruta se habilita según los permisos del rol (ver SecurityConfig). */
@RestController
@RequestMapping("/api/stock")
public class StockController {

    private final StockService stockService;

    public StockController(StockService stockService) {
        this.stockService = stockService;
    }

    private static ResponseEntity<?> responder(HttpStatus ok, Supplier<Object> accion) {
        try {
            return ResponseEntity.status(ok).body(accion.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }

    /** Mercadería que llegó: { "nota": "Remito 123", "items": [ { "productoId": 4, "cantidad": 24 } ] } */
    @PostMapping("/entradas")
    public ResponseEntity<?> entrada(@RequestBody StockCarga carga, Authentication auth) {
        return responder(HttpStatus.CREATED, () -> stockService.entrada(carga, auth.getName()));
    }

    /** Conteo de inventario: { "nota": "Cigarrillos", "items": [ { "productoId": 4, "cantidad": 18 } ] } */
    @PostMapping("/conteos")
    public ResponseEntity<?> conteo(@RequestBody StockCarga carga, Authentication auth) {
        return responder(HttpStatus.CREATED, () -> stockService.conteo(carga, auth.getName()));
    }

    /** Conteos entre dos fechas (AAAA-MM-DD, ambas incluidas; por defecto los últimos 30 días). */
    @GetMapping("/conteos")
    public ResponseEntity<?> conteos(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) {
        try {
            LocalDate h = hasta == null ? stockService.hoy() : LocalDate.parse(hasta);
            LocalDate d = desde == null ? h.minusDays(29) : LocalDate.parse(desde);
            return responder(HttpStatus.OK, () -> stockService.conteos(d, h));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        }
    }

    @GetMapping("/conteos/{id}")
    public ResponseEntity<?> conteo(@PathVariable long id) {
        Conteo c = stockService.conteo(id);
        return c == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(c);
    }

    /** Movimientos de stock y precio (por defecto los últimos 7 días), filtrables por producto y tipo. */
    @GetMapping("/movimientos")
    public ResponseEntity<?> movimientos(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta, @RequestParam(required = false) Long productoId,
            @RequestParam(required = false) String tipo) {
        try {
            LocalDate h = hasta == null ? stockService.hoy() : LocalDate.parse(hasta);
            LocalDate d = desde == null ? h.minusDays(6) : LocalDate.parse(desde);
            return responder(HttpStatus.OK, () -> stockService.movimientos(d, h, productoId, tipo));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        }
    }
}
