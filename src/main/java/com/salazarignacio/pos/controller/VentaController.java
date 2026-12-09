package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.service.AutorizacionRequeridaException;
import com.salazarignacio.pos.service.SinPermisoException;
import com.salazarignacio.pos.service.CajaCerradaException;
import com.salazarignacio.pos.service.DevolucionService;
import com.salazarignacio.pos.service.FacturacionService;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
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

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(VentaController.class);

    private final VentaService ventaService;
    private final FacturacionService facturacion;
    private final DevolucionService devoluciones;

    public VentaController(VentaService ventaService, FacturacionService facturacion, DevolucionService devoluciones) {
        this.ventaService = ventaService;
        this.facturacion = facturacion;
        this.devoluciones = devoluciones;
    }

    /**
     * Registra una venta y descuenta el stock. Devuelve la venta guardada con su id y fecha.
     * El usuario sale de la sesión (el token), nunca de lo que manda el navegador.
     * Si corresponde factura, se pide el CAE después de registrar: la venta queda aunque ARCA no responda
     * (la factura queda pendiente y se reintenta sola).
     */
    @PostMapping
    public ResponseEntity<?> registrar(@RequestBody Venta venta, Authentication auth) {
        try {
            if (venta != null) {
                venta.setUsuario(auth != null ? auth.getName() : null);
            }
            FacturacionService.Receptor receptor = venta == null || venta.getItems() == null ? null : facturacion.receptorDe(venta);
            Venta registrada = ventaService.registrar(venta, SecurityConfig.rolDe(auth));
            if (receptor != null) {
                try {
                    registrada.setComprobante(facturacion.facturar(registrada, receptor));
                } catch (RuntimeException e) {
                    log.error("La venta {} se registró pero no se pudo crear la factura", registrada.getId(), e);
                }
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(registrada);
        } catch (AutorizacionRequeridaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", AutorizacionRequeridaException.CODIGO, "error", e.getMessage()));
        } catch (SinPermisoException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("codigo", SinPermisoException.CODIGO, "error", e.getMessage()));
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
     * Anula (devuelve) una venta, según los permisos del rol (puede pedir autorización).
     * Body: {"motivo": "...", "autorizacion": "..."}.
     */
    @PostMapping("/{id}/anular")
    public ResponseEntity<?> anular(@PathVariable long id, @RequestBody(required = false) Map<String, String> datos,
            Authentication auth) {
        try {
            return ResponseEntity.ok(devoluciones.anular(id, datos == null ? null : datos.get("motivo"), auth.getName(),
                    SecurityConfig.rolDe(auth), datos == null ? null : datos.get("autorizacion")));
        } catch (AutorizacionRequeridaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", AutorizacionRequeridaException.CODIGO, "error", e.getMessage()));
        } catch (SinPermisoException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("codigo", SinPermisoException.CODIGO, "error", e.getMessage()));
        } catch (CajaCerradaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", CajaCerradaException.CODIGO, "error", e.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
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
            List<Venta> ventas = ventaService.listar(d, h);
            facturacion.completar(ventas);
            return ResponseEntity.ok(ventas);
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }
}
