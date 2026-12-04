package com.salazarignacio.pos.model;

/**
 * Datos del comercio que se imprimen en el ticket y en las etiquetas de precio,
 * y los fiscales para la factura electrónica (si está activa).
 */
public class Negocio {

    public static final String NOMBRE_POR_DEFECTO = "Mi negocio";

    private String nombre;
    private String direccion;
    private String telefono;
    // ---------- Factura electrónica ----------
    private Boolean facturacion;
    private String razonSocial;
    /** 11 dígitos, sin guiones. */
    private String cuit;
    /** RESPONSABLE_INSCRIPTO o MONOTRIBUTO (ver Fiscal). */
    private String condicionIva;
    private String ingresosBrutos;
    private java.time.LocalDate inicioActividades;
    private Integer puntoVenta;

    public Negocio() {
    }

    public Negocio(String nombre, String direccion, String telefono) {
        this.nombre = nombre;
        this.direccion = direccion;
        this.telefono = telefono;
    }

    public Boolean getFacturacion() {
        return facturacion;
    }

    public void setFacturacion(Boolean facturacion) {
        this.facturacion = facturacion;
    }

    public String getRazonSocial() {
        return razonSocial;
    }

    public void setRazonSocial(String razonSocial) {
        this.razonSocial = razonSocial;
    }

    public String getCuit() {
        return cuit;
    }

    public void setCuit(String cuit) {
        this.cuit = cuit;
    }

    public String getCondicionIva() {
        return condicionIva;
    }

    public void setCondicionIva(String condicionIva) {
        this.condicionIva = condicionIva;
    }

    public String getIngresosBrutos() {
        return ingresosBrutos;
    }

    public void setIngresosBrutos(String ingresosBrutos) {
        this.ingresosBrutos = ingresosBrutos;
    }

    public java.time.LocalDate getInicioActividades() {
        return inicioActividades;
    }

    public void setInicioActividades(java.time.LocalDate inicioActividades) {
        this.inicioActividades = inicioActividades;
    }

    public Integer getPuntoVenta() {
        return puntoVenta;
    }

    public void setPuntoVenta(Integer puntoVenta) {
        this.puntoVenta = puntoVenta;
    }

    /** ¿Está todo lo necesario para facturar? */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean facturaActiva() {
        return Boolean.TRUE.equals(facturacion) && cuit != null && condicionIva != null && puntoVenta != null;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getDireccion() {
        return direccion;
    }

    public void setDireccion(String direccion) {
        this.direccion = direccion;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }
}
