package com.salazarignacio.pos.service;

/**
 * Un cajero intenta algo que necesita el visto bueno de un administrador (vender por debajo del precio
 * de lista, aplicar un descuento, retirar efectivo) sin una autorización válida.
 * La API responde 409 con este código y la app le pide a un administrador su usuario y contraseña.
 */
public class AutorizacionRequeridaException extends RuntimeException {

    public static final String CODIGO = "AUTORIZACION_REQUERIDA";

    /** La operación a autorizar, tal cual: la app la manda al pedir la autorización, que queda atada a ella. */
    private final String motivo;

    public AutorizacionRequeridaException(String mensaje) {
        this(mensaje, mensaje);
    }

    public AutorizacionRequeridaException(String mensaje, String motivo) {
        super(mensaje);
        this.motivo = motivo;
    }

    public String getMotivo() {
        return motivo;
    }

    /** Cuerpo de la respuesta 409: { codigo, error, motivo }. */
    public java.util.Map<String, String> cuerpo() {
        return java.util.Map.of("codigo", CODIGO, "error", getMessage(), "motivo", motivo == null ? "" : motivo);
    }
}
