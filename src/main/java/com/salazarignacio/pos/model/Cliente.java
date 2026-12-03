package com.salazarignacio.pos.model;

import java.time.LocalDateTime;

/** Cliente con cuenta corriente (fiado). El saldo es lo que debe: compras menos pagos. */
public class Cliente {

    private Long id;
    private String nombre;
    private String telefono;
    private Double saldo;
    private LocalDateTime ultimoMovimiento;
    // Límite de crédito: hasta cuánto puede deber. Null = sin límite. Lo fija un administrador.
    private Double limite;
    // Quién lo dio de alta y, si fue un cajero, qué administrador lo autorizó
    private String creadoPor;
    private String autorizadoPor;
    // Autorización de un administrador para que un cajero cree el cliente (la manda la app, no se devuelve)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String autorizacion;

    public Cliente() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public Double getSaldo() {
        return saldo;
    }

    public void setSaldo(Double saldo) {
        this.saldo = saldo;
    }

    public LocalDateTime getUltimoMovimiento() {
        return ultimoMovimiento;
    }

    public void setUltimoMovimiento(LocalDateTime ultimoMovimiento) {
        this.ultimoMovimiento = ultimoMovimiento;
    }

    public Double getLimite() {
        return limite;
    }

    public void setLimite(Double limite) {
        this.limite = limite;
    }

    public String getCreadoPor() {
        return creadoPor;
    }

    public void setCreadoPor(String creadoPor) {
        this.creadoPor = creadoPor;
    }

    public String getAutorizadoPor() {
        return autorizadoPor;
    }

    public void setAutorizadoPor(String autorizadoPor) {
        this.autorizadoPor = autorizadoPor;
    }

    public String getAutorizacion() {
        return autorizacion;
    }

    public void setAutorizacion(String autorizacion) {
        this.autorizacion = autorizacion;
    }
}
