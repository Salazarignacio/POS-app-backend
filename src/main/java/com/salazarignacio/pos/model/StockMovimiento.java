package com.salazarignacio.pos.model;

import java.time.LocalDateTime;

/**
 * Cambio en el stock o el precio de un producto: quién, cuándo, de cuánto a cuánto y por qué.
 * Es el registro que permite ver por dónde se fue la mercadería.
 */
public class StockMovimiento {

    /** Se vendió (resta). */
    public static final String VENTA = "VENTA";
    /** Entró mercadería de un proveedor (suma). */
    public static final String ENTRADA = "ENTRADA";
    /** Ajuste por conteo de inventario: la diferencia entre lo contado y lo que decía el sistema. */
    public static final String CONTEO = "CONTEO";
    /** Un administrador editó el producto (stock y/o precio). */
    public static final String EDICION = "EDICION";
    /** Se dio de alta el producto. */
    public static final String ALTA = "ALTA";
    /** Se borró el producto. */
    public static final String BAJA = "BAJA";

    private Long id;
    private LocalDateTime fecha;
    private Long productoId;
    private String codigo;
    private String articulo;
    private String tipo;
    private Integer cantidad;
    private Integer stockAntes;
    private Integer stockDespues;
    private Double precioAntes;
    private Double precioDespues;
    private String usuario;
    private Long ventaId;
    private Long conteoId;
    private String nota;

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

    public String getTipo() {
        return tipo;
    }

    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    public Integer getCantidad() {
        return cantidad;
    }

    public void setCantidad(Integer cantidad) {
        this.cantidad = cantidad;
    }

    public Integer getStockAntes() {
        return stockAntes;
    }

    public void setStockAntes(Integer stockAntes) {
        this.stockAntes = stockAntes;
    }

    public Integer getStockDespues() {
        return stockDespues;
    }

    public void setStockDespues(Integer stockDespues) {
        this.stockDespues = stockDespues;
    }

    public Double getPrecioAntes() {
        return precioAntes;
    }

    public void setPrecioAntes(Double precioAntes) {
        this.precioAntes = precioAntes;
    }

    public Double getPrecioDespues() {
        return precioDespues;
    }

    public void setPrecioDespues(Double precioDespues) {
        this.precioDespues = precioDespues;
    }

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }

    public Long getVentaId() {
        return ventaId;
    }

    public void setVentaId(Long ventaId) {
        this.ventaId = ventaId;
    }

    public Long getConteoId() {
        return conteoId;
    }

    public void setConteoId(Long conteoId) {
        this.conteoId = conteoId;
    }

    public String getNota() {
        return nota;
    }

    public void setNota(String nota) {
        this.nota = nota;
    }
}
