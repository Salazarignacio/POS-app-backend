package com.salazarignacio.pos.model;

import static com.salazarignacio.pos.model.EstadoPermiso.AUTORIZACION;
import static com.salazarignacio.pos.model.EstadoPermiso.NO;
import static com.salazarignacio.pos.model.EstadoPermiso.PERMITIDO;

/**
 * Acciones que el administrador puede habilitar o no para cajeros y encargados (ver PermisoService).
 * Es la única lista: la pantalla de permisos de la app se arma con lo que devuelve la API a partir de acá.
 *
 * - admiteAutorizacion: operaciones de mostrador que se pueden hacer "con autorización" (un administrador
 *   o encargado escribe su usuario y contraseña en la caja). Las demás (pantallas y tareas de oficina)
 *   solo están permitidas o no.
 * - tope: si la acción tiene un máximo que se puede hacer sin pedir autorización (porcentaje o pesos).
 *
 * Lo que no está acá no se configura: usuarios, permisos, datos del negocio y facturación son siempre
 * del administrador; vender a precio de lista, manejar la propia caja y cobrar fiado, de todos.
 */
public enum Accion {

    VENTA_DESCUENTO("Ventas", "Hacer descuentos o vender por debajo del precio de lista", true, Tope.PORCENTAJE,
            AUTORIZACION, PERMITIDO),
    VENTA_FUERA_CATALOGO("Ventas", "Vender un artículo que no está en el catálogo", true, null, AUTORIZACION, PERMITIDO),
    VENTA_ANULAR("Ventas", "Anular o devolver una venta", true, null, AUTORIZACION, PERMITIDO),
    VENTAS_VER("Ventas", "Ver el historial de ventas", false, null, NO, PERMITIDO),

    CAJA_RETIRO("Caja", "Retirar efectivo de la caja", true, Tope.PESOS, AUTORIZACION, PERMITIDO),
    CAJA_VER_ESPERADO("Caja", "Ver en su caja cuánto efectivo debería haber (sin cierre ciego)", false, null, NO, NO),
    CAJAS_VER("Caja", "Ver las cajas de todos los usuarios", false, null, NO, PERMITIDO),
    CAJA_CERRAR_OTRA("Caja", "Cerrar la caja de otro usuario", false, null, NO, PERMITIDO),

    CLIENTE_CREAR("Fiado", "Crear un cliente de fiado", true, null, AUTORIZACION, PERMITIDO),
    FIADO_SOBRE_LIMITE("Fiado", "Fiar por encima del límite del cliente", true, null, AUTORIZACION, AUTORIZACION),
    CLIENTE_EDITAR("Fiado", "Editar o borrar clientes y fijarles el límite de crédito", false, null, NO, NO),

    PRODUCTO_EDITAR("Productos", "Crear y editar productos (incluye precios)", false, null, NO, PERMITIDO),
    PRODUCTO_BORRAR("Productos", "Borrar productos", false, null, NO, NO),

    STOCK_ENTRADA("Stock", "Cargar mercadería que llegó", false, null, NO, PERMITIDO),
    STOCK_CONTEO("Stock", "Hacer conteos de stock", false, null, NO, PERMITIDO),
    STOCK_VER("Stock", "Ver movimientos y conteos de stock", false, null, NO, PERMITIDO),

    PROVEEDOR_CREAR("Proveedores", "Dar de alta proveedores", false, null, PERMITIDO, PERMITIDO),
    PROVEEDOR_EDITAR("Proveedores", "Editar o borrar proveedores", false, null, NO, PERMITIDO);

    /** Unidad del tope: hasta cuánto se puede sin autorización. */
    public enum Tope { PORCENTAJE, PESOS }

    private final String grupo;
    private final String descripcion;
    private final boolean admiteAutorizacion;
    private final Tope tope;
    private final EstadoPermiso cajero;
    private final EstadoPermiso encargado;

    Accion(String grupo, String descripcion, boolean admiteAutorizacion, Tope tope,
            EstadoPermiso cajero, EstadoPermiso encargado) {
        this.grupo = grupo;
        this.descripcion = descripcion;
        this.admiteAutorizacion = admiteAutorizacion;
        this.tope = tope;
        this.cajero = cajero;
        this.encargado = encargado;
    }

    public String getGrupo() {
        return grupo;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public boolean isAdmiteAutorizacion() {
        return admiteAutorizacion;
    }

    public Tope getTope() {
        return tope;
    }

    /** Estado con el que arranca cada rol configurable mientras el administrador no lo cambie. */
    public EstadoPermiso porDefecto(String rol) {
        return Usuario.ENCARGADO.equals(rol) ? encargado : cajero;
    }

    /** null si el nombre no es una acción. */
    public static Accion de(String nombre) {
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
