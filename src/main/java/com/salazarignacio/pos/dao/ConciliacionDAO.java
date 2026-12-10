package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Conciliacion;
import jakarta.annotation.PostConstruct;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * Conciliación de los cobros que no son en efectivo: lo que dice el sistema (ventas y pagos de fiado con
 * débito, crédito, transferencia o QR) y lo que el administrador ve en el posnet o en la billetera.
 */
@Repository
public class ConciliacionDAO {

    /** Medios que pasan por un banco o billetera: los que se pueden conciliar. */
    public static final List<String> MEDIOS = List.of("DEBITO", "CREDITO", "QR", "TRANSFERENCIA");
    private static final String EN_MEDIOS = "('DEBITO', 'CREDITO', 'QR', 'TRANSFERENCIA')";

    /** Lo que el administrador cargó para un medio en un día. */
    public record Real(double monto, String usuario, LocalDateTime actualizado) {}

    @Autowired
    private DataSource dataSource;

    @PostConstruct
    public void crearTabla() throws SQLException {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS conciliacion ("
                    + " fecha DATE NOT NULL,"
                    + " medio VARCHAR(20) NOT NULL,"
                    + " monto_real DOUBLE NOT NULL,"
                    + " usuario VARCHAR(100),"
                    + " actualizado DATETIME NOT NULL,"
                    + " PRIMARY KEY (fecha, medio))");
        }
    }

    /** Ventas sin anular y pagos de fiado del día, con medios que no son efectivo, en orden de hora. */
    public List<Conciliacion.Operacion> operaciones(LocalDate dia) throws SQLException {
        String sql = "SELECT 'VENTA' AS tipo, v.id, v.fecha, v.usuario, v.total AS monto, v.medio_pago, v.operacion,"
                + " NULL AS cliente FROM venta v"
                + " WHERE v.fecha >= ? AND v.fecha < ? AND v.anulada_en IS NULL AND v.medio_pago IN " + EN_MEDIOS
                + " UNION ALL"
                + " SELECT 'COBRO_FIADO', m.id, m.fecha, m.usuario, m.monto, m.medio_pago, NULL, c.nombre"
                + " FROM cuenta_movimiento m JOIN cliente c ON c.id = m.cliente_id"
                + " WHERE m.tipo = 'pago' AND m.fecha >= ? AND m.fecha < ? AND m.medio_pago IN " + EN_MEDIOS
                + " ORDER BY fecha, id";
        List<Conciliacion.Operacion> lista = new ArrayList<>();
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, dia.atStartOfDay());
            stmt.setObject(2, dia.plusDays(1).atStartOfDay());
            stmt.setObject(3, dia.atStartOfDay());
            stmt.setObject(4, dia.plusDays(1).atStartOfDay());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new Conciliacion.Operacion(rs.getString("tipo"), rs.getLong("id"),
                            rs.getObject("fecha", LocalDateTime.class), rs.getString("usuario"), rs.getDouble("monto"),
                            rs.getString("medio_pago"), rs.getString("operacion"), rs.getString("cliente")));
                }
            }
        }
        return lista;
    }

    public Map<String, Real> reales(LocalDate dia) throws SQLException {
        Map<String, Real> reales = new LinkedHashMap<>();
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT medio, monto_real, usuario, actualizado FROM conciliacion WHERE fecha = ?")) {
            stmt.setObject(1, dia);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    reales.put(rs.getString("medio"), new Real(rs.getDouble("monto_real"), rs.getString("usuario"),
                            rs.getObject("actualizado", LocalDateTime.class)));
                }
            }
        }
        return reales;
    }

    /** Guarda lo que dice el posnet o la billetera para ese día y medio (null lo borra). */
    public void guardar(LocalDate dia, String medio, Double monto, String usuario, LocalDateTime ahora) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            if (monto == null) {
                try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM conciliacion WHERE fecha = ? AND medio = ?")) {
                    stmt.setObject(1, dia);
                    stmt.setString(2, medio);
                    stmt.executeUpdate();
                }
                return;
            }
            String sql = "INSERT INTO conciliacion (fecha, medio, monto_real, usuario, actualizado) VALUES (?, ?, ?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE monto_real = VALUES(monto_real), usuario = VALUES(usuario),"
                    + " actualizado = VALUES(actualizado)";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setObject(1, dia);
                stmt.setString(2, medio);
                stmt.setDouble(3, monto);
                stmt.setString(4, usuario);
                stmt.setObject(5, ahora);
                stmt.executeUpdate();
            }
        }
    }
}
