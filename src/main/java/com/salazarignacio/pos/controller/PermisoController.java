package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.model.Permiso;
import com.salazarignacio.pos.service.PermisoService;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Permisos de cajeros y encargados. "mios" lo consulta cualquiera con sesión (para que la app muestre
 * lo que corresponde); ver y cambiar la grilla es solo de administradores (ver SecurityConfig).
 */
@RestController
@RequestMapping("/api/permisos")
public class PermisoController {

    private final PermisoService permisos;

    public PermisoController(PermisoService permisos) {
        this.permisos = permisos;
    }

    private static ResponseEntity<?> responder(Supplier<Object> accion) {
        try {
            return ResponseEntity.ok(accion.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    /** Los permisos del usuario de la sesión: { "rol": "CAJERO", "permisos": { ACCION: { estado, tope } } } */
    @GetMapping("/mios")
    public ResponseEntity<?> mios(Authentication auth) {
        String rol = SecurityConfig.rolDe(auth);
        return responder(() -> Map.of("rol", rol, "permisos", permisos.deRol(rol)));
    }

    /** La grilla completa: cada acción con su estado para CAJERO y ENCARGADO y su valor por defecto. */
    @GetMapping
    public ResponseEntity<?> grilla() {
        return responder(permisos::grilla);
    }

    /** Cambia permisos: [ { "rol": "CAJERO", "accion": "CAJA_RETIRO", "estado": "PERMITIDO", "tope": 20000 } ] */
    @PutMapping
    public ResponseEntity<?> guardar(@RequestBody List<Permiso> cambios, Authentication auth) {
        return responder(() -> permisos.guardar(cambios, auth.getName()));
    }

    /** Vuelve todo a los valores por defecto. */
    @DeleteMapping
    public ResponseEntity<?> restablecer() {
        return responder(permisos::restablecer);
    }
}
