package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.arca.Fiscal;
import com.salazarignacio.pos.arca.TicketAcceso;
import com.salazarignacio.pos.model.Comprobante;
import jakarta.annotation.PostConstruct;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Repository;

/** Facturas y notas de crédito electrónicas, clientes con CUIT y el acceso vigente a ARCA. */
@Repository
@DependsOn("ventaDAO") // los comprobantes referencian a venta
public class ComprobanteDAO {

    @Autowired
    private DataSource dataSource;

    @PostConstruct
    public void crearTablas() throws SQLException {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS comprobante ("
                    + " id BIGINT PRIMARY KEY AUTO_INCREMENT,"
                    + " venta_id BIGINT NOT NULL,"
                    + " tipo INT NOT NULL,"
                    + " punto_venta INT NOT NULL,"
                    + " numero BIGINT NULL,"
                    + " fecha DATE NULL,"
                    + " cae VARCHAR(20) NULL,"
                    + " cae_vencimiento DATE NULL,"
                    + " estado VARCHAR(12) NOT NULL,"
                    + " emisor_cuit BIGINT NOT NULL,"
                    + " doc_tipo INT NOT NULL,"
                    + " doc_nro BIGINT NOT NULL,"
                    + " receptor_nombre VARCHAR(120) NULL,"
                    + " receptor_condicion INT NOT NULL,"
                    + " receptor_domicilio VARCHAR(150) NULL,"
                    + " total DECIMAL(14,2) NOT NULL,"
                    + " neto DECIMAL(14,2) NOT NULL,"
                    + " iva DECIMAL(14,2) NOT NULL,"
                    + " alicuotas VARCHAR(400) NULL,"
                    + " asociado_id BIGINT NULL,"
                    + " numero_intentado BIGINT NULL,"
                    + " error VARCHAR(1000) NULL,"
                    + " intentos INT NOT NULL DEFAULT 0,"
                    + " creado DATETIME NOT NULL,"
                    + " INDEX idx_comprobante_venta (venta_id),"
                    + " INDEX idx_comprobante_estado (estado),"
                    + " UNIQUE KEY uq_comprobante_numero (punto_venta, tipo, numero),"
                    + " FOREIGN KEY (venta_id) REFERENCES venta(id)"
                    + ")");
            // Clientes identificados (CUIT o DNI), para no volver a escribir sus datos en cada factura
            stmt.execute("CREATE TABLE IF NOT EXISTS cliente_fiscal ("
                    + " doc_tipo INT NOT NULL,"
                    + " doc_nro BIGINT NOT NULL,"
                    + " nombre VARCHAR(120) NULL,"
                    + " condicion_iva INT NOT NULL,"
                    + " domicilio VARCHAR(150) NULL,"
                    + " actualizado DATETIME NOT NULL,"
                    + " PRIMARY KEY (doc_tipo, doc_nro)"
                    + ")");
            stmt.execute("CREATE TABLE IF NOT EXISTS arca_ticket ("
                    + " ambiente VARCHAR(40) PRIMARY KEY,"
                    + " token TEXT NOT NULL,"
                    + " sign TEXT NOT NULL,"
                    + " expiracion VARCHAR(40) NOT NULL"
                    + ")");
        }
    }

    public void crear(Comprobante c) throws SQLException {
        String sql = "INSERT INTO comprobante (venta_id, tipo, punto_venta, numero, fecha, cae, cae_vencimiento, estado,"
                + " emisor_cuit, doc_tipo, doc_nro, receptor_nombre, receptor_condicion, receptor_domicilio, total, neto, iva,"
                + " alicuotas, asociado_id, numero_intentado, error, intentos, creado)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setLong(1, c.getVentaId());
            stmt.setInt(2, c.getTipo());
            stmt.setInt(3, c.getPuntoVenta());
            setLong(stmt, 4, c.getNumero());
            stmt.setObject(5, c.getFecha());
            stmt.setString(6, c.getCae());
            stmt.setObject(7, c.getCaeVencimiento());
            stmt.setString(8, c.getEstado());
            stmt.setLong(9, c.getEmisorCuit());
            stmt.setInt(10, c.getDocTipo());
            stmt.setLong(11, c.getDocNro());
            stmt.setString(12, c.getReceptorNombre());
            stmt.setInt(13, c.getReceptorCondicion());
            stmt.setString(14, c.getReceptorDomicilio());
            stmt.setDouble(15, c.getTotal());
            stmt.setDouble(16, c.getNeto());
            stmt.setDouble(17, c.getIva());
            stmt.setString(18, alicuotasATexto(c.getAlicuotas()));
            setLong(stmt, 19, c.getAsociadoId());
            setLong(stmt, 20, c.getNumeroIntentado());
            stmt.setString(21, recortar(c.getError()));
            stmt.setInt(22, c.getIntentos());
            stmt.setObject(23, c.getCreado());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (!rs.next()) {
                    throw new SQLException("No se pudo obtener el ID del comprobante");
                }
                c.setId(rs.getLong(1));
            }
        }
    }

    /** Guarda lo que cambia al hablar con ARCA: número, CAE, estado, error e intentos. */
    public void actualizar(Comprobante c) throws SQLException {
        String sql = "UPDATE comprobante SET numero = ?, fecha = ?, cae = ?, cae_vencimiento = ?, estado = ?,"
                + " numero_intentado = ?, error = ?, intentos = ? WHERE id = ?";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            setLong(stmt, 1, c.getNumero());
            stmt.setObject(2, c.getFecha());
            stmt.setString(3, c.getCae());
            stmt.setObject(4, c.getCaeVencimiento());
            stmt.setString(5, c.getEstado());
            setLong(stmt, 6, c.getNumeroIntentado());
            stmt.setString(7, recortar(c.getError()));
            stmt.setInt(8, c.getIntentos());
            stmt.setLong(9, c.getId());
            stmt.executeUpdate();
        }
    }

    public Comprobante leer(long id) throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM comprobante WHERE id = ?")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        }
    }

    /** Comprobantes de cada venta, del más viejo al más nuevo (la factura antes que su nota de crédito). */
    public Map<Long, List<Comprobante>> deVentas(Collection<Long> ventaIds) throws SQLException {
        Map<Long, List<Comprobante>> r = new HashMap<>();
        if (ventaIds.isEmpty()) {
            return r;
        }
        String marcas = String.join(",", Collections.nCopies(ventaIds.size(), "?"));
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT * FROM comprobante WHERE venta_id IN (" + marcas + ") ORDER BY id")) {
            int i = 1;
            for (Long id : ventaIds) {
                stmt.setLong(i++, id);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Comprobante c = mapear(rs);
                    r.computeIfAbsent(c.getVentaId(), k -> new ArrayList<>()).add(c);
                }
            }
        }
        return r;
    }

    /** Comprobantes que todavía esperan el CAE, del más viejo al más nuevo. */
    public List<Comprobante> pendientes(int limite) throws SQLException {
        List<Comprobante> r = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT * FROM comprobante WHERE estado = ? ORDER BY id LIMIT ?")) {
            stmt.setString(1, Comprobante.PENDIENTE);
            stmt.setInt(2, limite);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    r.add(mapear(rs));
                }
            }
        }
        return r;
    }

    /** Cuántos hay pendientes y rechazados (para avisar en pantalla). */
    public Map<String, Integer> contarProblemas() throws SQLException {
        Map<String, Integer> r = new HashMap<>();
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "SELECT estado, COUNT(*) FROM comprobante WHERE estado IN (?, ?) GROUP BY estado")) {
            stmt.setString(1, Comprobante.PENDIENTE);
            stmt.setString(2, Comprobante.RECHAZADO);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    r.put(rs.getString(1), rs.getInt(2));
                }
            }
        }
        return r;
    }

    private static Comprobante mapear(ResultSet rs) throws SQLException {
        Comprobante c = new Comprobante();
        c.setId(rs.getLong("id"));
        c.setVentaId(rs.getLong("venta_id"));
        c.setTipo(rs.getInt("tipo"));
        c.setPuntoVenta(rs.getInt("punto_venta"));
        c.setNumero(getLong(rs, "numero"));
        c.setFecha(rs.getObject("fecha", LocalDate.class));
        c.setCae(rs.getString("cae"));
        c.setCaeVencimiento(rs.getObject("cae_vencimiento", LocalDate.class));
        c.setEstado(rs.getString("estado"));
        c.setEmisorCuit(rs.getLong("emisor_cuit"));
        c.setDocTipo(rs.getInt("doc_tipo"));
        c.setDocNro(rs.getLong("doc_nro"));
        c.setReceptorNombre(rs.getString("receptor_nombre"));
        c.setReceptorCondicion(rs.getInt("receptor_condicion"));
        c.setReceptorDomicilio(rs.getString("receptor_domicilio"));
        c.setTotal(rs.getDouble("total"));
        c.setNeto(rs.getDouble("neto"));
        c.setIva(rs.getDouble("iva"));
        c.setAlicuotas(textoAAlicuotas(rs.getString("alicuotas")));
        c.setAsociadoId(getLong(rs, "asociado_id"));
        c.setNumeroIntentado(getLong(rs, "numero_intentado"));
        c.setError(rs.getString("error"));
        c.setIntentos(rs.getInt("intentos"));
        c.setCreado(rs.getObject("creado", LocalDateTime.class));
        return c;
    }

    /** "5|21|100.00|21.00;4|10.5|50.00|5.25" */
    static String alicuotasATexto(List<Fiscal.AlicuotaIva> alicuotas) {
        if (alicuotas == null || alicuotas.isEmpty()) {
            return null;
        }
        List<String> partes = new ArrayList<>();
        for (Fiscal.AlicuotaIva a : alicuotas) {
            partes.add(String.format(Locale.ROOT, "%d|%s|%.2f|%.2f", a.codigo(),
                    java.math.BigDecimal.valueOf(a.porcentaje()).stripTrailingZeros().toPlainString(), a.base(), a.importe()));
        }
        return String.join(";", partes);
    }

    static List<Fiscal.AlicuotaIva> textoAAlicuotas(String texto) {
        List<Fiscal.AlicuotaIva> r = new ArrayList<>();
        if (texto == null || texto.isBlank()) {
            return r;
        }
        for (String parte : texto.split(";")) {
            String[] c = parte.split("\\|");
            r.add(new Fiscal.AlicuotaIva(Integer.parseInt(c[0]), Double.parseDouble(c[1]),
                    Double.parseDouble(c[2]), Double.parseDouble(c[3])));
        }
        return r;
    }

    // ---------- Clientes identificados ----------

    public record ClienteFiscal(int docTipo, long docNro, String nombre, int condicionIva, String domicilio) {
    }

    public void guardarCliente(ClienteFiscal c, LocalDateTime ahora) throws SQLException {
        String sql = "INSERT INTO cliente_fiscal (doc_tipo, doc_nro, nombre, condicion_iva, domicilio, actualizado)"
                + " VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE nombre = VALUES(nombre),"
                + " condicion_iva = VALUES(condicion_iva), domicilio = VALUES(domicilio), actualizado = VALUES(actualizado)";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, c.docTipo());
            stmt.setLong(2, c.docNro());
            stmt.setString(3, c.nombre());
            stmt.setInt(4, c.condicionIva());
            stmt.setString(5, c.domicilio());
            stmt.setObject(6, ahora);
            stmt.executeUpdate();
        }
    }

    /** Clientes cuyo documento empieza con lo escrito, o cuyo nombre lo contiene. Hasta 10. */
    public List<ClienteFiscal> buscarClientes(String texto) throws SQLException {
        String digitos = Fiscal.soloDigitos(texto);
        String sql = "SELECT * FROM cliente_fiscal WHERE " + (digitos.isEmpty() ? "" : "CAST(doc_nro AS CHAR) LIKE ? OR ")
                + "nombre LIKE ? ORDER BY actualizado DESC LIMIT 10";
        List<ClienteFiscal> r = new ArrayList<>();
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            int i = 1;
            if (!digitos.isEmpty()) {
                stmt.setString(i++, digitos + "%");
            }
            stmt.setString(i, "%" + texto.trim().replace("%", "").replace("_", "") + "%");
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    r.add(new ClienteFiscal(rs.getInt("doc_tipo"), rs.getLong("doc_nro"), rs.getString("nombre"),
                            rs.getInt("condicion_iva"), rs.getString("domicilio")));
                }
            }
        }
        return r;
    }

    // ---------- Acceso a ARCA ----------

    public TicketAcceso leerTicket(String ambiente) throws SQLException {
        try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT * FROM arca_ticket WHERE ambiente = ?")) {
            stmt.setString(1, ambiente);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? new TicketAcceso(rs.getString("token"), rs.getString("sign"),
                        OffsetDateTime.parse(rs.getString("expiracion"))) : null;
            }
        }
    }

    public void guardarTicket(String ambiente, TicketAcceso t) throws SQLException {
        String sql = "INSERT INTO arca_ticket (ambiente, token, sign, expiracion) VALUES (?, ?, ?, ?)"
                + " ON DUPLICATE KEY UPDATE token = VALUES(token), sign = VALUES(sign), expiracion = VALUES(expiracion)";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, ambiente);
            stmt.setString(2, t.token());
            stmt.setString(3, t.sign());
            stmt.setString(4, t.expiracion().toString());
            stmt.executeUpdate();
        }
    }

    private static void setLong(PreparedStatement stmt, int i, Long valor) throws SQLException {
        if (valor == null) {
            stmt.setNull(i, Types.BIGINT);
        } else {
            stmt.setLong(i, valor);
        }
    }

    private static Long getLong(ResultSet rs, String columna) throws SQLException {
        long v = rs.getLong(columna);
        return rs.wasNull() ? null : v;
    }

    private static String recortar(String texto) {
        return texto == null || texto.length() <= 1000 ? texto : texto.substring(0, 1000);
    }
}
