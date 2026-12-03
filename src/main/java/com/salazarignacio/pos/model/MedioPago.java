package com.salazarignacio.pos.model;

import java.util.List;

/** Medios de pago de una venta o de un cobro de fiado. */
public final class MedioPago {

    public static final String EFECTIVO = "EFECTIVO";
    public static final String DEBITO = "DEBITO";
    public static final String CREDITO = "CREDITO";
    public static final String TRANSFERENCIA = "TRANSFERENCIA";
    public static final String QR = "QR";
    /** Venta anotada en la cuenta de un cliente: no entra plata en el momento. */
    public static final String FIADO = "FIADO";

    /** Los que se pueden elegir al cobrar (FIADO se asigna solo a las ventas fiadas). */
    public static final List<String> AL_COBRAR = List.of(EFECTIVO, DEBITO, CREDITO, TRANSFERENCIA, QR);

    private MedioPago() {
    }

    /** Normaliza el medio elegido; sin medio se toma efectivo. */
    public static String validarAlCobrar(String medio) {
        if (medio == null || medio.isBlank()) {
            return EFECTIVO;
        }
        String m = medio.trim().toUpperCase();
        if (!AL_COBRAR.contains(m)) {
            throw new IllegalArgumentException("Medio de pago inválido: " + medio);
        }
        return m;
    }
}
