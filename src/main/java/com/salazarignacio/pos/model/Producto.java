package com.salazarignacio.pos.model;

public class Producto {

    private Long id;
    private String codigo;
    private String articulo;
    private String categoria;
    private Double precio;
    private Double stock;
    // Se vende por kilo: el precio es por kilo, y la cantidad y el stock van en kilos (con decimales)
    private Boolean porPeso;
    private Double porcentaje;
    private Long proveedorId;
    // Alícuota de IVA en % (21 por defecto; 10.5 para algunos alimentos, etc.). El precio la incluye.
    private Double iva;
    private String proveedorNombre;

    public Producto() {
    }

    public Double getIva() {
        return iva;
    }

    public void setIva(Double iva) {
        this.iva = iva;
    }

    public Producto(String articulo, String categoria, Double precio, Double stock, String codigo) {
        this.codigo = codigo;
        this.articulo = articulo;
        this.categoria = categoria;
        this.precio = precio;
        this.stock = stock;
        this.porcentaje = null;
    }

    public Producto(String articulo, String categoria, double precio, Double stock, String codigo, Double porcentaje) {
        this.codigo = codigo;
        this.articulo = articulo;
        this.categoria = categoria;
        this.precio = precio;
        this.stock = stock;
        this.porcentaje = porcentaje;
    }

    public String getCodigo() {
        return codigo;
    }

    public Double getPorcentaje() {
        return porcentaje;
    }

    public void setPorcentaje(Double porcentaje) {
        this.porcentaje = porcentaje;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public Long getId() {
        return id;
    }

    public String getArticulo() {
        return articulo;
    }

    public String getCategoria() {
        return categoria;
    }

    public Double getPrecio() {
        return precio;
    }

    public Double getStock() {
        return stock;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public void setArticulo(String articulo) {
        this.articulo = articulo;
    }

    public void setCategoria(String categoria) {
        this.categoria = categoria;
    }

    public void setPrecio(Double precio) {
        this.precio = precio;
    }

    public void setStock(Double stock) {
        this.stock = stock;
    }

    public Boolean getPorPeso() {
        return porPeso;
    }

    public void setPorPeso(Boolean porPeso) {
        this.porPeso = porPeso;
    }

    /** True solo si el producto se vende por kilo. */
    public boolean esPorPeso() {
        return Boolean.TRUE.equals(porPeso);
    }

    public Long getProveedorId() {
        return proveedorId;
    }

    public void setProveedorId(Long proveedorId) {
        this.proveedorId = proveedorId;
    }

    public String getProveedorNombre() {
        return proveedorNombre;
    }

    public void setProveedorNombre(String proveedorNombre) {
        this.proveedorNombre = proveedorNombre;
    }

    @Override
    public String toString() {
        return "Producto{" + "id=" + id + ", codigo=" + codigo + ", articulo=" + articulo + ", categoria=" + categoria + ", precio=" + precio + ", stock=" + stock + ", porPeso=" + porPeso + ", proveedorId=" + proveedorId + ", proveedorNombre=" + proveedorNombre + '}';
    }
}
