package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.model.CajaMovimiento;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.service.AutorizacionRequeridaException;
import com.salazarignacio.pos.service.PermisoService;
import com.salazarignacio.pos.service.SinPermisoException;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.service.CajaCerradaException;
import com.salazarignacio.pos.service.CajaOcupadaException;
import com.salazarignacio.pos.service.TurnoService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Caja por turnos. "actual" es siempre la caja del usuario que hace el pedido.
 * Listar las cajas de todos y cerrar la de otro depende de los permisos (ver SecurityConfig).
 */
@RestController
@RequestMapping("/api/turnos")
public class TurnoController {

    /** Datos para abrir o cerrar: { "monto": 10000, "nota": "..." } */
    public record MontoRequest(Double monto, String nota) {}

    private final TurnoService turnoService;
    private final PermisoService permisos;

    public TurnoController(TurnoService turnoService, PermisoService permisos) {
        this.turnoService = turnoService;
        this.permisos = permisos;
    }

    private ResponseEntity<?> responder(HttpStatus ok, Supplier<Object> accion) {
        try {
            Object cuerpo = accion.get();
            return cuerpo == null ? ResponseEntity.noContent().build() : ResponseEntity.status(ok).body(cuerpo);
        } catch (CajaCerradaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", CajaCerradaException.CODIGO, "error", e.getMessage()));
        } catch (CajaOcupadaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("codigo", CajaOcupadaException.CODIGO, "error", e.getMessage(), "usuario", e.getUsuario()));
        } catch (AutorizacionRequeridaException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(e.cuerpo());
        } catch (SinPermisoException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("codigo", SinPermisoException.CODIGO, "error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }

    /**
     * Salvo que tenga el permiso CAJA_VER_ESPERADO, cada uno ve su caja "a ciegas": sin efectivo esperado,
     * totales ni diferencia (el administrador siempre la ve completa).
     */
    private Supplier<Object> paraQuien(Authentication auth, Supplier<Turno> accion) {
        return () -> {
            Turno t = accion.get();
            return t == null || permisos.permitido(SecurityConfig.rolDe(auth), Accion.CAJA_VER_ESPERADO) ? t : t.ciego();
        };
    }

    /** La caja abierta del usuario, con su resumen. 204 si no tiene caja abierta. */
    @GetMapping("/actual")
    public ResponseEntity<?> actual(Authentication auth) {
        return responder(HttpStatus.OK, paraQuien(auth, () -> turnoService.actual(auth.getName())));
    }

    @PostMapping
    public ResponseEntity<?> abrir(@RequestBody MontoRequest req, Authentication auth) {
        return responder(HttpStatus.CREATED, paraQuien(auth, () -> turnoService.abrir(auth.getName(), req == null ? null : req.monto())));
    }

    /** Retiro o ingreso de efectivo: { "tipo": "RETIRO", "monto": 5000, "nota": "Proveedor Coca" } */
    @PostMapping("/actual/movimientos")
    public ResponseEntity<?> movimiento(@RequestBody CajaMovimiento mov, Authentication auth) {
        return responder(HttpStatus.CREATED, paraQuien(auth,
                () -> turnoService.registrarMovimiento(auth.getName(), mov, SecurityConfig.rolDe(auth))));
    }

    @PostMapping("/actual/cierre")
    public ResponseEntity<?> cerrarActual(@RequestBody MontoRequest req, Authentication auth) {
        return responder(HttpStatus.OK, paraQuien(auth, () -> turnoService.cerrarActual(
                auth.getName(), req == null ? null : req.monto(), req == null ? null : req.nota())));
    }

    // ----- Según permisos (CAJAS_VER y CAJA_CERRAR_OTRA, ver SecurityConfig) -----

    /** Cajas abiertas entre dos fechas (AAAA-MM-DD, ambas incluidas) y las que siguen abiertas. */
    @GetMapping
    public ResponseEntity<?> listar(@RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) {
        try {
            LocalDate h = hasta == null ? turnoService.hoy() : LocalDate.parse(hasta);
            LocalDate d = desde == null ? h.minusDays(6) : LocalDate.parse(desde);
            return responder(HttpStatus.OK, () -> turnoService.listar(d, h));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Fecha inválida, usá el formato AAAA-MM-DD");
        }
    }

    /** Fondo de caja: { "fondo": 20000 } o { "fondo": null } si no se usa. */
    public record FondoRequest(Double fondo) {}

    @GetMapping("/fondo")
    public Map<String, Object> fondo() {
        Map<String, Object> cuerpo = new java.util.HashMap<>();
        cuerpo.put("fondo", turnoService.fondo());
        return cuerpo;
    }

    /** Cambiar el fondo de caja: solo un administrador (cae en "/api/turnos/**" de SecurityConfig). */
    @PutMapping("/fondo")
    public ResponseEntity<?> guardarFondo(@RequestBody FondoRequest req) {
        return responder(HttpStatus.OK, () -> {
            Map<String, Object> cuerpo = new java.util.HashMap<>();
            cuerpo.put("fondo", turnoService.guardarFondo(req == null ? null : req.fondo()));
            return cuerpo;
        });
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscar(@PathVariable long id) {
        Turno t = turnoService.buscar(id);
        return t == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(t);
    }

    /** Cerrar la caja de otro usuario (por ejemplo, si se fue sin cerrarla). */
    @PostMapping("/{id}/cierre")
    public ResponseEntity<?> cerrar(@PathVariable long id, @RequestBody MontoRequest req, Authentication auth) {
        return responder(HttpStatus.OK, () -> {
            Turno t = turnoService.cerrar(id, req == null ? null : req.monto(), req == null ? null : req.nota(),
                    auth.getName());
            if (t == null) {
                throw new IllegalArgumentException("No existe esa caja");
            }
            return t;
        });
    }
}
