package com.salazarignacio.pos.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que manda la app para una entrada de mercadería o un conteo:
 * { "nota": "Remito 123 Coca", "items": [ { "productoId": 4, "cantidad": 24 } ] }
 * En una entrada, "cantidad" es lo que llegó; en un conteo, lo que se contó.
 */
public class StockCarga {

    public static class Renglon {
        private Long productoId;
        private Integer cantidad;

        public Long getProductoId() {
            return productoId;
        }

        public void setProductoId(Long productoId) {
            this.productoId = productoId;
        }

        public Integer getCantidad() {
            return cantidad;
        }

        public void setCantidad(Integer cantidad) {
            this.cantidad = cantidad;
        }
    }

    private String nota;
    private List<Renglon> items = new ArrayList<>();

    public String getNota() {
        return nota;
    }

    public void setNota(String nota) {
        this.nota = nota;
    }

    public List<Renglon> getItems() {
        return items;
    }

    public void setItems(List<Renglon> items) {
        this.items = items;
    }
}
