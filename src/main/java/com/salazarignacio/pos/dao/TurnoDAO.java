package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.CajaMovimiento;
import com.salazarignacio.pos.model.Turno;
import jakarta.annotation.PostConstruct;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

@Repository
public class TurnoDAO {

    @Autowired
    private DataSource dataSource;

    // Se inyectan para que sus tablas (venta, cuenta_movimiento) ya existan
    // cuando acá se les agregan las columnas de medio de pago y turno.
    @Autowired
    private VentaDAO ventaDAO;

    @Autowired
    private ClienteDAO clienteDAO;

    /** Crea las tablas de caja y agrega las columnas nuevas a ventas y pagos de fiado si faltan. */
    @PostConstruct
    public void crearTablas() throws SQLException {
        String turno = "CREATE TABLE IF NOT EXISTS turno ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " usuario VARCHAR(100) NOT NULL,"
                + " apertura DATETIME NOT NULL,"
                + " cierre DATETIME NULL,"
                + " monto_inicial DOUBLE NOT NULL,"
                + " monto_contado DOUBLE NULL,"
                + " nota VARCHAR(200),"
                + " cerrado_por VARCHAR(100),"
                + " INDEX idx_turno_usuario (usuario, cierre),"
                + " INDEX idx_turno_apertura (apertura)"
                + ")";
        String movimiento = "CREATE TABLE IF NOT EXISTS caja_movimiento ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " turno_id BIGINT NOT NULL,"
                + " fecha DATETIME NOT NULL,"
                + " tipo VARCHAR(10) NOT NULL,"
                + " monto DOUBLE NOT NULL,"
                + " nota VARCHAR(200),"
                + " usuario VARCHAR(100),"
                + " INDEX idx_caja_mov_turno (turno_id),"
                + " FOREIGN KEY (turno_id) REFERENCES turno(id) ON DELETE CASCADE"
                + ")";
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(turno);
            stmt.execute(movimiento);
            agregarColumna(stmt, "venta", "medio_pago", "VARCHAR(20) NULL");
            agregarColumna(stmt, "venta", "turno_id", "BIGINT NULL, ADD INDEX idx_venta_turno (turno_id)");
            agregarColumna(stmt, "cuenta_movimiento", "medio_pago", "VARCHAR(20) NULL");
            agregarColumna(stmt, "cuenta_movimiento", "turno_id", "BIGINT NULL, ADD INDEX idx_cuenta_mov_turno (turno_id)");
            // Con fondo de caja: lo que el cajero contó al abrir (monto_inicial pasa a ser el fondo)
            agregarColumna(stmt, "turno", "monto_declarado", "DOUBLE NULL");
            stmt.execute("CREATE TABLE IF NOT EXISTS caja_config (id INT PRIMARY KEY, fondo DOUBLE NULL)");
        }
    }

    /** MySQL no tiene "ADD COLUMN IF NOT EXISTS": se consulta antes. */
    public static void agregarColumna(Statement stmt, String tabla, String columna, String definicion) throws SQLException {
        try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM information_schema.COLUMNS"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '" + tabla + "' AND COLUMN_NAME = '" + columna + "'")) {
            rs.next();
            if (rs.getInt(1) > 0) {
                return;
            }
        }
        stmt.execute("ALTER TABLE " + tabla + " ADD COLUMN " + columna + " " + definicion);
    }

    private Turno mapear(ResultSet rs) throws SQLException {
        Turno t = new Turno();
        t.setId(rs.getLong("id"));
        t.setUsuario(rs.getString("usuario"));
        t.setApertura(rs.getObject("apertura", LocalDateTime.class));
        t.setCierre(rs.getObject("cierre", LocalDateTime.class));
        t.setMontoInicial(rs.getDouble("monto_inicial"));
        double declarado = rs.getDouble("monto_declarado");
        t.setMontoDeclarado(rs.wasNull() ? null : declarado);
        double contado = rs.getDouble("monto_contado");
        t.setMontoContado(rs.wasNull() ? null : contado);
        t.setNota(rs.getString("nota"));
        t.setCerradoPor(rs.getString("cerrado_por"));
        return t;
    }

    /** Turno abierto de un usuario, sin resumen (o null). */
    public Turno abiertoDe(String usuario) throws SQLException {
        String sql = "SELECT * FROM turno WHERE usuario = ? AND cierre IS NULL ORDER BY id DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, usuario);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        }
    }

    /** La caja abierta, de quien sea (el negocio tiene un solo cajón), sin resumen (o null). */
    public Turno abierto() throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT * FROM turno WHERE cierre IS NULL ORDER BY id DESC LIMIT 1");
                ResultSet rs = stmt.executeQuery()) {
            return rs.next() ? mapear(rs) : null;
        }
    }

    /** Turno con su resumen (o null). */
    public Turno leer(long id) throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM turno WHERE id = ?")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Turno t = mapear(rs);
                cargarResumen(conn, t);
                return t;
            }
        }
    }

    /** Turnos abiertos en [desde, hasta) más los que siguen abiertos, del más nuevo al más viejo, con su resumen. */
    public List<Turno> leerEntre(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        String sql = "SELECT * FROM turno WHERE (apertura >= ? AND apertura < ?) OR cierre IS NULL"
                + " ORDER BY apertura DESC, id DESC";
        List<Turno> lista = new ArrayList<>();
        try (Connection conn = dataSource.getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setObject(1, desde);
                stmt.setObject(2, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        lista.add(mapear(rs));
                    }
                }
            }
            for (Turno t : lista) {
                cargarResumen(conn, t);
            }
        }
        return lista;
    }

    public void abrir(Turno t) throws SQLException {
        String sql = "INSERT INTO turno (usuario, apertura, monto_inicial, monto_declarado, nota) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, t.getUsuario());
            stmt.setObject(2, t.getApertura());
            stmt.setDouble(3, t.getMontoInicial());
            stmt.setObject(4, t.getMontoDeclarado());
            stmt.setString(5, t.getNota());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    t.setId(rs.getLong(1));
                }
            }
        }
    }

    /** Cierra el turno si sigue abierto. Devuelve false si ya estaba cerrado. */
    public boolean cerrar(long id, LocalDateTime cierre, double contado, String nota, String cerradoPor) throws SQLException {
        String sql = "UPDATE turno SET cierre = ?, monto_contado = ?, nota = COALESCE(?, nota), cerrado_por = ?"
                + " WHERE id = ? AND cierre IS NULL";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, cierre);
            stmt.setDouble(2, contado);
            stmt.setString(3, nota);
            stmt.setString(4, cerradoPor);
            stmt.setLong(5, id);
            return stmt.executeUpdate() == 1;
        }
    }

    public void agregarMovimiento(CajaMovimiento m) throws SQLException {
        String sql = "INSERT INTO caja_movimiento (turno_id, fecha, tipo, monto, nota, usuario, autorizado_por) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setLong(1, m.getTurnoId());
            stmt.setObject(2, m.getFecha());
            stmt.setString(3, m.getTipo());
            stmt.setDouble(4, m.getMonto());
            stmt.setString(5, m.getNota());
            stmt.setString(6, m.getUsuario());
            stmt.setString(7, m.getAutorizadoPor());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    m.setId(rs.getLong(1));
                }
            }
        }
    }

    /**
     * Llena los totales "crudos" del turno: ventas y cobros de fiado por medio de pago, y los movimientos de caja.
     * El efectivo esperado y la diferencia los calcula TurnoService.
     */
    private void cargarResumen(Connection conn, Turno t) throws SQLException {
        String sqlVentas = "SELECT COALESCE(medio_pago, 'EFECTIVO') AS medio, COUNT(*) AS cantidad, SUM(total) AS total"
                + " FROM venta WHERE turno_id = ? GROUP BY COALESCE(medio_pago, 'EFECTIVO')";
        try (PreparedStatement stmt = conn.prepareStatement(sqlVentas)) {
            stmt.setLong(1, t.getId());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    t.getVentasPorMedio().put(rs.getString("medio"), rs.getDouble("total"));
                    t.getCantidadPorMedio().put(rs.getString("medio"), rs.getInt("cantidad"));
                }
            }
        }
        String sqlCobros = "SELECT COALESCE(medio_pago, 'EFECTIVO') AS medio, SUM(monto) AS total FROM cuenta_movimiento"
                + " WHERE turno_id = ? AND tipo = 'pago' GROUP BY COALESCE(medio_pago, 'EFECTIVO')";
        try (PreparedStatement stmt = conn.prepareStatement(sqlCobros)) {
            stmt.setLong(1, t.getId());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    t.getCobrosFiadoPorMedio().put(rs.getString("medio"), rs.getDouble("total"));
                }
            }
        }
        String sqlMov = "SELECT * FROM caja_movimiento WHERE turno_id = ? ORDER BY fecha, id";
        try (PreparedStatement stmt = conn.prepareStatement(sqlMov)) {
            stmt.setLong(1, t.getId());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    CajaMovimiento m = new CajaMovimiento();
                    m.setId(rs.getLong("id"));
                    m.setTurnoId(t.getId());
                    m.setFecha(rs.getObject("fecha", LocalDateTime.class));
                    m.setTipo(rs.getString("tipo"));
                    m.setMonto(rs.getDouble("monto"));
                    m.setNota(rs.getString("nota"));
                    m.setUsuario(rs.getString("usuario"));
                    m.setAutorizadoPor(rs.getString("autorizado_por"));
                    t.getMovimientos().add(m);
                }
            }
        }
        t.setAnulaciones(AnulacionDAO.leerDeTurno(conn, t.getId()));
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT COUNT(*) FROM venta WHERE turno_id = ? AND autorizado_por IS NOT NULL")) {
            stmt.setLong(1, t.getId());
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                t.setVentasAutorizadas(rs.getInt(1));
            }
        }
    }

    /** Fondo de caja: el efectivo con el que empieza cada turno (null si no se usa). */
    public Double fondo() throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT fondo FROM caja_config WHERE id = 1");
                ResultSet rs = stmt.executeQuery()) {
            if (rs.next()) {
                double fondo = rs.getDouble("fondo");
                return rs.wasNull() ? null : fondo;
            }
            return null;
        }
    }

    public void guardarFondo(Double fondo) throws SQLException {
        String sql = "INSERT INTO caja_config (id, fondo) VALUES (1, ?) ON DUPLICATE KEY UPDATE fondo = VALUES(fondo)";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, fondo);
            stmt.executeUpdate();
        }
    }
}
