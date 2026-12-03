package com.salazarignacio.pos.service;

/**
 * Un cajero intenta algo que necesita el visto bueno de un administrador (vender por debajo del precio
 * de lista, aplicar un descuento, retirar efectivo) sin una autorización válida.
 * La API responde 409 con este código y la app le pide a un administrador su usuario y contraseña.
 */
public class AutorizacionRequeridaException extends RuntimeException {

    public static final String CODIGO = "AUTORIZACION_REQUERIDA";

    public AutorizacionRequeridaException(String mensaje) {
        super(mensaje);
    }
}
