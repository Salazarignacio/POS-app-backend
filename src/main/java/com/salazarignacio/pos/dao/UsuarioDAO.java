package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.model.Usuario;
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
public class UsuarioDAO {

    /** Usuario con el hash de su contraseña: solo para validar el login, nunca sale de la API. */
    public record ConHash(Usuario usuario, String hash) {}

    @Autowired
    private DataSource dataSource;

    /** Crea la tabla de usuarios si no existe. */
    @PostConstruct
    public void crearTablas() throws SQLException {
        String sql = "CREATE TABLE IF NOT EXISTS usuario ("
                + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                + " nombre VARCHAR(50) NOT NULL UNIQUE,"
                + " hash VARCHAR(100) NOT NULL,"
                + " rol VARCHAR(10) NOT NULL,"
                + " activo BOOLEAN NOT NULL DEFAULT TRUE,"
                + " creado DATETIME NOT NULL"
                + ")";
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        }
    }

    private Usuario mapear(ResultSet rs) throws SQLException {
        Usuario u = new Usuario();
        u.setId(rs.getLong("id"));
        u.setNombre(rs.getString("nombre"));
        u.setRol(rs.getString("rol"));
        u.setActivo(rs.getBoolean("activo"));
        u.setCreado(rs.getObject("creado", LocalDateTime.class));
        return u;
    }

    public List<Usuario> leerTodos() throws SQLException {
        List<Usuario> lista = new ArrayList<>();
        String sql = "SELECT * FROM usuario ORDER BY activo DESC, nombre";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql);
                ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                lista.add(mapear(rs));
            }
        }
        return lista;
    }

    public Usuario leer(long id) throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM usuario WHERE id = ?")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        }
    }

    /** Busca por nombre sin distinguir mayúsculas (la columna usa la intercalación de la base). */
    public ConHash leerPorNombre(String nombre) throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM usuario WHERE nombre = ?")) {
            stmt.setString(1, nombre);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? new ConHash(mapear(rs), rs.getString("hash")) : null;
            }
        }
    }

    public void crear(Usuario u, String hash) throws SQLException {
        String sql = "INSERT INTO usuario (nombre, hash, rol, activo, creado) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, u.getNombre());
            stmt.setString(2, hash);
            stmt.setString(3, u.getRol());
            stmt.setBoolean(4, u.getActivo());
            stmt.setObject(5, u.getCreado());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    u.setId(rs.getLong(1));
                }
            }
        }
    }

    /** Cambia rol y estado; el hash solo si viene uno nuevo. */
    public void actualizar(Usuario u, String hashNuevo) throws SQLException {
        String sql = hashNuevo == null
                ? "UPDATE usuario SET rol = ?, activo = ? WHERE id = ?"
                : "UPDATE usuario SET rol = ?, activo = ?, hash = ? WHERE id = ?";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, u.getRol());
            stmt.setBoolean(2, u.getActivo());
            if (hashNuevo == null) {
                stmt.setLong(3, u.getId());
            } else {
                stmt.setString(3, hashNuevo);
                stmt.setLong(4, u.getId());
            }
            stmt.executeUpdate();
        }
    }
}
