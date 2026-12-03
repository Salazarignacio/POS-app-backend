package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Cliente;
import com.salazarignacio.pos.model.Movimiento;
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
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Repository;

@Repository
@DependsOn("ventaDAO") // las tablas de fiado referencian a venta
public class ClienteDAO {

    @Autowired
    private DataSource dataSource;

    /** Crea las tablas de fiado y la columna venta.cliente_id si no existen. */
    @PostConstruct
    public void crearTablas() throws SQLException {
        String cliente = "CREATE TABLE IF NOT EXISTS cliente ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " nombre VARCHAR(100) NOT NULL,"
                + " telefono VARCHAR(40),"
                + " creado DATETIME NOT NULL"
                + ")";
        String movimiento = "CREATE TABLE IF NOT EXISTS cuenta_movimiento ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " cliente_id BIGINT NOT NULL,"
                + " fecha DATETIME NOT NULL,"
                + " tipo VARCHAR(10) NOT NULL,"
                + " monto DOUBLE NOT NULL,"
                + " venta_id BIGINT NULL,"
                + " nota VARCHAR(200),"
                + " INDEX idx_mov_cliente (cliente_id, fecha),"
                + " FOREIGN KEY (cliente_id) REFERENCES cliente(id) ON DELETE CASCADE,"
                + " FOREIGN KEY (venta_id) REFERENCES venta(id) ON DELETE SET NULL"
                + ")";
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(cliente);
            stmt.execute(movimiento);
            // MySQL no tiene "ADD COLUMN IF NOT EXISTS": se consulta antes
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM information_schema.COLUMNS"
                    + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venta' AND COLUMN_NAME = 'cliente_id'")) {
                rs.next();
                if (rs.getInt(1) == 0) {
                    stmt.execute("ALTER TABLE venta ADD COLUMN cliente_id BIGINT NULL, ADD INDEX idx_venta_cliente (cliente_id)");
                }
            }
        }
    }

    private static final String SQL_CLIENTES = "SELECT c.id, c.nombre, c.telefono,"
            + " COALESCE(SUM(CASE WHEN m.tipo = 'compra' THEN m.monto WHEN m.tipo = 'pago' THEN -m.monto ELSE 0 END), 0) AS saldo,"
            + " MAX(m.fecha) AS ultimo"
            + " FROM cliente c LEFT JOIN cuenta_movimiento m ON m.cliente_id = c.id";

    private Cliente mapear(ResultSet rs) throws SQLException {
        Cliente c = new Cliente();
        c.setId(rs.getLong("id"));
        c.setNombre(rs.getString("nombre"));
        c.setTelefono(rs.getString("telefono"));
        c.setSaldo(Math.round(rs.getDouble("saldo") * 100.0) / 100.0);
        c.setUltimoMovimiento(rs.getObject("ultimo", LocalDateTime.class));
        return c;
    }

    public List<Cliente> leerTodos() throws SQLException {
        List<Cliente> lista = new ArrayList<>();
        String sql = SQL_CLIENTES + " GROUP BY c.id, c.nombre, c.telefono ORDER BY saldo DESC, c.nombre";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql);
                ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                lista.add(mapear(rs));
            }
        }
        return lista;
    }

    public Cliente leer(long id) throws SQLException {
        String sql = SQL_CLIENTES + " WHERE c.id = ? GROUP BY c.id, c.nombre, c.telefono";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        }
    }

    public void crear(Cliente c, LocalDateTime ahora) throws SQLException {
        String sql = "INSERT INTO cliente (nombre, telefono, creado) VALUES (?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, c.getNombre());
            stmt.setString(2, c.getTelefono());
            stmt.setObject(3, ahora);
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    c.setId(rs.getLong(1));
                }
            }
        }
    }

    public boolean actualizar(long id, Cliente c) throws SQLException {
        String sql = "UPDATE cliente SET nombre = ?, telefono = ? WHERE id = ?";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, c.getNombre());
            stmt.setString(2, c.getTelefono());
            stmt.setLong(3, id);
            return stmt.executeUpdate() > 0;
        }
    }

    /** Borra el cliente y sus movimientos. Las ventas fiadas quedan en el historial sin cliente. */
    public void eliminar(long id) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement stmt = conn.prepareStatement("UPDATE venta SET cliente_id = NULL WHERE cliente_id = ?")) {
                    stmt.setLong(1, id);
                    stmt.executeUpdate();
                }
                try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM cliente WHERE id = ?")) {
                    stmt.setLong(1, id);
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
    }

    public void registrarMovimiento(Movimiento m) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            insertarMovimiento(conn, m);
        }
    }

    /** Inserta un movimiento usando una conexión existente (para hacerlo dentro de otra transacción). */
    public static void insertarMovimiento(Connection conn, Movimiento m) throws SQLException {
        String sql = "INSERT INTO cuenta_movimiento (cliente_id, fecha, tipo, monto, venta_id, nota, medio_pago, turno_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setLong(1, m.getClienteId());
            stmt.setObject(2, m.getFecha());
            stmt.setString(3, m.getTipo());
            stmt.setDouble(4, m.getMonto());
            if (m.getVentaId() != null) {
                stmt.setLong(5, m.getVentaId());
            } else {
                stmt.setNull(5, Types.BIGINT);
            }
            stmt.setString(6, m.getNota());
            stmt.setString(7, m.getMedioPago());
            if (m.getTurnoId() != null) {
                stmt.setLong(8, m.getTurnoId());
            } else {
                stmt.setNull(8, Types.BIGINT);
            }
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    m.setId(rs.getLong(1));
                }
            }
        }
    }

    /** Movimientos del cliente, del más nuevo al más viejo; las compras traen el detalle de la venta. */
    public List<Movimiento> leerMovimientos(long clienteId) throws SQLException {
        Map<Long, Movimiento> porVenta = new LinkedHashMap<>();
        List<Movimiento> lista = new ArrayList<>();
        String sql = "SELECT * FROM cuenta_movimiento WHERE cliente_id = ? ORDER BY fecha DESC, id DESC";
        String sqlItems = "SELECT vi.* FROM venta_item vi JOIN cuenta_movimiento m ON m.venta_id = vi.venta_id"
                + " WHERE m.cliente_id = ? ORDER BY vi.id";
        try (Connection conn = dataSource.getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setLong(1, clienteId);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Movimiento m = new Movimiento();
                        m.setId(rs.getLong("id"));
                        m.setClienteId(rs.getLong("cliente_id"));
                        m.setFecha(rs.getObject("fecha", LocalDateTime.class));
                        m.setTipo(rs.getString("tipo"));
                        m.setMonto(rs.getDouble("monto"));
                        long ventaId = rs.getLong("venta_id");
                        m.setVentaId(rs.wasNull() ? null : ventaId);
                        m.setNota(rs.getString("nota"));
                        m.setMedioPago(rs.getString("medio_pago"));
                        lista.add(m);
                        if (m.getVentaId() != null) {
                            porVenta.put(m.getVentaId(), m);
                        }
                    }
                }
            }
            if (!porVenta.isEmpty()) {
                try (PreparedStatement stmt = conn.prepareStatement(sqlItems)) {
                    stmt.setLong(1, clienteId);
                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            Movimiento m = porVenta.get(rs.getLong("venta_id"));
                            if (m == null) {
                                continue;
                            }
                            VentaItem it = new VentaItem();
                            it.setId(rs.getLong("id"));
                            it.setArticulo(rs.getString("articulo"));
                            it.setCodigo(rs.getString("codigo"));
                            it.setPrecioUnitario(rs.getDouble("precio_unitario"));
                            it.setCantidad(rs.getInt("cantidad"));
                            it.setSubtotal(rs.getDouble("subtotal"));
                            m.getItems().add(it);
                        }
                    }
                }
            }
        }
        return lista;
    }
}
