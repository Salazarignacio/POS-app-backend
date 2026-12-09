package com.salazarignacio.pos.model;

/** Qué puede hacer un rol con una acción. */
public enum EstadoPermiso {
    /** Lo hace sin pedir nada (salvo que pase el tope, si la acción tiene uno). */
    PERMITIDO,
    /** Lo hace si un administrador o encargado lo autoriza en la caja. */
    AUTORIZACION,
    /** No lo puede hacer. */
    NO;

    public static EstadoPermiso de(String nombre) {
        if (nombre == null) {
            return null;
        }
        try {
            return valueOf(nombre.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
