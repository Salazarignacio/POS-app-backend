package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Conteo;
import com.salazarignacio.pos.model.StockCarga;
import com.salazarignacio.pos.model.StockMovimiento;
import jakarta.annotation.PostConstruct;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * Movimientos de stock y precio, entradas de mercadería y conteos de inventario.
 * Cada cambio del stock se hace bloqueando la fila del producto (SELECT ... FOR UPDATE), así el "antes"
 * y el "después" que quedan registrados son exactos aunque se venda al mismo tiempo.
 */
@Repository
public class StockDAO {

    /** Lo que había en un producto al bloquearlo. */
    public record Fila(long id, String codigo, String articulo, double stock, double precio) {}

    /** Resultado de una entrada o conteo que no encontró un producto (se borró mientras tanto). */
    public static class ProductoInexistenteException extends SQLException {
        public ProductoInexistenteException(long id) {
            super("No existe el producto " + id);
        }
    }

    @Autowired
    private DataSource dataSource;

    // Se inyecta para que la tabla venta exista antes (los movimientos de venta la referencian por id)
    @Autowired
    private VentaDAO ventaDAO;

    @PostConstruct
    public void crearTablas() throws SQLException {
        String movimientos = "CREATE TABLE IF NOT EXISTS stock_movimiento ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " fecha DATETIME NOT NULL,"
                + " producto_id BIGINT NULL,"
                + " codigo VARCHAR(100),"
                + " articulo VARCHAR(100),"
                + " tipo VARCHAR(10) NOT NULL,"
                + " cantidad DECIMAL(12,3) NOT NULL DEFAULT 0,"
                + " stock_antes DECIMAL(12,3) NULL,"
                + " stock_despues DECIMAL(12,3) NULL,"
                + " precio_antes DOUBLE NULL,"
                + " precio_despues DOUBLE NULL,"
                + " usuario VARCHAR(100),"
                + " venta_id BIGINT NULL,"
                + " conteo_id BIGINT NULL,"
                + " nota VARCHAR(200),"
                + " INDEX idx_stock_mov_fecha (fecha),"
                + " INDEX idx_stock_mov_producto (producto_id),"
                + " INDEX idx_stock_mov_conteo (conteo_id)"
                + ")";
        String conteos = "CREATE TABLE IF NOT EXISTS conteo ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " fecha DATETIME NOT NULL,"
                + " usuario VARCHAR(100),"
                + " nota VARCHAR(200),"
                + " productos INT NOT NULL DEFAULT 0,"
                + " unidades_faltantes DECIMAL(12,3) NOT NULL DEFAULT 0,"
                + " monto_faltante DOUBLE NOT NULL DEFAULT 0,"
                + " unidades_sobrantes DECIMAL(12,3) NOT NULL DEFAULT 0,"
                + " monto_sobrante DOUBLE NOT NULL DEFAULT 0,"
                + " INDEX idx_conteo_fecha (fecha)"
                + ")";
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(movimientos);
            stmt.execute(conteos);
            // Bases de antes de los productos por peso: las cantidades eran enteras
            Esquema.pasarADecimal(stmt, "stock_movimiento", "cantidad", "NOT NULL DEFAULT 0");
            Esquema.pasarADecimal(stmt, "stock_movimiento", "stock_antes", "NULL");
            Esquema.pasarADecimal(stmt, "stock_movimiento", "stock_despues", "NULL");
            Esquema.pasarADecimal(stmt, "conteo", "unidades_faltantes", "NOT NULL DEFAULT 0");
            Esquema.pasarADecimal(stmt, "conteo", "unidades_sobrantes", "NOT NULL DEFAULT 0");
            permitirStockNegativo(stmt);
            TurnoDAO.agregarColumna(stmt, "producto", "por_peso", "BOOLEAN NOT NULL DEFAULT FALSE");
            // Factura electrónica: alícuota de IVA de cada producto (el precio la incluye)
            TurnoDAO.agregarColumna(stmt, "producto", "iva", "DECIMAL(5,2) NOT NULL DEFAULT 21");
        }
    }

    /**
     * El stock puede quedar negativo: si se vende más de lo que dice el sistema, el número negativo muestra
     * el faltante en vez de taparlo con 0. Si la columna se creó sin signo, se cambia, y si una base vieja
     * tiene una restricción CHECK sobre el stock (por ejemplo {@code CHECK (stock >= 0)}), se quita: si no,
     * la base rechaza la venta entera de un producto sin stock.
     * El stock también pasa a admitir decimales, para los productos que se venden por kilo.
     */
    private static void permitirStockNegativo(Statement stmt) throws SQLException {
        boolean sinSigno;
        boolean entero;
        try (ResultSet rs = stmt.executeQuery("SELECT COLUMN_TYPE, DATA_TYPE FROM information_schema.COLUMNS"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'producto' AND COLUMN_NAME = 'stock'")) {
            if (!rs.next()) {
                return;
            }
            sinSigno = rs.getString(1).toLowerCase().contains("unsigned");
            entero = !rs.getString(2).equalsIgnoreCase("decimal");
        }
        List<String> checks = checksDelStock(stmt);
        if (!sinSigno && !entero && checks.isEmpty()) {
            return;
        }
        for (String nombre : checks) {
            try {
                // MySQL 8 y los CHECK de tabla de MariaDB
                stmt.execute("ALTER TABLE producto DROP CONSTRAINT `" + nombre.replace("`", "``") + "`");
            } catch (SQLException e) {
                // MariaDB: un CHECK escrito junto a la columna no se borra por nombre; se va al redefinirla (abajo)
            }
        }
        stmt.execute("ALTER TABLE producto MODIFY COLUMN stock " + Esquema.CANTIDAD + " NOT NULL DEFAULT 0");
    }

    /** Nombres de las restricciones CHECK de la tabla producto que mencionan la columna stock. */
    private static List<String> checksDelStock(Statement stmt) {
        List<String> nombres = new ArrayList<>();
        String sql = "SELECT tc.CONSTRAINT_NAME, cc.CHECK_CLAUSE"
                + " FROM information_schema.TABLE_CONSTRAINTS tc"
                + " JOIN information_schema.CHECK_CONSTRAINTS cc"
                + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                + " WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = 'producto'"
                + " AND tc.CONSTRAINT_TYPE = 'CHECK'";
        try (ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String clausula = rs.getString(2);
                if (clausula != null && clausula.toLowerCase().matches("(?s).*\\bstock\\b.*")) {
                    nombres.add(rs.getString(1));
                }
            }
        } catch (SQLException e) {
            // Bases sin CHECK_CONSTRAINTS (MySQL anterior a 8.0.16): ahí los CHECK no se aplican, no hay nada que quitar
        }
        return nombres;
    }

    // ----- Piezas que usan otras transacciones (venta) -----

    /** Bloquea la fila del producto hasta el fin de la transacción. Null si no existe. */
    public static Fila bloquear(Connection conn, long productoId) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT id, codigo, articulo, stock, precio FROM producto WHERE id = ? FOR UPDATE")) {
            stmt.setLong(1, productoId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new Fila(rs.getLong("id"), rs.getString("codigo"), rs.getString("articulo"),
                        rs.getDouble("stock"), rs.getDouble("precio"));
            }
        }
    }

    public static void fijarStock(Connection conn, long productoId, double stock) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("UPDATE producto SET stock = ? WHERE id = ?")) {
            stmt.setDouble(1, stock);
            stmt.setLong(2, productoId);
            stmt.executeUpdate();
        }
    }

    /** Movimiento de stock a partir de la fila bloqueada: cantidad es el cambio (con signo). */
    public static StockMovimiento movimiento(Fila fila, String tipo, double cantidad, LocalDateTime fecha, String usuario) {
        StockMovimiento m = new StockMovimiento();
        m.setFecha(fecha);
        m.setProductoId(fila.id());
        m.setCodigo(fila.codigo());
        m.setArticulo(fila.articulo());
        m.setTipo(tipo);
        m.setCantidad(Esquema.redondearCantidad(cantidad));
        m.setStockAntes(fila.stock());
        m.setStockDespues(Esquema.redondearCantidad(fila.stock() + cantidad));
        m.setUsuario(usuario);
        return m;
    }

    public static void insertar(Connection conn, StockMovimiento m) throws SQLException {
        String sql = "INSERT INTO stock_movimiento (fecha, producto_id, codigo, articulo, tipo, cantidad, stock_antes,"
                + " stock_despues, precio_antes, precio_despues, usuario, venta_id, conteo_id, nota)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setObject(1, m.getFecha());
            setLong(stmt, 2, m.getProductoId());
            stmt.setString(3, recortar(m.getCodigo(), 100));
            stmt.setString(4, recortar(m.getArticulo(), 100));
            stmt.setString(5, m.getTipo());
            stmt.setDouble(6, m.getCantidad() == null ? 0 : m.getCantidad());
            setDouble(stmt, 7, m.getStockAntes());
            setDouble(stmt, 8, m.getStockDespues());
            setDouble(stmt, 9, m.getPrecioAntes());
            setDouble(stmt, 10, m.getPrecioDespues());
            stmt.setString(11, m.getUsuario());
            setLong(stmt, 12, m.getVentaId());
            setLong(stmt, 13, m.getConteoId());
            stmt.setString(14, recortar(m.getNota(), 200));
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    m.setId(rs.getLong(1));
                }
            }
        }
    }

    /** Guarda un movimiento suelto (alta, edición o baja de un producto). */
    public void registrar(StockMovimiento m) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            insertar(conn, m);
        }
    }

    // ----- Entradas y conteos -----

    /** Suma la mercadería que llegó, en una sola transacción. */
    public List<StockMovimiento> entrada(StockCarga carga, String usuario, LocalDateTime fecha) throws SQLException {
        List<StockMovimiento> hechos = new ArrayList<>();
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                for (StockCarga.Renglon r : carga.getItems()) {
                    Fila fila = bloquear(conn, r.getProductoId());
                    if (fila == null) {
                        throw new ProductoInexistenteException(r.getProductoId());
                    }
                    StockMovimiento m = movimiento(fila, StockMovimiento.ENTRADA, r.getCantidad(), fecha, usuario);
                    m.setNota(carga.getNota());
                    fijarStock(conn, fila.id(), m.getStockDespues());
                    insertar(conn, m);
                    hechos.add(m);
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
        return hechos;
    }

    /**
     * Ajusta el stock de cada producto contado a lo que se contó y registra la diferencia.
     * Los faltantes y sobrantes se valoran al precio de venta actual.
     */
    public Conteo conteo(StockCarga carga, String usuario, LocalDateTime fecha) throws SQLException {
        Conteo c = new Conteo();
        c.setFecha(fecha);
        c.setUsuario(usuario);
        c.setNota(recortar(carga.getNota(), 200));
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement stmt = conn.prepareStatement(
                        "INSERT INTO conteo (fecha, usuario, nota) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    stmt.setObject(1, fecha);
                    stmt.setString(2, usuario);
                    stmt.setString(3, c.getNota());
                    stmt.executeUpdate();
                    try (ResultSet rs = stmt.getGeneratedKeys()) {
                        rs.next();
                        c.setId(rs.getLong(1));
                    }
                }

                double faltan = 0;
                double sobran = 0;
                double montoFaltante = 0;
                double montoSobrante = 0;
                for (StockCarga.Renglon r : carga.getItems()) {
                    Fila fila = bloquear(conn, r.getProductoId());
                    if (fila == null) {
                        throw new ProductoInexistenteException(r.getProductoId());
                    }
                    double diferencia = Esquema.redondearCantidad(r.getCantidad() - fila.stock());
                    StockMovimiento m = movimiento(fila, StockMovimiento.CONTEO, diferencia, fecha, usuario);
                    m.setConteoId(c.getId());
                    m.setPrecioAntes(fila.precio());
                    m.setNota(c.getNota());
                    if (diferencia != 0) {
                        fijarStock(conn, fila.id(), r.getCantidad());
                    }
                    insertar(conn, m);
                    c.getDetalle().add(m);
                    if (diferencia < 0) {
                        faltan += -diferencia;
                        montoFaltante += -diferencia * fila.precio();
                    } else {
                        sobran += diferencia;
                        montoSobrante += diferencia * fila.precio();
                    }
                }
                c.setProductos(c.getDetalle().size());
                faltan = Esquema.redondearCantidad(faltan);
                sobran = Esquema.redondearCantidad(sobran);
                c.setUnidadesFaltantes(faltan);
                c.setMontoFaltante(redondear(montoFaltante));
                c.setUnidadesSobrantes(sobran);
                c.setMontoSobrante(redondear(montoSobrante));

                try (PreparedStatement stmt = conn.prepareStatement("UPDATE conteo SET productos = ?, unidades_faltantes = ?,"
                        + " monto_faltante = ?, unidades_sobrantes = ?, monto_sobrante = ? WHERE id = ?")) {
                    stmt.setInt(1, c.getProductos());
                    stmt.setDouble(2, faltan);
                    stmt.setDouble(3, c.getMontoFaltante());
                    stmt.setDouble(4, sobran);
                    stmt.setDouble(5, c.getMontoSobrante());
                    stmt.setLong(6, c.getId());
                    stmt.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
        return c;
    }

    // ----- Consultas -----

    /** Movimientos en [desde, hasta), del más nuevo al más viejo. Filtros opcionales por producto y tipo. */
    public List<StockMovimiento> movimientos(LocalDateTime desde, LocalDateTime hasta, Long productoId, String tipo,
            int limite) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM stock_movimiento WHERE fecha >= ? AND fecha < ?");
        if (productoId != null) {
            sql.append(" AND producto_id = ?");
        }
        if (tipo != null) {
            sql.append(" AND tipo = ?");
        }
        sql.append(" ORDER BY fecha DESC, id DESC LIMIT ?");
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setObject(i++, desde);
            stmt.setObject(i++, hasta);
            if (productoId != null) {
                stmt.setLong(i++, productoId);
            }
            if (tipo != null) {
                stmt.setString(i++, tipo);
            }
            stmt.setInt(i, limite);
            return leerMovimientos(stmt);
        }
    }

    public List<Conteo> conteos(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        List<Conteo> lista = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT * FROM conteo WHERE fecha >= ? AND fecha < ? ORDER BY fecha DESC, id DESC")) {
            stmt.setObject(1, desde);
            stmt.setObject(2, hasta);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(mapearConteo(rs));
                }
            }
        }
        return lista;
    }

    /** Un conteo con el detalle de cada producto (los faltantes primero). Null si no existe. */
    public Conteo conteo(long id) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Conteo c;
            try (PreparedStatement stmt = conn.prepareStatement("SELECT * FROM conteo WHERE id = ?")) {
                stmt.setLong(1, id);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    c = mapearConteo(rs);
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT * FROM stock_movimiento WHERE conteo_id = ? ORDER BY cantidad * COALESCE(precio_antes, 0), id")) {
                stmt.setLong(1, id);
                c.setDetalle(leerMovimientos(stmt));
            }
            return c;
        }
    }

    private static Conteo mapearConteo(ResultSet rs) throws SQLException {
        Conteo c = new Conteo();
        c.setId(rs.getLong("id"));
        c.setFecha(rs.getObject("fecha", LocalDateTime.class));
        c.setUsuario(rs.getString("usuario"));
        c.setNota(rs.getString("nota"));
        c.setProductos(rs.getInt("productos"));
        c.setUnidadesFaltantes(rs.getDouble("unidades_faltantes"));
        c.setMontoFaltante(rs.getDouble("monto_faltante"));
        c.setUnidadesSobrantes(rs.getDouble("unidades_sobrantes"));
        c.setMontoSobrante(rs.getDouble("monto_sobrante"));
        return c;
    }

    private static List<StockMovimiento> leerMovimientos(PreparedStatement stmt) throws SQLException {
        List<StockMovimiento> lista = new ArrayList<>();
        try (ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                StockMovimiento m = new StockMovimiento();
                m.setId(rs.getLong("id"));
                m.setFecha(rs.getObject("fecha", LocalDateTime.class));
                m.setProductoId(getLong(rs, "producto_id"));
                m.setCodigo(rs.getString("codigo"));
                m.setArticulo(rs.getString("articulo"));
                m.setTipo(rs.getString("tipo"));
                m.setCantidad(rs.getDouble("cantidad"));
                m.setStockAntes(getDouble(rs, "stock_antes"));
                m.setStockDespues(getDouble(rs, "stock_despues"));
                m.setPrecioAntes(getDouble(rs, "precio_antes"));
                m.setPrecioDespues(getDouble(rs, "precio_despues"));
                m.setUsuario(rs.getString("usuario"));
                m.setVentaId(getLong(rs, "venta_id"));
                m.setConteoId(getLong(rs, "conteo_id"));
                m.setNota(rs.getString("nota"));
                lista.add(m);
            }
        }
        return lista;
    }

    // ----- Utilidades -----

    private static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    private static String recortar(String texto, int maximo) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String t = texto.trim();
        return t.length() <= maximo ? t : t.substring(0, maximo);
    }

    private static Long getLong(ResultSet rs, String columna) throws SQLException {
        long v = rs.getLong(columna);
        return rs.wasNull() ? null : v;
    }

    private static Double getDouble(ResultSet rs, String columna) throws SQLException {
        double v = rs.getDouble(columna);
        return rs.wasNull() ? null : v;
    }

    private static void setLong(PreparedStatement stmt, int i, Long v) throws SQLException {
        if (v == null) {
            stmt.setNull(i, Types.BIGINT);
        } else {
            stmt.setLong(i, v);
        }
    }

    private static void setDouble(PreparedStatement stmt, int i, Double v) throws SQLException {
        if (v == null) {
            stmt.setNull(i, Types.DOUBLE);
        } else {
            stmt.setDouble(i, v);
        }
    }
}
