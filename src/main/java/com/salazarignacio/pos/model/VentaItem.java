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
    // Cantidad: unidades, o kilos si el producto se vende por peso
    private Double cantidad;
    // Se vendió por kilo (lo pone el servidor según el producto): precioUnitario es el precio por kilo
    private Boolean porPeso;
    private Double subtotal;
    // Alícuota de IVA en % (21, 10.5...) según el producto al momento de la venta (la pone el servidor)
    private Double iva;

    public VentaItem() {
    }

    public Double getIva() {
        return iva;
    }

    public void setIva(Double iva) {
        this.iva = iva;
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

    public Double getCantidad() {
        return cantidad;
    }

    public void setCantidad(Double cantidad) {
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

    public Boolean getPorPeso() {
        return porPeso;
    }

    public void setPorPeso(Boolean porPeso) {
        this.porPeso = porPeso;
    }
}
