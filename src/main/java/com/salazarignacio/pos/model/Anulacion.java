package com.salazarignacio.pos.model;

import java.time.LocalDateTime;

/**
 * Producto que estuvo en el carrito y no se cobró: se sacó (o se le bajó la cantidad) antes de cobrar,
 * o se canceló el carrito entero. Sirve para detectar cobros que después se anulan.
 */
public class Anulacion {

    /** Se sacó del carrito (o se bajó la cantidad) y el resto de la venta se cobró. */
    public static final String QUITADO = "QUITADO";
    /** Se canceló el carrito entero sin cobrar. */
    public static final String CANCELADA = "CANCELADA";

    /**
     * Copia validada de una anulación que mandó la app. Devuelve null si los datos no sirven
     * (sin nombre, cantidad o precio inválidos).
     */
    public static Anulacion desdeCarrito(Anulacion datos, String tipo, String usuario, LocalDateTime fecha) {
        if (datos == null || datos.getArticulo() == null || datos.getArticulo().isBlank()
                || datos.getCantidad() == null || datos.getCantidad() <= 0
                || datos.getPrecioUnitario() == null || datos.getPrecioUnitario() < 0) {
            return null;
        }
        Anulacion a = new Anulacion();
        a.setTipo(tipo);
        a.setUsuario(usuario);
        a.setFecha(fecha);
        a.setProductoId(datos.getProductoId());
        a.setCodigo(recortar(datos.getCodigo()));
        a.setArticulo(recortar(datos.getArticulo().trim()));
        // Hasta el gramo, si es un producto por peso
        a.setCantidad(Math.round(datos.getCantidad() * 1000.0) / 1000.0);
        a.setPrecioUnitario(Math.round(datos.getPrecioUnitario() * 100.0) / 100.0);
        a.setMonto(Math.round(datos.getPrecioUnitario() * datos.getCantidad() * 100.0) / 100.0);
        return a;
    }

    private static String recortar(String texto) {
        return texto == null || texto.length() <= 100 ? texto : texto.substring(0, 100);
    }

    private Long id;
    private LocalDateTime fecha;
    private String usuario;
    private Long turnoId;
    private Long ventaId;
    private String tipo;
    private Long productoId;
    private String codigo;
    private String articulo;
    private Double cantidad;
    private Double precioUnitario;
    private Double monto;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public void setFecha(LocalDateTime fecha) {
        this.fecha = fecha;
    }

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }

    public Long getTurnoId() {
        return turnoId;
    }

    public void setTurnoId(Long turnoId) {
        this.turnoId = turnoId;
    }

    public Long getVentaId() {
        return ventaId;
    }

    public void setVentaId(Long ventaId) {
        this.ventaId = ventaId;
    }

    public String getTipo() {
        return tipo;
    }

    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    public Long getProductoId() {
        return productoId;
    }

    public void setProductoId(Long productoId) {
        this.productoId = productoId;
    }

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public String getArticulo() {
        return articulo;
    }

    public void setArticulo(String articulo) {
        this.articulo = articulo;
    }

    public Double getCantidad() {
        return cantidad;
    }

    public void setCantidad(Double cantidad) {
        this.cantidad = cantidad;
    }

    public Double getPrecioUnitario() {
        return precioUnitario;
    }

    public void setPrecioUnitario(Double precioUnitario) {
        this.precioUnitario = precioUnitario;
    }

    public Double getMonto() {
        return monto;
    }

    public void setMonto(Double monto) {
        this.monto = monto;
    }
}
