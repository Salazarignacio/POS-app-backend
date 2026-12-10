package com.salazarignacio.pos.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Conciliación de un día: por cada medio que no es efectivo, cuánto dice el sistema y cuánto dice el posnet o la
 * billetera. Si una cajera cobra en efectivo y lo registra como tarjeta para quedarse con los billetes, la caja
 * le cierra justa, pero acá el sistema dice más de lo que entró de verdad.
 */
public record Conciliacion(LocalDate fecha, List<Medio> medios) {

    /**
     * Un medio de pago en el día.
     * real: lo que cargó el administrador (null si todavía no lo cargó); diferencia = real - sistema.
     */
    public record Medio(String medio, double sistema, int cantidad, Double real, Double diferencia,
            String cargadoPor, LocalDateTime cargadoEn, int sinOperacion, List<Operacion> operaciones) {}

    /** Una venta o un pago de fiado. tipo: VENTA o COBRO_FIADO; operacion: el número que cargó el cajero. */
    public record Operacion(String tipo, long id, LocalDateTime fecha, String usuario, double monto, String medio,
            String operacion, String cliente) {}
}
