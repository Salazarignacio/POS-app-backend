package com.salazarignacio.pos.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turno de caja de un usuario: se abre con el efectivo inicial y se cierra contando el efectivo.
 * El resumen (ventas por medio de pago, cobros de fiado, retiros, ingresos, efectivo esperado)
 * se calcula siempre desde las ventas y movimientos guardados.
 */
public class Turno {

    private Long id;
    private String usuario;
    private LocalDateTime apertura;
    private LocalDateTime cierre;
    /** Efectivo con el que empieza la caja para el cálculo: el fondo de caja si hay uno, si no lo que declaró el cajero. */
    private Double montoInicial;
    /** Con fondo de caja: lo que el cajero contó al abrir (sin ver el fondo). Null sin fondo de caja. */
    private Double montoDeclarado;
    /** Contado al abrir menos el fondo: negativo si faltaba plata al empezar. Null si no aplica. */
    private Double diferenciaApertura;
    /** Efectivo contado al cerrar (null mientras está abierto). */
    private Double montoContado;
    private String nota;
    private String cerradoPor;

    // ----- Resumen calculado -----
    private Map<String, Double> ventasPorMedio = new LinkedHashMap<>();
    private Map<String, Integer> cantidadPorMedio = new LinkedHashMap<>();
    private Map<String, Double> cobrosFiadoPorMedio = new LinkedHashMap<>();
    private Double totalVentas = 0.0;
    private Integer cantidadVentas = 0;
    private Double ingresos = 0.0;
    private Double retiros = 0.0;
    private Double efectivoEsperado = 0.0;
    /** Contado menos esperado (null mientras está abierto). Negativo = falta plata. */
    private Double diferencia;
    private List<CajaMovimiento> movimientos = new ArrayList<>();
    private List<Anulacion> anulaciones = new ArrayList<>();
    private boolean ciego;
    private Integer cantidadAnulaciones = 0;
    private Double montoAnulado = 0.0;
    // Ventas con precio rebajado o descuento autorizados por un administrador
    private Integer ventasAutorizadas = 0;

    /**
     * Cierre ciego: lo que ve un cajero de su propia caja. Sin el efectivo esperado ni los totales de venta,
     * para que cuente lo que hay en el cajón sin saber cuánto "debería" haber. La diferencia la ve el administrador.
     */
    public Turno ciego() {
        ciego = true;
        // Con fondo de caja, el cajero ve lo que él contó al abrir, no el fondo ni la diferencia
        if (montoDeclarado != null) {
            montoInicial = montoDeclarado;
        }
        diferenciaApertura = null;
        ventasPorMedio = null;
        cantidadPorMedio = null;
        cobrosFiadoPorMedio = null;
        totalVentas = null;
        efectivoEsperado = null;
        diferencia = null;
        anulaciones = null;
        montoAnulado = null;
        return this;
    }

    public boolean isCiego() {
        return ciego;
    }

    public boolean isAbierto() {
        return cierre == null;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }

    public LocalDateTime getApertura() {
        return apertura;
    }

    public void setApertura(LocalDateTime apertura) {
        this.apertura = apertura;
    }

    public LocalDateTime getCierre() {
        return cierre;
    }

    public void setCierre(LocalDateTime cierre) {
        this.cierre = cierre;
    }

    public Double getMontoInicial() {
        return montoInicial;
    }

    public void setMontoInicial(Double montoInicial) {
        this.montoInicial = montoInicial;
    }

    public Double getMontoContado() {
        return montoContado;
    }

    public void setMontoContado(Double montoContado) {
        this.montoContado = montoContado;
    }

    public String getNota() {
        return nota;
    }

    public void setNota(String nota) {
        this.nota = nota;
    }

    public String getCerradoPor() {
        return cerradoPor;
    }

    public void setCerradoPor(String cerradoPor) {
        this.cerradoPor = cerradoPor;
    }

    public Map<String, Double> getVentasPorMedio() {
        return ventasPorMedio;
    }

    public void setVentasPorMedio(Map<String, Double> ventasPorMedio) {
        this.ventasPorMedio = ventasPorMedio;
    }

    public Map<String, Integer> getCantidadPorMedio() {
        return cantidadPorMedio;
    }

    public void setCantidadPorMedio(Map<String, Integer> cantidadPorMedio) {
        this.cantidadPorMedio = cantidadPorMedio;
    }

    public Map<String, Double> getCobrosFiadoPorMedio() {
        return cobrosFiadoPorMedio;
    }

    public void setCobrosFiadoPorMedio(Map<String, Double> cobrosFiadoPorMedio) {
        this.cobrosFiadoPorMedio = cobrosFiadoPorMedio;
    }

    public Double getTotalVentas() {
        return totalVentas;
    }

    public void setTotalVentas(Double totalVentas) {
        this.totalVentas = totalVentas;
    }

    public Integer getCantidadVentas() {
        return cantidadVentas;
    }

    public void setCantidadVentas(Integer cantidadVentas) {
        this.cantidadVentas = cantidadVentas;
    }

    public Double getIngresos() {
        return ingresos;
    }

    public void setIngresos(Double ingresos) {
        this.ingresos = ingresos;
    }

    public Double getRetiros() {
        return retiros;
    }

    public void setRetiros(Double retiros) {
        this.retiros = retiros;
    }

    public Double getEfectivoEsperado() {
        return efectivoEsperado;
    }

    public void setEfectivoEsperado(Double efectivoEsperado) {
        this.efectivoEsperado = efectivoEsperado;
    }

    public Double getDiferencia() {
        return diferencia;
    }

    public void setDiferencia(Double diferencia) {
        this.diferencia = diferencia;
    }

    public List<CajaMovimiento> getMovimientos() {
        return movimientos;
    }

    public void setMovimientos(List<CajaMovimiento> movimientos) {
        this.movimientos = movimientos;
    }

    public List<Anulacion> getAnulaciones() {
        return anulaciones;
    }

    public void setAnulaciones(List<Anulacion> anulaciones) {
        this.anulaciones = anulaciones;
    }

    public Integer getCantidadAnulaciones() {
        return cantidadAnulaciones;
    }

    public void setCantidadAnulaciones(Integer cantidadAnulaciones) {
        this.cantidadAnulaciones = cantidadAnulaciones;
    }

    public Double getMontoAnulado() {
        return montoAnulado;
    }

    public void setMontoAnulado(Double montoAnulado) {
        this.montoAnulado = montoAnulado;
    }

    public Integer getVentasAutorizadas() {
        return ventasAutorizadas;
    }

    public void setVentasAutorizadas(Integer ventasAutorizadas) {
        this.ventasAutorizadas = ventasAutorizadas;
    }

    public Double getMontoDeclarado() {
        return montoDeclarado;
    }

    public void setMontoDeclarado(Double montoDeclarado) {
        this.montoDeclarado = montoDeclarado;
    }

    public Double getDiferenciaApertura() {
        return diferenciaApertura;
    }

    public void setDiferenciaApertura(Double diferenciaApertura) {
        this.diferenciaApertura = diferenciaApertura;
    }
}
