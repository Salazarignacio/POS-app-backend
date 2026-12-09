package com.salazarignacio.pos.service;

/**
 * El usuario intenta algo que su rol no puede hacer, ni siquiera con autorización.
 * La API responde 403 con este código.
 */
public class SinPermisoException extends RuntimeException {

    public static final String CODIGO = "SIN_PERMISO";

    public SinPermisoException(String mensaje) {
        super(mensaje);
    }
}
