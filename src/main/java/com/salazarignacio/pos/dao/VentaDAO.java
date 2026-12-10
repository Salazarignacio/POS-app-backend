package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Anulacion;
import com.salazarignacio.pos.model.CajaMovimiento;
import com.salazarignacio.pos.model.Movimiento;
import com.salazarignacio.pos.model.StockMovimiento;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
import jakarta.annotation.PostConstruct;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

@Repository
public class VentaDAO {

    @Autowired
    private DataSource dataSource;

    /**
     * Crea las tablas de ventas si no existen, así la base se actualiza sola
     * (local y en producción) sin tener que correr SQL a mano.
     */
    @PostConstruct
    public void crearTablas() throws SQLException {
        String venta = "CREATE TABLE IF NOT EXISTS venta ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " fecha DATETIME NOT NULL,"
                + " subtotal DOUBLE NOT NULL,"
                + " descuento DOUBLE NOT NULL DEFAULT 0,"
                + " total DOUBLE NOT NULL,"
                + " cantidad_articulos INT NOT NULL,"
                + " INDEX idx_venta_fecha (fecha)"
                + ")";
        String item = "CREATE TABLE IF NOT EXISTS venta_item ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " venta_id BIGINT NOT NULL,"
                + " producto_id BIGINT NULL,"
                + " codigo VARCHAR(100),"
                + " articulo VARCHAR(100) NOT NULL,"
                + " precio_unitario DOUBLE NOT NULL,"
                + " cantidad DECIMAL(12,3) NOT NULL,"
                + " subtotal DOUBLE NOT NULL,"
                + " por_peso BOOLEAN NOT NULL DEFAULT FALSE,"
                + " INDEX idx_venta_item_producto (producto_id),"
                + " FOREIGN KEY (venta_id) REFERENCES venta(id) ON DELETE CASCADE"
                + ")";
        // producto_id no lleva clave foránea a propósito: el tipo de producto.id varía
        // entre bases (INT o BIGINT) y el renglón ya guarda nombre, código y precio.
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(venta);
            stmt.execute(item);
            // Bases creadas antes de registrar el usuario: se agrega la columna.
            // MySQL no tiene "ADD COLUMN IF NOT EXISTS": se consulta antes.
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM information_schema.COLUMNS"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venta' AND COLUMN_NAME = 'usuario'")) {
                rs.next();
                if (rs.getInt(1) == 0) {
                    stmt.execute("ALTER TABLE venta ADD COLUMN usuario VARCHAR(100) NULL");
                }
            }
            // Productos por peso: la cantidad puede ser en kilos (0,350) y el renglón recuerda que fue por kilo
            Esquema.pasarADecimal(stmt, "venta_item", "cantidad", "NOT NULL");
            TurnoDAO.agregarColumna(stmt, "venta_item", "por_peso", "BOOLEAN NOT NULL DEFAULT FALSE");
            // Factura electrónica: IVA de cada renglón, y anulación (devolución) de la venta
            TurnoDAO.agregarColumna(stmt, "venta_item", "iva", "DECIMAL(5,2) NULL");
            TurnoDAO.agregarColumna(stmt, "venta", "anulada_en", "DATETIME NULL");
            // Número de operación o cupón de un pago con tarjeta, QR o transferencia (para conciliar)
            TurnoDAO.agregarColumna(stmt, "venta", "operacion", "VARCHAR(40) NULL");
            TurnoDAO.agregarColumna(stmt, "venta", "anulada_por", "VARCHAR(100) NULL");
            TurnoDAO.agregarColumna(stmt, "venta", "motivo_anulacion", "VARCHAR(200) NULL");
            // Quién autorizó la anulación, si la hizo alguien que necesitaba autorización
            TurnoDAO.agregarColumna(stmt, "venta", "anulacion_autorizada_por", "VARCHAR(100) NULL");
        }
    }

    /**
     * Guarda la venta con sus renglones y descuenta el stock de cada producto,
     * todo en una sola transacción: si algo falla no queda nada a medias.
     */
    public void crear(Venta venta) throws SQLException {
        String sqlVenta = "INSERT INTO venta (fecha, subtotal, descuento, total, cantidad_articulos, cliente_id, usuario, medio_pago, turno_id, autorizado_por, operacion) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        String sqlItem = "INSERT INTO venta_item (venta_id, producto_id, codigo, articulo, precio_unitario, cantidad, subtotal, precio_lista, por_peso, iva) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement stmt = conn.prepareStatement(sqlVenta, Statement.RETURN_GENERATED_KEYS)) {
                    stmt.setObject(1, venta.getFecha());
                    stmt.setDouble(2, venta.getSubtotal());
                    stmt.setDouble(3, venta.getDescuento());
                    stmt.setDouble(4, venta.getTotal());
                    stmt.setInt(5, venta.getCantidadArticulos());
                    if (venta.getClienteId() != null) {
                        stmt.setLong(6, venta.getClienteId());
                    } else {
                        stmt.setNull(6, Types.BIGINT);
                    }
                    stmt.setString(7, venta.getUsuario());
                    stmt.setString(8, venta.getMedioPago());
                    if (venta.getTurnoId() != null) {
                        stmt.setLong(9, venta.getTurnoId());
                    } else {
                        stmt.setNull(9, Types.BIGINT);
                    }
                    stmt.setString(10, venta.getAutorizadoPor());
                    stmt.setString(11, venta.getOperacion());
                    stmt.executeUpdate();
                    try (ResultSet rs = stmt.getGeneratedKeys()) {
                        if (!rs.next()) {
                            throw new SQLException("No se pudo obtener el ID de la venta");
                        }
                        venta.setId(rs.getLong(1));
                    }
                }

                try (PreparedStatement stmtItem = conn.prepareStatement(sqlItem, Statement.RETURN_GENERATED_KEYS)) {
                    for (VentaItem item : venta.getItems()) {
                        stmtItem.setLong(1, venta.getId());
                        if (item.getProductoId() != null) {
                            stmtItem.setLong(2, item.getProductoId());
                        } else {
                            stmtItem.setNull(2, Types.BIGINT);
                        }
                        stmtItem.setString(3, item.getCodigo());
                        stmtItem.setString(4, item.getArticulo());
                        stmtItem.setDouble(5, item.getPrecioUnitario());
                        stmtItem.setDouble(6, item.getCantidad());
                        stmtItem.setDouble(7, item.getSubtotal());
                        if (item.getPrecioLista() != null) {
                            stmtItem.setDouble(8, item.getPrecioLista());
                        } else {
                            stmtItem.setNull(8, Types.DOUBLE);
                        }
                        stmtItem.setBoolean(9, Boolean.TRUE.equals(item.getPorPeso()));
                        if (item.getIva() != null) {
                            stmtItem.setDouble(10, item.getIva());
                        } else {
                            stmtItem.setNull(10, Types.DECIMAL);
                        }
                        stmtItem.executeUpdate();
                        try (ResultSet rs = stmtItem.getGeneratedKeys()) {
                            if (rs.next()) {
                                item.setId(rs.getLong(1));
                            }
                        }

                        // Se descuenta el stock aunque quede negativo: una venta nunca se rechaza porque el stock
                        // cargado no esté al día, y el negativo muestra el faltante en vez de taparlo.
                        // Cada descuento queda registrado (antes y después) para el control de stock.
                        if (item.getProductoId() != null) {
                            StockDAO.Fila fila = StockDAO.bloquear(conn, item.getProductoId());
                            if (fila != null) {
                                StockMovimiento m = StockDAO.movimiento(fila, StockMovimiento.VENTA, -item.getCantidad(),
                                        venta.getFecha(), venta.getUsuario());
                                m.setVentaId(venta.getId());
                                StockDAO.fijarStock(conn, fila.id(), m.getStockDespues());
                                StockDAO.insertar(conn, m);
                            }
                        }
                    }
                }
                // Lo que estuvo en el carrito y no se cobró queda registrado con la venta
                for (Anulacion a : venta.getAnulaciones()) {
                    a.setVentaId(venta.getId());
                    AnulacionDAO.insertar(conn, a);
                }
                // Venta fiada: se anota la deuda en la cuenta del cliente, en la misma transacción
                if (venta.getClienteId() != null) {
                    Movimiento m = new Movimiento();
                    m.setClienteId(venta.getClienteId());
                    m.setFecha(venta.getFecha());
                    m.setTipo(Movimiento.COMPRA);
                    m.setMonto(venta.getTotal());
                    m.setVentaId(venta.getId());
                    m.setUsuario(venta.getUsuario());
                    ClienteDAO.insertarMovimiento(conn, m);
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /** Ventas con fecha en [desde, hasta), de la más nueva a la más vieja, con sus renglones. */
    public List<Venta> leerEntre(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return leerDonde("v.fecha >= ? AND v.fecha < ?", desde, hasta);
    }

    /** Una venta con sus renglones, o null si no existe. */
    public Venta leer(long id) throws SQLException {
        List<Venta> r = leerDonde("v.id = ?", id);
        return r.isEmpty() ? null : r.get(0);
    }

    private List<Venta> leerDonde(String condicion, Object... parametros) throws SQLException {
        String sqlVentas = "SELECT v.*, c.nombre AS cliente_nombre FROM venta v LEFT JOIN cliente c ON c.id = v.cliente_id"
                + " WHERE " + condicion + " ORDER BY v.fecha DESC, v.id DESC";
        String sqlItems = "SELECT vi.* FROM venta_item vi JOIN venta v ON v.id = vi.venta_id"
                + " WHERE " + condicion + " ORDER BY vi.id";

        Map<Long, Venta> porId = new LinkedHashMap<>();
        try (Connection conn = dataSource.getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement(sqlVentas)) {
                for (int i = 0; i < parametros.length; i++) {
                    stmt.setObject(i + 1, parametros[i]);
                }
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Venta v = new Venta();
                        v.setId(rs.getLong("id"));
                        v.setFecha(rs.getObject("fecha", LocalDateTime.class));
                        v.setSubtotal(rs.getDouble("subtotal"));
                        v.setDescuento(rs.getDouble("descuento"));
                        v.setTotal(rs.getDouble("total"));
                        v.setCantidadArticulos(rs.getInt("cantidad_articulos"));
                        long clienteId = rs.getLong("cliente_id");
                        v.setClienteId(rs.wasNull() ? null : clienteId);
                        v.setClienteNombre(rs.getString("cliente_nombre"));
                        v.setUsuario(rs.getString("usuario"));
                        v.setMedioPago(rs.getString("medio_pago"));
                        v.setOperacion(rs.getString("operacion"));
                        v.setAutorizadoPor(rs.getString("autorizado_por"));
                        long turnoId = rs.getLong("turno_id");
                        v.setTurnoId(rs.wasNull() ? null : turnoId);
                        v.setAnuladaEn(rs.getObject("anulada_en", LocalDateTime.class));
                        v.setAnuladaPor(rs.getString("anulada_por"));
                        v.setMotivoAnulacion(rs.getString("motivo_anulacion"));
                        v.setAnulacionAutorizadaPor(rs.getString("anulacion_autorizada_por"));
                        porId.put(v.getId(), v);
                    }
                }
            }
            if (porId.isEmpty()) {
                return new ArrayList<>();
            }
            try (PreparedStatement stmt = conn.prepareStatement(sqlItems)) {
                for (int i = 0; i < parametros.length; i++) {
                    stmt.setObject(i + 1, parametros[i]);
                }
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        VentaItem it = new VentaItem();
                        it.setId(rs.getLong("id"));
                        long productoId = rs.getLong("producto_id");
                        it.setProductoId(rs.wasNull() ? null : productoId);
                        it.setCodigo(rs.getString("codigo"));
                        it.setArticulo(rs.getString("articulo"));
                        it.setPrecioUnitario(rs.getDouble("precio_unitario"));
                        it.setCantidad(rs.getDouble("cantidad"));
                        it.setPorPeso(rs.getBoolean("por_peso"));
                        it.setSubtotal(rs.getDouble("subtotal"));
                        double lista = rs.getDouble("precio_lista");
                        it.setPrecioLista(rs.wasNull() ? null : lista);
                        double iva = rs.getDouble("iva");
                        it.setIva(rs.wasNull() ? null : iva);
                        Venta v = porId.get(rs.getLong("venta_id"));
                        if (v != null) {
                            v.getItems().add(it);
                        }
                    }
                }
            }
        }
        return new ArrayList<>(porId.values());
    }

    /** De los productos pedidos (por id), los que se venden por kilo. */
    public java.util.Set<Long> productosPorPeso(java.util.Collection<Long> ids) throws SQLException {
        java.util.Set<Long> porPeso = new java.util.HashSet<>();
        if (ids.isEmpty()) {
            return porPeso;
        }
        String marcas = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT id FROM producto WHERE por_peso = TRUE AND id IN (" + marcas + ")")) {
            int i = 1;
            for (Long id : ids) {
                stmt.setLong(i++, id);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    porPeso.add(rs.getLong("id"));
                }
            }
        }
        return porPeso;
    }

    /** Alícuota de IVA de cada producto (por id). Los que no existen no aparecen. */
    public Map<Long, Double> alicuotasIva(java.util.Collection<Long> ids) throws SQLException {
        Map<Long, Double> r = new java.util.HashMap<>();
        if (ids.isEmpty()) {
            return r;
        }
        String marcas = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT id, iva FROM producto WHERE id IN (" + marcas + ")")) {
            int i = 1;
            for (Long id : ids) {
                stmt.setLong(i++, id);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    r.put(rs.getLong("id"), rs.getDouble("iva"));
                }
            }
        }
        return r;
    }

    /**
     * Anula (devuelve) una venta en una sola transacción: la marca como anulada, vuelve el stock de cada producto,
     * y según cómo se cobró, baja la deuda del cliente (fiada) o saca el efectivo de la caja del que anula
     * (turnoRetiro). Devuelve false si ya estaba anulada.
     */
    public boolean anular(Venta venta, LocalDateTime fecha, String usuario, String motivo, String autorizadoPor,
            Long turnoRetiro) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement stmt = conn.prepareStatement("UPDATE venta SET anulada_en = ?, anulada_por = ?,"
                        + " motivo_anulacion = ?, anulacion_autorizada_por = ? WHERE id = ? AND anulada_en IS NULL")) {
                    stmt.setObject(1, fecha);
                    stmt.setString(2, usuario);
                    stmt.setString(3, motivo);
                    stmt.setString(4, autorizadoPor);
                    stmt.setLong(5, venta.getId());
                    if (stmt.executeUpdate() == 0) {
                        conn.rollback();
                        return false;
                    }
                }
                for (VentaItem item : venta.getItems()) {
                    if (item.getProductoId() == null) {
                        continue;
                    }
                    StockDAO.Fila fila = StockDAO.bloquear(conn, item.getProductoId());
                    if (fila != null) {
                        StockMovimiento m = StockDAO.movimiento(fila, StockMovimiento.DEVOLUCION, item.getCantidad(), fecha, usuario);
                        m.setVentaId(venta.getId());
                        StockDAO.fijarStock(conn, fila.id(), m.getStockDespues());
                        StockDAO.insertar(conn, m);
                    }
                }
                if (venta.getClienteId() != null) {
                    Movimiento m = new Movimiento();
                    m.setClienteId(venta.getClienteId());
                    m.setFecha(fecha);
                    m.setTipo(Movimiento.DEVOLUCION);
                    m.setMonto(venta.getTotal());
                    m.setVentaId(venta.getId());
                    m.setNota("Anulación de la venta #" + venta.getId());
                    m.setUsuario(usuario);
                    ClienteDAO.insertarMovimiento(conn, m);
                }
                if (turnoRetiro != null) {
                    try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO caja_movimiento"
                            + " (turno_id, fecha, tipo, monto, nota, usuario, autorizado_por) VALUES (?, ?, ?, ?, ?, ?, NULL)")) {
                        stmt.setLong(1, turnoRetiro);
                        stmt.setObject(2, fecha);
                        stmt.setString(3, CajaMovimiento.RETIRO);
                        stmt.setDouble(4, venta.getTotal());
                        stmt.setString(5, "Devolución de la venta #" + venta.getId());
                        stmt.setString(6, usuario);
                        stmt.executeUpdate();
                    }
                }
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /** Precio de lista actual de cada producto (por id). Los que no existen no aparecen. */
    public Map<Long, Double> preciosDeLista(java.util.Collection<Long> ids) throws SQLException {
        Map<Long, Double> precios = new java.util.HashMap<>();
        if (ids.isEmpty()) {
            return precios;
        }
        String marcas = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT id, precio FROM producto WHERE id IN (" + marcas + ")")) {
            int i = 1;
            for (Long id : ids) {
                stmt.setLong(i++, id);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    precios.put(rs.getLong("id"), rs.getDouble("precio"));
                }
            }
        }
        return precios;
    }
}
