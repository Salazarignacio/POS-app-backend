package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.StockDAO;
import com.salazarignacio.pos.model.Conteo;
import com.salazarignacio.pos.model.StockCarga;
import com.salazarignacio.pos.model.StockMovimiento;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Control de stock: entradas de mercadería, conteos de inventario y el registro de cada cambio.
 * Solo administradores (ver SecurityConfig): quien carga entradas o conteos puede tapar un faltante.
 */
@Service
public class StockService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final int MAX_RENGLONES = 2000;
    private static final int MAX_MOVIMIENTOS = 2000;
    private static final Set<String> TIPOS = Set.of(StockMovimiento.VENTA, StockMovimiento.ENTRADA,
            StockMovimiento.CONTEO, StockMovimiento.EDICION, StockMovimiento.ALTA, StockMovimiento.BAJA);

    private final StockDAO dao;

    public StockService(StockDAO dao) {
        this.dao = dao;
    }

    /** Mercadería que llegó: suma al stock de cada producto. */
    public List<StockMovimiento> entrada(StockCarga carga, String usuario) {
        StockCarga limpia = validar(carga, "llegó", true);
        try {
            return dao.entrada(limpia, usuario, ahora());
        } catch (StockDAO.ProductoInexistenteException e) {
            throw new IllegalArgumentException(e.getMessage());
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar la entrada: " + e.getMessage(), e);
        }
    }

    /** Conteo de inventario: el stock de cada producto contado pasa a ser lo contado. */
    public Conteo conteo(StockCarga carga, String usuario) {
        StockCarga limpia = validar(carga, "se contó", false);
        try {
            return dao.conteo(limpia, usuario, ahora());
        } catch (StockDAO.ProductoInexistenteException e) {
            throw new IllegalArgumentException(e.getMessage());
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar el conteo: " + e.getMessage(), e);
        }
    }

    /**
     * Valida los renglones y junta los repetidos (si un producto aparece dos veces, se suman: en un conteo
     * puede estar en dos estantes). En una entrada la cantidad tiene que ser mayor a cero; en un conteo, 0 o más.
     */
    static StockCarga validar(StockCarga carga, String verbo, boolean mayorACero) {
        if (carga == null || carga.getItems() == null || carga.getItems().isEmpty()) {
            throw new IllegalArgumentException("Agregá al menos un producto");
        }
        if (carga.getItems().size() > MAX_RENGLONES) {
            throw new IllegalArgumentException("Son demasiados productos juntos (máximo " + MAX_RENGLONES + ")");
        }
        Map<Long, Double> juntos = new LinkedHashMap<>();
        for (StockCarga.Renglon r : carga.getItems()) {
            if (r == null || r.getProductoId() == null) {
                throw new IllegalArgumentException("Hay un renglón sin producto");
            }
            Double n = r.getCantidad();
            if (n == null || n < 0 || (mayorACero && n == 0)) {
                throw new IllegalArgumentException("Indicá cuánto " + verbo + " de cada producto"
                        + (mayorACero ? " (más de 0)" : " (0 o más)"));
            }
            if (n > 1_000_000) {
                throw new IllegalArgumentException("La cantidad es demasiado grande");
            }
            // Kilos hasta el gramo, para los productos por peso
            juntos.merge(r.getProductoId(), Math.round(n * 1000.0) / 1000.0,
                    (a, b) -> Math.round((a + b) * 1000.0) / 1000.0);
        }
        StockCarga limpia = new StockCarga();
        limpia.setNota(carga.getNota());
        juntos.forEach((id, n) -> {
            StockCarga.Renglon r = new StockCarga.Renglon();
            r.setProductoId(id);
            r.setCantidad(n);
            limpia.getItems().add(r);
        });
        return limpia;
    }

    /** Movimientos entre dos días (ambos incluidos); producto y tipo opcionales. */
    public List<StockMovimiento> movimientos(LocalDate desde, LocalDate hasta, Long productoId, String tipo) {
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' es posterior a 'hasta'");
        }
        String t = tipo == null || tipo.isBlank() ? null : tipo.trim().toUpperCase();
        if (t != null && !TIPOS.contains(t)) {
            throw new IllegalArgumentException("Tipo de movimiento inválido");
        }
        try {
            return dao.movimientos(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(), productoId, t, MAX_MOVIMIENTOS);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los movimientos: " + e.getMessage(), e);
        }
    }

    public List<Conteo> conteos(LocalDate desde, LocalDate hasta) {
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' es posterior a 'hasta'");
        }
        try {
            return dao.conteos(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los conteos: " + e.getMessage(), e);
        }
    }

    public Conteo conteo(long id) {
        try {
            return dao.conteo(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el conteo: " + e.getMessage(), e);
        }
    }

    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }
}
