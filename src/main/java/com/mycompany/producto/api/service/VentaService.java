package com.mycompany.producto.api.service;

import com.mycompany.producto.api.dao.ClienteDAO;
import com.mycompany.producto.api.dao.VentaDAO;
import com.mycompany.producto.api.model.Venta;
import com.mycompany.producto.api.model.VentaItem;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class VentaService {

    // La hora de la venta es la de Argentina aunque el servidor esté en otra zona
    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    private final VentaDAO ventaDAO;
    private final ClienteDAO clienteDAO;

    public VentaService(VentaDAO ventaDAO, ClienteDAO clienteDAO) {
        this.ventaDAO = ventaDAO;
        this.clienteDAO = clienteDAO;
    }

    /** Valida la venta, recalcula los importes en el servidor y la registra. */
    public Venta registrar(Venta venta) {
        if (venta == null || venta.getItems() == null || venta.getItems().isEmpty()) {
            throw new IllegalArgumentException("La venta no tiene productos");
        }

        double subtotal = 0;
        int articulos = 0;
        for (VentaItem item : venta.getItems()) {
            if (item.getArticulo() == null || item.getArticulo().isBlank()) {
                throw new IllegalArgumentException("Hay un producto sin nombre en la venta");
            }
            if (item.getCantidad() == null || item.getCantidad() <= 0) {
                throw new IllegalArgumentException("Cantidad inválida para " + item.getArticulo());
            }
            if (item.getPrecioUnitario() == null || item.getPrecioUnitario() < 0) {
                throw new IllegalArgumentException("Precio inválido para " + item.getArticulo());
            }
            double sub = redondear(item.getPrecioUnitario() * item.getCantidad());
            item.setSubtotal(sub);
            subtotal += sub;
            articulos += item.getCantidad();
        }

        double descuento = venta.getDescuento() == null ? 0 : Math.max(0, venta.getDescuento());
        descuento = Math.min(descuento, subtotal);

        venta.setFecha(LocalDateTime.now(ZONA).withNano(0));
        venta.setSubtotal(redondear(subtotal));
        venta.setDescuento(redondear(descuento));
        venta.setTotal(redondear(subtotal - descuento));
        venta.setCantidadArticulos(articulos);

        try {
            if (venta.getClienteId() != null && clienteDAO.leer(venta.getClienteId()) == null) {
                throw new IllegalArgumentException("El cliente de la venta fiada no existe");
            }
            ventaDAO.crear(venta);
            return venta;
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar la venta: " + e.getMessage(), e);
        }
    }

    /** Ventas entre dos días, ambos incluidos. */
    public List<Venta> listar(LocalDate desde, LocalDate hasta) {
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' es posterior a 'hasta'");
        }
        try {
            return ventaDAO.leerEntre(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer las ventas: " + e.getMessage(), e);
        }
    }

    public LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }

    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
