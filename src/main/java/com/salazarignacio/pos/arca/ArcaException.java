package com.salazarignacio.pos.arca;

/**
 * Error al hablar con ARCA. Si es de conexión (sin internet, ARCA caído, sin respuesta), no se sabe si ARCA
 * recibió el pedido: el comprobante queda pendiente y se reintenta. Si no, ARCA contestó que no.
 */
public class ArcaException extends RuntimeException {

    private final boolean conexion;

    public ArcaException(String mensaje, boolean conexion) {
        super(mensaje);
        this.conexion = conexion;
    }

    public ArcaException(String mensaje, boolean conexion, Throwable causa) {
        super(mensaje, causa);
        this.conexion = conexion;
    }

    public boolean esDeConexion() {
        return conexion;
    }
}
