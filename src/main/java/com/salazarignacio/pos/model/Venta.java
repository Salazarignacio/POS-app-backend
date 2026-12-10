package com.salazarignacio.pos.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Venta {

    private Long id;
    private LocalDateTime fecha;
    private Double subtotal;
    private Double descuento;
    private Double total;
    private Integer cantidadArticulos;
    // Solo en ventas fiadas: a qué cliente se anotó
    private Long clienteId;
    private String clienteNombre;
    // Usuario que tenía la sesión iniciada al registrar la venta (lo pone el servidor)
    private String usuario;
    // EFECTIVO, DEBITO, CREDITO, TRANSFERENCIA, QR o FIADO (ver MedioPago)
    private String medioPago;
    /** Número de operación o cupón (tarjeta, QR o transferencia), para encontrar la venta en el resumen. */
    private String operacion;
    // Turno de caja en el que se cobró (lo pone el servidor)
    private Long turnoId;
    // Autorización de un administrador para precios rebajados o descuento (la manda la app, no se devuelve)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String autorizacion;
    // Administrador que autorizó (lo pone el servidor)
    private String autorizadoPor;
    // Productos que estuvieron en el carrito y no se cobraron (los manda la app al cobrar)
    private List<Anulacion> anulaciones = new ArrayList<>();
    private List<VentaItem> items = new ArrayList<>();
    // Al cobrar: qué comprobante hacer (lo manda la app, no se devuelve)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private DatosFactura factura;
    // Factura electrónica de la venta (null si se vendió sin factura) y, si se anuló, su nota de crédito
    private Comprobante comprobante;
    private Comprobante notaCredito;
    // Anulación (devolución) de la venta: cuándo, quién y por qué
    private LocalDateTime anuladaEn;
    private String anuladaPor;
    private String motivoAnulacion;
    private String anulacionAutorizadaPor;

    public Venta() {
    }

    public DatosFactura getFactura() {
        return factura;
    }

    public void setFactura(DatosFactura factura) {
        this.factura = factura;
    }

    public Comprobante getComprobante() {
        return comprobante;
    }

    public void setComprobante(Comprobante comprobante) {
        this.comprobante = comprobante;
    }

    public Comprobante getNotaCredito() {
        return notaCredito;
    }

    public void setNotaCredito(Comprobante notaCredito) {
        this.notaCredito = notaCredito;
    }

    public LocalDateTime getAnuladaEn() {
        return anuladaEn;
    }

    public void setAnuladaEn(LocalDateTime anuladaEn) {
        this.anuladaEn = anuladaEn;
    }

    public String getAnuladaPor() {
        return anuladaPor;
    }

    public void setAnuladaPor(String anuladaPor) {
        this.anuladaPor = anuladaPor;
    }

    public String getMotivoAnulacion() {
        return motivoAnulacion;
    }

    public void setMotivoAnulacion(String motivoAnulacion) {
        this.motivoAnulacion = motivoAnulacion;
    }

    public String getAnulacionAutorizadaPor() {
        return anulacionAutorizadaPor;
    }

    public void setAnulacionAutorizadaPor(String anulacionAutorizadaPor) {
        this.anulacionAutorizadaPor = anulacionAutorizadaPor;
    }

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

    public Double getSubtotal() {
        return subtotal;
    }

    public void setSubtotal(Double subtotal) {
        this.subtotal = subtotal;
    }

    public Double getDescuento() {
        return descuento;
    }

    public void setDescuento(Double descuento) {
        this.descuento = descuento;
    }

    public Double getTotal() {
        return total;
    }

    public void setTotal(Double total) {
        this.total = total;
    }

    public Integer getCantidadArticulos() {
        return cantidadArticulos;
    }

    public void setCantidadArticulos(Integer cantidadArticulos) {
        this.cantidadArticulos = cantidadArticulos;
    }

    public Long getClienteId() {
        return clienteId;
    }

    public void setClienteId(Long clienteId) {
        this.clienteId = clienteId;
    }

    public String getClienteNombre() {
        return clienteNombre;
    }

    public void setClienteNombre(String clienteNombre) {
        this.clienteNombre = clienteNombre;
    }

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }

    public String getMedioPago() {
        return medioPago;
    }

    public void setMedioPago(String medioPago) {
        this.medioPago = medioPago;
    }

    public Long getTurnoId() {
        return turnoId;
    }

    public void setTurnoId(Long turnoId) {
        this.turnoId = turnoId;
    }

    public List<VentaItem> getItems() {
        return items;
    }

    public void setItems(List<VentaItem> items) {
        this.items = items;
    }

    public String getAutorizacion() {
        return autorizacion;
    }

    public void setAutorizacion(String autorizacion) {
        this.autorizacion = autorizacion;
    }

    public String getAutorizadoPor() {
        return autorizadoPor;
    }

    public void setAutorizadoPor(String autorizadoPor) {
        this.autorizadoPor = autorizadoPor;
    }

    public List<Anulacion> getAnulaciones() {
        return anulaciones;
    }

    public void setAnulaciones(List<Anulacion> anulaciones) {
        this.anulaciones = anulaciones;
    }

    public String getOperacion() {
        return operacion;
    }

    public void setOperacion(String operacion) {
        this.operacion = operacion;
    }
}
