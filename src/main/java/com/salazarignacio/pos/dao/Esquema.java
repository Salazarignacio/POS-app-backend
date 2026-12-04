package com.salazarignacio.pos.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Cambios de esquema que se aplican solos al arrancar, para que una base existente se actualice sin correr SQL a mano.
 */
public final class Esquema {

    /** Cantidades y stock: hasta 3 decimales, para los productos que se venden por kilo (0,350 kg). */
    public static final String CANTIDAD = "DECIMAL(12,3)";

    private Esquema() {
    }

    /** Tipo de la columna en minúsculas (int, decimal, ...), o null si la columna no existe. */
    public static String tipo(Statement stmt, String tabla, String columna) throws SQLException {
        try (ResultSet rs = stmt.executeQuery("SELECT DATA_TYPE FROM information_schema.COLUMNS"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '" + tabla + "' AND COLUMN_NAME = '" + columna + "'")) {
            return rs.next() ? rs.getString(1).toLowerCase() : null;
        }
    }

    /**
     * Pasa una columna de cantidad (antes entera) a {@link #CANTIDAD}. No hace nada si ya es decimal o si no existe.
     * Los valores enteros que había se conservan.
     */
    public static void pasarADecimal(Statement stmt, String tabla, String columna, String resto) throws SQLException {
        String tipo = tipo(stmt, tabla, columna);
        if (tipo == null || tipo.equals("decimal")) {
            return;
        }
        stmt.execute("ALTER TABLE " + tabla + " MODIFY COLUMN " + columna + " " + CANTIDAD + " " + resto);
    }

    /** Redondea una cantidad a 3 decimales (gramos), para que las sumas de kilos no arrastren errores de coma flotante. */
    public static double redondearCantidad(double valor) {
        return Math.round(valor * 1000.0) / 1000.0;
    }
}
