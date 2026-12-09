package com.salazarignacio.pos.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

/**
 * Usuario del sistema (cajero, encargado o administrador) guardado en la base.
 * La contraseña solo se recibe (al crear o cambiarla): nunca se devuelve.
 */
public class Usuario {

    public static final String ADMIN = "ADMIN";
    public static final String ENCARGADO = "ENCARGADO";
    public static final String CAJERO = "CAJERO";

    private Long id;
    private String nombre;
    private String rol;
    private Boolean activo;
    private LocalDateTime creado;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String contrasena;

    public Usuario() {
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

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public Boolean getActivo() {
        return activo;
    }

    public void setActivo(Boolean activo) {
        this.activo = activo;
    }

    public LocalDateTime getCreado() {
        return creado;
    }

    public void setCreado(LocalDateTime creado) {
        this.creado = creado;
    }

    public String getContrasena() {
        return contrasena;
    }

    public void setContrasena(String contrasena) {
        this.contrasena = contrasena;
    }
}
