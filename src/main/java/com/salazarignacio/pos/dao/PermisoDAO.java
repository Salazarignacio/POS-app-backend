package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Permiso;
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
 * Permisos que el administrador cambió. Una acción sin fila usa su valor por defecto (ver Accion),
 * así que agregar acciones nuevas no necesita migrar datos.
 */
@Repository
public class PermisoDAO {

    @Autowired
    private DataSource dataSource;

    @PostConstruct
    public void crearTabla() throws SQLException {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS permiso ("
                    + " rol VARCHAR(10) NOT NULL,"
                    + " accion VARCHAR(40) NOT NULL,"
                    + " estado VARCHAR(15) NOT NULL,"
                    + " tope DECIMAL(12,2) NULL,"
                    + " modificado_por VARCHAR(100) NULL,"
                    + " modificado_en DATETIME NULL,"
                    + " PRIMARY KEY (rol, accion))");
        }
    }

    public List<Permiso> leerTodos() throws SQLException {
        List<Permiso> lista = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM permiso");
                ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                Permiso p = new Permiso(rs.getString("rol"), rs.getString("accion"), rs.getString("estado"), null);
                double tope = rs.getDouble("tope");
                p.setTope(rs.wasNull() ? null : tope);
                p.setModificadoPor(rs.getString("modificado_por"));
                p.setModificadoEn(rs.getObject("modificado_en", LocalDateTime.class));
                lista.add(p);
            }
        }
        return lista;
    }

    /** Guarda todos los cambios juntos: o se aplican todos o ninguno. */
    public void guardar(List<Permiso> permisos) throws SQLException {
        String sql = "INSERT INTO permiso (rol, accion, estado, tope, modificado_por, modificado_en)"
                + " VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE estado = VALUES(estado), tope = VALUES(tope),"
                + " modificado_por = VALUES(modificado_por), modificado_en = VALUES(modificado_en)";
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                for (Permiso p : permisos) {
                    stmt.setString(1, p.getRol());
                    stmt.setString(2, p.getAccion());
                    stmt.setString(3, p.getEstado());
                    if (p.getTope() == null) {
                        stmt.setNull(4, Types.DECIMAL);
                    } else {
                        stmt.setDouble(4, p.getTope());
                    }
                    stmt.setString(5, p.getModificadoPor());
                    stmt.setObject(6, p.getModificadoEn());
                    stmt.addBatch();
                }
                stmt.executeBatch();
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /** Vuelve todo a los valores por defecto. */
    public void borrarTodos() throws SQLException {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DELETE FROM permiso");
        }
    }
}
