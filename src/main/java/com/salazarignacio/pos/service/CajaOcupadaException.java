package com.salazarignacio.pos.service;

/**
 * El negocio tiene un solo cajón: no se abre una caja mientras otro usuario tiene la suya abierta. Si no, dos
 * cajas mezclarían la plata del mismo cajón y no se sabría de quién es una diferencia. La API responde 409 con
 * { codigo: "CAJA_OCUPADA", error, usuario } y quien tenga la caja la cierra contando (o un encargado desde Cajas).
 */
public class CajaOcupadaException extends RuntimeException {

    public static final String CODIGO = "CAJA_OCUPADA";

    private final String usuario;

    public CajaOcupadaException(String usuario) {
        super("La caja de " + usuario + " sigue abierta. Tiene que cerrarla contando el efectivo"
                + " (o un encargado desde Historial → Cajas) antes de abrir otra.");
        this.usuario = usuario;
    }

    public String getUsuario() {
        return usuario;
    }
}
