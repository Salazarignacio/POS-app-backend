package com.salazarignacio.pos.model;

/**
 * Un renglón de una venta. Guarda nombre, código y precio tal como estaban
 * al momento de vender, para que el historial no cambie si después se edita el producto.
 */
public class VentaItem {

    private Long id;
    private Long productoId;
    private String codigo;
    private String articulo;
    private Double precioUnitario;
    // Precio de lista del producto al momento de la venta (lo pone el servidor)
    private Double precioLista;
    private Integer cantidad;
    private Double subtotal;

    public VentaItem() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public Double getPrecioUnitario() {
        return precioUnitario;
    }

    public void setPrecioUnitario(Double precioUnitario) {
        this.precioUnitario = precioUnitario;
    }

    public Integer getCantidad() {
        return cantidad;
    }

    public void setCantidad(Integer cantidad) {
        this.cantidad = cantidad;
    }

    public Double getSubtotal() {
        return subtotal;
    }

    public void setSubtotal(Double subtotal) {
        this.subtotal = subtotal;
    }

    public Double getPrecioLista() {
        return precioLista;
    }

    public void setPrecioLista(Double precioLista) {
        this.precioLista = precioLista;
    }
}
