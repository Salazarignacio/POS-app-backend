package com.salazarignacio.pos.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Productos leídos de la lista (Excel) de un proveedor, para cargarlos de una vez.
 * Los que no existen (por código) se crean con este proveedor; de los que ya existen solo se actualiza el precio.
 */
public class ImportacionProductos {

    public static class Renglon {
        /** Fila del archivo, para los mensajes de error (opcional). */
        private Integer fila;
        private String codigo;
        private String articulo;
        private String categoria;
        private Double precio;

        public Renglon() {
        }

        public Renglon(String codigo, String articulo, String categoria, Double precio) {
            this.codigo = codigo;
            this.articulo = articulo;
            this.categoria = categoria;
            this.precio = precio;
        }

        public Integer getFila() {
            return fila;
        }

        public void setFila(Integer fila) {
            this.fila = fila;
        }

        public String getCodigo() {
            return codigo;
        }

        public void setCodigo(String codigo) {
            this.codigo = codigo;
        }

        public String getArticulo() {
            return articulo;
        }

        public void setArticulo(String articulo) {
            this.articulo = articulo;
        }

        public String getCategoria() {
            return categoria;
        }

        public void setCategoria(String categoria) {
            this.categoria = categoria;
        }

        public Double getPrecio() {
            return precio;
        }

        public void setPrecio(Double precio) {
            this.precio = precio;
        }
    }

    /** Cuántos se crearon, a cuántos se les cambió el precio y cuántos ya estaban igual. */
    public record Resultado(int creados, int actualizados, int sinCambios) {
    }

    private Long proveedorId;
    private List<Renglon> productos = new ArrayList<>();

    public Long getProveedorId() {
        return proveedorId;
    }

    public void setProveedorId(Long proveedorId) {
        this.proveedorId = proveedorId;
    }

    public List<Renglon> getProductos() {
        return productos;
    }

    public void setProductos(List<Renglon> productos) {
        this.productos = productos;
    }
}
