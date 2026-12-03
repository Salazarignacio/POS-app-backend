package com.salazarignacio.pos.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Conteo de inventario: se cuenta la mercadería (por ejemplo, una categoría) y el sistema ajusta el stock
 * a lo contado. La diferencia con lo que decía el sistema son los faltantes o sobrantes, en unidades y en pesos
 * (a precio de venta).
 */
public class Conteo {

    private Long id;
    private LocalDateTime fecha;
    private String usuario;
    private String nota;
    private Integer productos;
    private Integer unidadesFaltantes;
    private Double montoFaltante;
    private Integer unidadesSobrantes;
    private Double montoSobrante;
    private List<StockMovimiento> detalle = new ArrayList<>();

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

    public String getNota() {
        return nota;
    }

    public void setNota(String nota) {
        this.nota = nota;
    }

    public Integer getProductos() {
        return productos;
    }

    public void setProductos(Integer productos) {
        this.productos = productos;
    }

    public Integer getUnidadesFaltantes() {
        return unidadesFaltantes;
    }

    public void setUnidadesFaltantes(Integer unidadesFaltantes) {
        this.unidadesFaltantes = unidadesFaltantes;
    }

    public Double getMontoFaltante() {
        return montoFaltante;
    }

    public void setMontoFaltante(Double montoFaltante) {
        this.montoFaltante = montoFaltante;
    }

    public Integer getUnidadesSobrantes() {
        return unidadesSobrantes;
    }

    public void setUnidadesSobrantes(Integer unidadesSobrantes) {
        this.unidadesSobrantes = unidadesSobrantes;
    }

    public Double getMontoSobrante() {
        return montoSobrante;
    }

    public void setMontoSobrante(Double montoSobrante) {
        this.montoSobrante = montoSobrante;
    }

    public List<StockMovimiento> getDetalle() {
        return detalle;
    }

    public void setDetalle(List<StockMovimiento> detalle) {
        this.detalle = detalle;
    }
}
