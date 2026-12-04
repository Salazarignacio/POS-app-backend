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
            // Factura electrónica
            TurnoDAO.agregarColumna(stmt, "negocio", "facturacion", "BOOLEAN NOT NULL DEFAULT FALSE");
            TurnoDAO.agregarColumna(stmt, "negocio", "razon_social", "VARCHAR(120) NULL");
            TurnoDAO.agregarColumna(stmt, "negocio", "cuit", "VARCHAR(11) NULL");
            TurnoDAO.agregarColumna(stmt, "negocio", "condicion_iva", "VARCHAR(30) NULL");
            TurnoDAO.agregarColumna(stmt, "negocio", "ingresos_brutos", "VARCHAR(30) NULL");
            TurnoDAO.agregarColumna(stmt, "negocio", "inicio_actividades", "DATE NULL");
            TurnoDAO.agregarColumna(stmt, "negocio", "punto_venta", "INT NULL");
        }
    }

    public Negocio leer() throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM negocio WHERE id = 1");
                ResultSet rs = stmt.executeQuery()) {
            if (rs.next()) {
                Negocio n = new Negocio(rs.getString("nombre"), rs.getString("direccion"), rs.getString("telefono"));
                n.setFacturacion(rs.getBoolean("facturacion"));
                n.setRazonSocial(rs.getString("razon_social"));
                n.setCuit(rs.getString("cuit"));
                n.setCondicionIva(rs.getString("condicion_iva"));
                n.setIngresosBrutos(rs.getString("ingresos_brutos"));
                n.setInicioActividades(rs.getObject("inicio_actividades", java.time.LocalDate.class));
                int pv = rs.getInt("punto_venta");
                n.setPuntoVenta(rs.wasNull() ? null : pv);
                return n;
            }
            return new Negocio(Negocio.NOMBRE_POR_DEFECTO, null, null);
        }
    }

    public void guardar(Negocio negocio) throws SQLException {
        String sql = "INSERT INTO negocio (id, nombre, direccion, telefono, facturacion, razon_social, cuit, condicion_iva,"
                + " ingresos_brutos, inicio_actividades, punto_venta) VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                + " ON DUPLICATE KEY UPDATE nombre = VALUES(nombre), direccion = VALUES(direccion), telefono = VALUES(telefono),"
                + " facturacion = VALUES(facturacion), razon_social = VALUES(razon_social), cuit = VALUES(cuit),"
                + " condicion_iva = VALUES(condicion_iva), ingresos_brutos = VALUES(ingresos_brutos),"
                + " inicio_actividades = VALUES(inicio_actividades), punto_venta = VALUES(punto_venta)";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, negocio.getNombre());
            stmt.setString(2, negocio.getDireccion());
            stmt.setString(3, negocio.getTelefono());
            stmt.setBoolean(4, Boolean.TRUE.equals(negocio.getFacturacion()));
            stmt.setString(5, negocio.getRazonSocial());
            stmt.setString(6, negocio.getCuit());
            stmt.setString(7, negocio.getCondicionIva());
            stmt.setString(8, negocio.getIngresosBrutos());
            stmt.setObject(9, negocio.getInicioActividades());
            if (negocio.getPuntoVenta() != null) {
                stmt.setInt(10, negocio.getPuntoVenta());
            } else {
                stmt.setNull(10, java.sql.Types.INTEGER);
            }
            stmt.executeUpdate();
        }
    }
}
