package com.salazarignacio.pos.model;

/**
 * Lo que elige la caja al cobrar: factura a consumidor final, factura a un cliente identificado o sin factura.
 * Sin estos datos, si la facturación está activa, se factura a consumidor final.
 */
public class DatosFactura {

    public static final String CONSUMIDOR_FINAL = "CONSUMIDOR_FINAL";
    public static final String CLIENTE = "CLIENTE";
    public static final String NINGUNA = "NINGUNA";

    private String modo;
    /** CUIT (o DNI, para un consumidor final que se identifica), con o sin guiones. */
    private String documento;
    private String nombre;
    private Integer condicionIva;
    private String domicilio;

    public String getModo() {
        return modo;
    }

    public void setModo(String modo) {
        this.modo = modo;
    }

    public String getDocumento() {
        return documento;
    }

    public void setDocumento(String documento) {
        this.documento = documento;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public Integer getCondicionIva() {
        return condicionIva;
    }

    public void setCondicionIva(Integer condicionIva) {
        this.condicionIva = condicionIva;
    }

    public String getDomicilio() {
        return domicilio;
    }

    public void setDomicilio(String domicilio) {
        this.domicilio = domicilio;
    }
}
