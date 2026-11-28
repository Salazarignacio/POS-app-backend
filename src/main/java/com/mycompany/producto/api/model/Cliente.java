package com.mycompany.producto.api.model;

import java.time.LocalDateTime;

/** Cliente con cuenta corriente (fiado). El saldo es lo que debe: compras menos pagos. */
public class Cliente {

    private Long id;
    private String nombre;
    private String telefono;
    private Double saldo;
    private LocalDateTime ultimoMovimiento;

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
}
