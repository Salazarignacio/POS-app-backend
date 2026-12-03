package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.ClienteDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.dao.VentaDAO;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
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
    private final TurnoDAO turnoDAO;

    public VentaService(VentaDAO ventaDAO, ClienteDAO clienteDAO, TurnoDAO turnoDAO) {
        this.ventaDAO = ventaDAO;
        this.clienteDAO = clienteDAO;
        this.turnoDAO = turnoDAO;
    }

    /**
     * Valida la venta, recalcula los importes en el servidor y la registra en la caja abierta
     * del usuario. Sin caja abierta no se puede vender (CajaCerradaException).
     */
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
        // Una venta fiada no se cobra en el momento: su medio es siempre FIADO
        venta.setMedioPago(venta.getClienteId() != null ? MedioPago.FIADO : MedioPago.validarAlCobrar(venta.getMedioPago()));

        try {
            Turno turno = venta.getUsuario() == null ? null : turnoDAO.abiertoDe(venta.getUsuario());
            if (turno == null) {
                throw new CajaCerradaException();
            }
            venta.setTurnoId(turno.getId());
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
