package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.dao.VentaDAO;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.model.Comprobante;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.model.Venta;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Anulación (devolución) de una venta ya cobrada, solo para administradores.
 * Vuelve el stock; si se cobró en efectivo, la plata sale de la caja del que anula; si era fiada, baja la deuda.
 * Si estaba facturada, se emite la nota de crédito; si la factura nunca se autorizó, se cancela.
 */
@Service
public class DevolucionService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final int MAX_MOTIVO = 200;

    private final VentaDAO ventaDAO;
    private final TurnoDAO turnoDAO;
    private final FacturacionService facturacion;
    private final PermisoService permisos;

    public DevolucionService(VentaDAO ventaDAO, TurnoDAO turnoDAO, FacturacionService facturacion,
            PermisoService permisos) {
        this.ventaDAO = ventaDAO;
        this.turnoDAO = turnoDAO;
        this.facturacion = facturacion;
        this.permisos = permisos;
    }

    /**
     * Anula una venta. Según los permisos del rol puede hacer falta una autorización (de un solo uso), que se
     * controla después de validar la venta, para no gastarla en un pedido que igual iba a fallar.
     */
    public Venta anular(long ventaId, String motivo, String usuario, String rol, String autorizacion) {
        String m = motivo == null ? "" : motivo.trim().replaceAll("\s+", " ");
        if (m.isEmpty()) {
            throw new IllegalArgumentException("Escribí el motivo de la anulación");
        }
        if (m.length() > MAX_MOTIVO) {
            m = m.substring(0, MAX_MOTIVO);
        }
        try {
            Venta venta = ventaDAO.leer(ventaId);
            if (venta == null) {
                throw new IllegalArgumentException("No existe la venta " + ventaId);
            }
            if (venta.getAnuladaEn() != null) {
                throw new IllegalArgumentException("La venta ya está anulada");
            }
            Long turnoRetiro = null;
            if (venta.getClienteId() == null && esEfectivo(venta.getMedioPago())) {
                // La plata sale del único cajón: de la caja que esté abierta, aunque sea de otro usuario
                Turno t = turnoDAO.abierto();
                if (t == null) {
                    throw new CajaCerradaException("Abrí la caja: la devolución en efectivo sale de ahí.");
                }
                turnoRetiro = t.getId();
            }
            String autorizadoPor = permisos.exigir(rol, autorizacion,
                    PermisoService.Requisito.de(Accion.VENTA_ANULAR, "anular la venta #" + ventaId));

            facturacion.completar(List.of(venta));
            Comprobante factura = venta.getComprobante();
            // Una factura que quedó en el aire se resuelve antes de tocar nada: puede que ARCA ya la haya autorizado
            if (factura != null && !Comprobante.AUTORIZADO.equals(factura.getEstado())) {
                factura = facturacion.cancelarOResolver(factura);
            }

            if (!ventaDAO.anular(venta, LocalDateTime.now(ZONA).withNano(0), usuario, m, autorizadoPor, turnoRetiro)) {
                throw new IllegalArgumentException("La venta ya está anulada");
            }
            if (factura != null && Comprobante.AUTORIZADO.equals(factura.getEstado())) {
                facturacion.notaCredito(factura);
            }
            Venta anulada = ventaDAO.leer(ventaId);
            facturacion.completar(List.of(anulada));
            return anulada;
        } catch (SQLException e) {
            throw new RuntimeException("Error al anular la venta: " + e.getMessage(), e);
        }
    }

    private static boolean esEfectivo(String medio) {
        return medio == null || MedioPago.EFECTIVO.equals(medio);
    }
}
