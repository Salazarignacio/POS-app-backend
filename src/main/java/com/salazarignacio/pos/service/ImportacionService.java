package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.ProductoDAO;
import com.salazarignacio.pos.model.ImportacionProductos;
import com.salazarignacio.pos.model.ImportacionProductos.Renglon;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Carga de productos desde la lista de un proveedor (Excel leído en la app, sin IA).
 * Todo o nada: si una fila tiene un problema no se guarda ninguna, y el mensaje dice cuáles corregir.
 */
@Service
public class ImportacionService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    static final int MAX_PRODUCTOS = 20_000;
    // Los largos de las columnas de producto (los menores entre init.sql y las bases existentes)
    static final int MAX_CODIGO = 50;
    static final int MAX_ARTICULO = 100;
    static final int MAX_CATEGORIA = 50;
    private static final double MAX_PRECIO = 100_000_000;
    private static final int ERRORES_EN_EL_MENSAJE = 10;

    private final ProductoDAO productoDAO;

    public ImportacionService(ProductoDAO productoDAO) {
        this.productoDAO = productoDAO;
    }

    public ImportacionProductos.Resultado importar(ImportacionProductos pedido, String usuario) {
        List<Renglon> renglones = validar(pedido);
        try {
            return productoDAO.importar(renglones, pedido.getProveedorId(), usuario, LocalDateTime.now(ZONA).withNano(0));
        } catch (SQLException e) {
            throw new RuntimeException("No se pudieron guardar los productos: " + e.getMessage(), e);
        }
    }

    /** Limpia y valida cada renglón. Tira IllegalArgumentException con las filas a corregir. */
    static List<Renglon> validar(ImportacionProductos pedido) {
        if (pedido == null || pedido.getProductos() == null || pedido.getProductos().isEmpty()) {
            throw new IllegalArgumentException("La lista no tiene productos");
        }
        if (pedido.getProductos().size() > MAX_PRODUCTOS) {
            throw new IllegalArgumentException("Se pueden importar hasta " + MAX_PRODUCTOS
                    + " productos por vez: dividí la lista en partes");
        }
        List<String> errores = new ArrayList<>();
        Map<String, Integer> codigos = new HashMap<>();
        List<Renglon> limpios = new ArrayList<>();
        List<Renglon> productos = pedido.getProductos();
        for (int i = 0; i < productos.size(); i++) {
            Renglon r = productos.get(i);
            int fila = r != null && r.getFila() != null ? r.getFila() : i + 1;
            if (r == null) {
                errores.add("fila " + fila + ": vacía");
                continue;
            }
            String codigo = r.getCodigo() == null ? "" : r.getCodigo().replaceAll("\\s+", "");
            String articulo = r.getArticulo() == null ? "" : r.getArticulo().trim().replaceAll("\\s+", " ");
            String categoria = r.getCategoria() == null ? "" : r.getCategoria().trim().replaceAll("\\s+", " ");
            Double precio = r.getPrecio();

            if (codigo.isEmpty()) {
                errores.add("fila " + fila + ": sin código");
            } else if (codigo.length() > MAX_CODIGO) {
                errores.add("fila " + fila + ": el código tiene más de " + MAX_CODIGO + " caracteres");
            } else {
                Integer otra = codigos.putIfAbsent(codigo.toLowerCase(Locale.ROOT), fila);
                if (otra != null) {
                    errores.add("fila " + fila + ": el código " + codigo + " está repetido (fila " + otra + ")");
                }
            }
            if (articulo.isEmpty()) {
                errores.add("fila " + fila + ": sin nombre");
            } else if (articulo.length() > MAX_ARTICULO) {
                errores.add("fila " + fila + ": el nombre tiene más de " + MAX_ARTICULO + " caracteres");
            }
            if (categoria.length() > MAX_CATEGORIA) {
                errores.add("fila " + fila + ": la categoría tiene más de " + MAX_CATEGORIA + " caracteres");
            }
            if (precio == null || precio.isNaN() || precio <= 0) {
                errores.add("fila " + fila + ": sin precio");
            } else if (precio > MAX_PRECIO) {
                errores.add("fila " + fila + ": el precio es demasiado alto");
            }

            Renglon limpio = new Renglon(codigo, articulo, categoria,
                    precio == null ? null : Math.round(precio * 100) / 100.0);
            limpio.setFila(fila);
            limpios.add(limpio);
        }
        if (!errores.isEmpty()) {
            String lista = String.join("; ", errores.subList(0, Math.min(ERRORES_EN_EL_MENSAJE, errores.size())));
            String mas = errores.size() > ERRORES_EN_EL_MENSAJE ? " (y " + (errores.size() - ERRORES_EN_EL_MENSAJE) + " más)" : "";
            throw new IllegalArgumentException("No se importó nada. Corregí: " + lista + mas);
        }
        return limpios;
    }
}
