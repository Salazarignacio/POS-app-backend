package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Anulacion;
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

@Repository
public class AnulacionDAO {

    @Autowired
    private DataSource dataSource;

    // Se inyectan para que sus tablas ya existan cuando acá se les agregan columnas
    @Autowired
    private VentaDAO ventaDAO;

    @Autowired
    private TurnoDAO turnoDAO;

    /** Crea la tabla de anulaciones y agrega las columnas de control (quién autorizó, precio de lista). */
    @PostConstruct
    public void crearTablas() throws SQLException {
        String sql = "CREATE TABLE IF NOT EXISTS anulacion ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " fecha DATETIME NOT NULL,"
                + " usuario VARCHAR(100),"
                + " turno_id BIGINT NULL,"
                + " venta_id BIGINT NULL,"
                + " tipo VARCHAR(10) NOT NULL,"
                + " producto_id BIGINT NULL,"
                + " codigo VARCHAR(100),"
                + " articulo VARCHAR(100) NOT NULL,"
                + " cantidad DECIMAL(12,3) NOT NULL,"
                + " precio_unitario DOUBLE NOT NULL,"
                + " monto DOUBLE NOT NULL,"
                + " INDEX idx_anulacion_turno (turno_id),"
                + " INDEX idx_anulacion_fecha (fecha)"
                + ")";
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
            TurnoDAO.agregarColumna(stmt, "venta", "autorizado_por", "VARCHAR(100) NULL");
            TurnoDAO.agregarColumna(stmt, "venta_item", "precio_lista", "DOUBLE NULL");
            TurnoDAO.agregarColumna(stmt, "caja_movimiento", "autorizado_por", "VARCHAR(100) NULL");
            Esquema.pasarADecimal(stmt, "anulacion", "cantidad", "NOT NULL");
        }
    }

    /** Inserta una anulación usando la conexión (y la transacción) de quien llama. */
    public static void insertar(Connection conn, Anulacion a) throws SQLException {
        String sql = "INSERT INTO anulacion (fecha, usuario, turno_id, venta_id, tipo, producto_id, codigo, articulo,"
                + " cantidad, precio_unitario, monto) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setObject(1, a.getFecha());
            stmt.setString(2, a.getUsuario());
            setLong(stmt, 3, a.getTurnoId());
            setLong(stmt, 4, a.getVentaId());
            stmt.setString(5, a.getTipo());
            setLong(stmt, 6, a.getProductoId());
            stmt.setString(7, a.getCodigo());
            stmt.setString(8, a.getArticulo());
            stmt.setDouble(9, a.getCantidad());
            stmt.setDouble(10, a.getPrecioUnitario());
            stmt.setDouble(11, a.getMonto());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    a.setId(rs.getLong(1));
                }
            }
        }
    }

    /** Guarda las anulaciones de un carrito cancelado, todas juntas. */
    public void crear(List<Anulacion> anulaciones) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                for (Anulacion a : anulaciones) {
                    insertar(conn, a);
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

    /** Anulaciones de un turno, de la más vieja a la más nueva. */
    public static List<Anulacion> leerDeTurno(Connection conn, long turnoId) throws SQLException {
        List<Anulacion> lista = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement("SELECT * FROM anulacion WHERE turno_id = ? ORDER BY fecha, id")) {
            stmt.setLong(1, turnoId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Anulacion a = new Anulacion();
                    a.setId(rs.getLong("id"));
                    a.setFecha(rs.getObject("fecha", LocalDateTime.class));
                    a.setUsuario(rs.getString("usuario"));
                    a.setTurnoId(turnoId);
                    long ventaId = rs.getLong("venta_id");
                    a.setVentaId(rs.wasNull() ? null : ventaId);
                    a.setTipo(rs.getString("tipo"));
                    long productoId = rs.getLong("producto_id");
                    a.setProductoId(rs.wasNull() ? null : productoId);
                    a.setCodigo(rs.getString("codigo"));
                    a.setArticulo(rs.getString("articulo"));
                    a.setCantidad(rs.getDouble("cantidad"));
                    a.setPrecioUnitario(rs.getDouble("precio_unitario"));
                    a.setMonto(rs.getDouble("monto"));
                    lista.add(a);
                }
            }
        }
        return lista;
    }

    private static void setLong(PreparedStatement stmt, int i, Long valor) throws SQLException {
        if (valor == null) {
            stmt.setNull(i, Types.BIGINT);
        } else {
            stmt.setLong(i, valor);
        }
    }
}
