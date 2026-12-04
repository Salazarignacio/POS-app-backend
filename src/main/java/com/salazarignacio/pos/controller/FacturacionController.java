package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.arca.Fiscal;
import com.salazarignacio.pos.service.FacturacionService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Factura electrónica: estado, reintentos y clientes identificados. Permisos en SecurityConfig. */
@RestController
@RequestMapping("/api/facturacion")
public class FacturacionController {

    private final FacturacionService facturacion;

    public FacturacionController(FacturacionService facturacion) {
        this.facturacion = facturacion;
    }

    /** Estado de la facturación; con ?probar=true también consulta a los servidores de ARCA. */
    @GetMapping("/estado")
    public FacturacionService.Estado estado(@RequestParam(defaultValue = "false") boolean probar) {
        return facturacion.estado(probar);
    }

    /** Condiciones frente al IVA que se pueden elegir para un cliente. */
    @GetMapping("/condiciones")
    public List<Map<String, Object>> condiciones() {
        List<Map<String, Object>> r = new ArrayList<>();
        Fiscal.CONDICIONES_RECEPTOR.forEach((id, texto) -> r.add(Map.of("id", id, "texto", texto)));
        return r;
    }

    /** Vuelve a pedir el CAE de un comprobante pendiente o rechazado. */
    @PostMapping("/comprobantes/{id}/reintentar")
    public ResponseEntity<?> reintentar(@PathVariable long id) {
        try {
            return ResponseEntity.ok(facturacion.reintentar(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** Clientes ya facturados cuyo CUIT/DNI empieza con lo escrito o cuyo nombre lo contiene. */
    @GetMapping("/clientes")
    public Object clientes(@RequestParam(name = "q", defaultValue = "") String texto) {
        return facturacion.buscarClientes(texto);
    }
}
