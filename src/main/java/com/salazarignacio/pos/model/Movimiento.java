package com.salazarignacio.pos.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Movimiento de la cuenta de un cliente: una compra fiada o un pago. */
public class Movimiento {

    public static final String COMPRA = "compra";
    public static final String PAGO = "pago";
    /** Una venta fiada que se anuló: baja la deuda, pero no entra plata a la caja. */
    public static final String DEVOLUCION = "devolucion";

    private Long id;
    private Long clienteId;
    private LocalDateTime fecha;
    private String tipo;
    private Double monto;
    private Long ventaId;
    private String nota;
    // Solo en pagos: con qué pagó y en qué turno de caja entró la plata
    private String medioPago;
    private Long turnoId;
    // Quién lo registró: el que vendió fiado o el que cobró el pago
    private String usuario;
    // Detalle de la venta, solo en las compras
    private List<VentaItem> items = new ArrayList<>();

    public Movimiento() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getClienteId() {
        return clienteId;
    }

    public void setClienteId(Long clienteId) {
        this.clienteId = clienteId;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public void setFecha(LocalDateTime fecha) {
        this.fecha = fecha;
    }

    public String getTipo() {
        return tipo;
    }

    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    public Double getMonto() {
        return monto;
    }

    public void setMonto(Double monto) {
        this.monto = monto;
    }

    public Long getVentaId() {
        return ventaId;
    }

    public void setVentaId(Long ventaId) {
        this.ventaId = ventaId;
    }

    public String getNota() {
        return nota;
    }

    public void setNota(String nota) {
        this.nota = nota;
    }

    public List<VentaItem> getItems() {
        return items;
    }

    public void setItems(List<VentaItem> items) {
        this.items = items;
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

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }
}
