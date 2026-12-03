package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.ClienteDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.Anulacion;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.dao.VentaDAO;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class VentaService {

    // La hora de la venta es la de Argentina aunque el servidor esté en otra zona
    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    private final VentaDAO ventaDAO;
    private final ClienteDAO clienteDAO;
    private final TurnoDAO turnoDAO;
    private final AutorizacionService autorizacionService;

    // Como mucho se guardan estas anulaciones por venta (protege la base de un pedido malicioso)
    private static final int MAX_ANULACIONES = 200;

    public VentaService(VentaDAO ventaDAO, ClienteDAO clienteDAO, TurnoDAO turnoDAO,
            AutorizacionService autorizacionService) {
        this.ventaDAO = ventaDAO;
        this.clienteDAO = clienteDAO;
        this.turnoDAO = turnoDAO;
        this.autorizacionService = autorizacionService;
    }

    /**
     * Valida la venta, recalcula los importes en el servidor y la registra en la caja abierta
     * del usuario. Sin caja abierta no se puede vender (CajaCerradaException).
     *
     * Control contra robos: si un cajero cobra algo por debajo del precio de lista, aplica un descuento
     * o vende algo que no está en el catálogo, hace falta la autorización de un administrador
     * (AutorizacionRequeridaException). Cada renglón guarda el precio de lista, y la venta, quién autorizó.
     */
    public Venta registrar(Venta venta, boolean esAdmin) {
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
        controlarPrecios(venta, esAdmin);
        venta.setAnulaciones(limpiarAnulaciones(venta));

        // Una venta fiada no se cobra en el momento: su medio es siempre FIADO
        venta.setMedioPago(venta.getClienteId() != null ? MedioPago.FIADO : MedioPago.validarAlCobrar(venta.getMedioPago()));

        try {
            Turno turno = venta.getUsuario() == null ? null : turnoDAO.abiertoDe(venta.getUsuario());
            if (turno == null) {
                throw new CajaCerradaException();
            }
            venta.setTurnoId(turno.getId());
            for (Anulacion a : venta.getAnulaciones()) {
                a.setTurnoId(turno.getId());
            }
            if (venta.getClienteId() != null && clienteDAO.leer(venta.getClienteId()) == null) {
                throw new IllegalArgumentException("El cliente de la venta fiada no existe");
            }
            ventaDAO.crear(venta);
            return venta;
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar la venta: " + e.getMessage(), e);
        }
    }

    /** Completa el precio de lista de cada renglón y exige autorización si el cajero cobró de menos. */
    private void controlarPrecios(Venta venta, boolean esAdmin) {
        Map<Long, Double> lista;
        try {
            lista = ventaDAO.preciosDeLista(venta.getItems().stream()
                    .map(VentaItem::getProductoId).filter(Objects::nonNull).distinct().toList());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los precios: " + e.getMessage(), e);
        }

        List<String> motivos = new ArrayList<>();
        for (VentaItem item : venta.getItems()) {
            Double precioLista = item.getProductoId() == null ? null : lista.get(item.getProductoId());
            item.setPrecioLista(precioLista);
            if (precioLista == null) {
                motivos.add(item.getArticulo() + " no está en el catálogo");
            } else if (item.getPrecioUnitario() < precioLista - 0.005) {
                motivos.add(item.getArticulo() + " a $" + formato(item.getPrecioUnitario())
                        + " (lista $" + formato(precioLista) + ")");
            }
        }
        if (venta.getDescuento() > 0) {
            motivos.add("descuento de $" + formato(venta.getDescuento()));
        }

        venta.setAutorizadoPor(null);
        if (!motivos.isEmpty() && !esAdmin) {
            String motivo = "Un administrador tiene que autorizar: " + String.join("; ", motivos) + ".";
            venta.setAutorizadoPor(autorizacionService.validar(venta.getAutorizacion(), motivo));
        }
    }

    /** Las anulaciones las manda la app: se validan y se completan acá (usuario, fecha, monto). */
    private List<Anulacion> limpiarAnulaciones(Venta venta) {
        List<Anulacion> limpias = new ArrayList<>();
        if (venta.getAnulaciones() == null) {
            return limpias;
        }
        for (Anulacion a : venta.getAnulaciones()) {
            if (limpias.size() >= MAX_ANULACIONES) {
                break;
            }
            Anulacion limpia = Anulacion.desdeCarrito(a, Anulacion.QUITADO, venta.getUsuario(), venta.getFecha());
            if (limpia != null) {
                limpias.add(limpia);
            }
        }
        return limpias;
    }

    private static String formato(double valor) {
        return valor == Math.rint(valor) ? String.valueOf((long) valor) : String.format("%.2f", valor);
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
