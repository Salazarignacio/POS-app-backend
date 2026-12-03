package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.service.AutorizacionRequeridaException;
import com.salazarignacio.pos.service.CajaCerradaException;
import com.salazarignacio.pos.service.VentaService;
import java.util.Map;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ventas")
public class VentaController {

    private final VentaService ventaService;

    public VentaController(VentaService ventaService) {
        this.ventaService = ventaService;
    }

    /**
     * Registra una venta y descuenta el stock. Devuelve la venta guardada con su id y fecha.
     * El usuario sale de la sesión (el token), nunca de lo que manda el navegador.
     */
    @PostMapping
    public ResponseEntity<?> registrar(@RequestBody Venta venta, Authentication auth) {
        try {
            if (venta != null) {
                venta.setUsuario(auth != null ? auth.getName() : null);
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(ventaService.registrar(venta, SecurityConfig.esAdmin(auth)));
        } catch (AutorizacionRequeridaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", AutorizacionRequeridaException.CODIGO, "error", e.getMessage()));
        } catch (CajaCerradaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", CajaCerradaException.CODIGO, "error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }

    /**
     * Lista ventas entre dos fechas (YYYY-MM-DD, ambas incluidas).
     * Sin parámetros devuelve los últimos 30 días.
     */
    @GetMapping
    public ResponseEntity<?> listar(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) {
        try {
            LocalDate h = hasta == null ? ventaService.hoy() : LocalDate.parse(hasta);
            LocalDate d = desde == null ? h.minusDays(29) : LocalDate.parse(desde);
            return ResponseEntity.ok(ventaService.listar(d, h));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }
}
