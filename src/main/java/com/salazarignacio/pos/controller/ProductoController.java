package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.model.Producto;
import com.salazarignacio.pos.service.ProductoService;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/api/productos")
public class ProductoController {

    @Autowired
    private ProductoService pService;

    @PostMapping
    public ResponseEntity<?> crearProducto(@RequestBody Producto producto, Authentication auth) throws Exception {
        try {
            pService.save(producto, auth.getName());
            return ResponseEntity.status(HttpStatus.CREATED).body(producto);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error al crear el producto: " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
        }
    }

    /** Sin parámetros, los últimos 20 cargados; con ?completo=true, todo el catálogo. */
    @GetMapping("/all")
    public ResponseEntity<List<Producto>> leerProductos(
            @RequestParam(defaultValue = "false") boolean completo) throws Exception {
        return ResponseEntity.ok(pService.findAll(completo));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> leerProducto(@PathVariable int id) throws Exception {
        try {
            return ResponseEntity.ok(pService.findById(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Producto no encontrado");
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<String> ActualizarProducto(@PathVariable int id, @RequestBody Producto producto,
            Authentication auth) throws Exception {
        try {
            pService.update(id, producto, auth.getName());
            return ResponseEntity.ok("Producto actualizado");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("No se pudo actualizar el producto");
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> EliminarProducto(@PathVariable int id, Authentication auth) throws Exception {
        try {
            pService.delete(id, auth.getName());
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
    }

    @GetMapping("/codigo/{code}")
    public ResponseEntity<?> leerCodigo(@PathVariable String code) throws Exception {
        try {
            return ResponseEntity.ok(pService.findByCode(code));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Producto no encontrado");
        }
    }

    @GetMapping("/filtrar")
    public ResponseEntity<?> filtrarProductos(
            @RequestParam(required = false) String articulo,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String codigo,
            @RequestParam(required = false) Long proveedorId) throws Exception {
        try {
            return ResponseEntity.ok(pService.filter(articulo, categoria, codigo, proveedorId));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error al filtrar productos: " + e.getMessage());
        }
    }
}
