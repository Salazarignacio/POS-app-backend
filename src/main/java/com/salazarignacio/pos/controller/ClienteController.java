package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.service.AutorizacionRequeridaException;
import com.salazarignacio.pos.service.SinPermisoException;

import com.salazarignacio.pos.model.Cliente;
import com.salazarignacio.pos.model.Movimiento;
import com.salazarignacio.pos.service.ClienteService;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Clientes con cuenta corriente (fiado). */
@RestController
@RequestMapping("/api/clientes")
public class ClienteController {

    private final ClienteService clienteService;

    public ClienteController(ClienteService clienteService) {
        this.clienteService = clienteService;
    }

    private ResponseEntity<?> responder(HttpStatus ok, Supplier<Object> accion) {
        try {
            Object cuerpo = accion.get();
            return cuerpo == null ? ResponseEntity.noContent().build() : ResponseEntity.status(ok).body(cuerpo);
        } catch (AutorizacionRequeridaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(java.util.Map.of("codigo", AutorizacionRequeridaException.CODIGO, "error", e.getMessage()));
        } catch (SinPermisoException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(java.util.Map.of("codigo", SinPermisoException.CODIGO, "error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }

    /** Todos los clientes con su saldo, primero los que más deben. */
    @GetMapping
    public ResponseEntity<?> listar() {
        return responder(HttpStatus.OK, clienteService::listar);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscar(@PathVariable long id) {
        return responder(HttpStatus.OK, () -> clienteService.buscar(id));
    }

    @PostMapping
    public ResponseEntity<?> crear(@RequestBody Cliente cliente, Authentication auth) {
        return responder(HttpStatus.CREATED,
                () -> clienteService.crear(cliente, auth.getName(), SecurityConfig.rolDe(auth)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> actualizar(@PathVariable long id, @RequestBody Cliente cliente) {
        return responder(HttpStatus.OK, () -> clienteService.actualizar(id, cliente));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminar(@PathVariable long id) {
        return responder(HttpStatus.NO_CONTENT, () -> {
            clienteService.eliminar(id);
            return null;
        });
    }

    /** Compras fiadas (con su detalle) y pagos del cliente, del más nuevo al más viejo. */
    @GetMapping("/{id}/movimientos")
    public ResponseEntity<?> movimientos(@PathVariable long id) {
        return responder(HttpStatus.OK, () -> clienteService.movimientos(id));
    }

    /**
     * Registra un pago: { "monto": 5000, "medioPago": "EFECTIVO", "nota": "a cuenta" }.
     * Devuelve el cliente con el saldo nuevo.
     */
    @PostMapping("/{id}/pagos")
    public ResponseEntity<?> pagar(@PathVariable long id, @RequestBody Movimiento pago, Authentication auth) {
        return responder(HttpStatus.CREATED, () -> clienteService.registrarPago(id, pago, auth == null ? null : auth.getName()));
    }
}
