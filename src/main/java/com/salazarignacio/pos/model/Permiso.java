package com.salazarignacio.pos.model;

import java.time.LocalDateTime;

/**
 * Permiso de un rol (CAJERO o ENCARGADO) para una acción.
 * tope: solo para acciones con tope y estado PERMITIDO; null = sin límite. Por encima del tope hace falta autorización.
 */
public class Permiso {

    private String rol;
    private String accion;
    private String estado;
    private Double tope;
    private String modificadoPor;
    private LocalDateTime modificadoEn;

    public Permiso() {
    }

    public Permiso(String rol, String accion, String estado, Double tope) {
        this.rol = rol;
        this.accion = accion;
        this.estado = estado;
        this.tope = tope;
    }

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public String getAccion() {
        return accion;
    }

    public void setAccion(String accion) {
        this.accion = accion;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public Double getTope() {
        return tope;
    }

    public void setTope(Double tope) {
        this.tope = tope;
    }

    public String getModificadoPor() {
        return modificadoPor;
    }

    public void setModificadoPor(String modificadoPor) {
        this.modificadoPor = modificadoPor;
    }

    public LocalDateTime getModificadoEn() {
        return modificadoEn;
    }

    public void setModificadoEn(LocalDateTime modificadoEn) {
        this.modificadoEn = modificadoEn;
    }
}
