package com.salazarignacio.pos.service;

/** El usuario intenta vender sin tener la caja abierta. La API responde 409 y la app ofrece abrirla. */
public class CajaCerradaException extends RuntimeException {

    public static final String CODIGO = "CAJA_CERRADA";

    public CajaCerradaException() {
        super("Abrí la caja antes de vender.");
    }

    public CajaCerradaException(String mensaje) {
        super(mensaje);
    }
}
