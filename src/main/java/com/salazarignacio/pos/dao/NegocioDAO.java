package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Negocio;
import jakarta.annotation.PostConstruct;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/** Los datos del negocio: una sola fila (id = 1). Si todavía no se cargaron, se usa "Mi negocio". */
@Repository
public class NegocioDAO {

    @Autowired
    private DataSource dataSource;

    @PostConstruct
    public void crearTabla() throws SQLException {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS negocio ("
                    + " id INT PRIMARY KEY,"
                    + " nombre VARCHAR(80) NOT NULL,"
                    + " direccion VARCHAR(150) NULL,"
                    + " telefono VARCHAR(50) NULL)");
        }
    }

    public Negocio leer() throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT nombre, direccion, telefono FROM negocio WHERE id = 1");
                ResultSet rs = stmt.executeQuery()) {
            if (rs.next()) {
                return new Negocio(rs.getString("nombre"), rs.getString("direccion"), rs.getString("telefono"));
            }
            return new Negocio(Negocio.NOMBRE_POR_DEFECTO, null, null);
        }
    }

    public void guardar(Negocio negocio) throws SQLException {
        String sql = "INSERT INTO negocio (id, nombre, direccion, telefono) VALUES (1, ?, ?, ?)"
                + " ON DUPLICATE KEY UPDATE nombre = VALUES(nombre), direccion = VALUES(direccion), telefono = VALUES(telefono)";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, negocio.getNombre());
            stmt.setString(2, negocio.getDireccion());
            stmt.setString(3, negocio.getTelefono());
            stmt.executeUpdate();
        }
    }
}
