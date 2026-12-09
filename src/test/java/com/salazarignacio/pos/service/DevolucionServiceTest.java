package com.salazarignacio.pos.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.dao.VentaDAO;
import com.salazarignacio.pos.model.Comprobante;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.model.Venta;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DevolucionServiceTest {

    private VentaDAO ventaDAO;
    private TurnoDAO turnoDAO;
    private FacturacionService facturacion;
    private DevolucionService servicio;
    private AutorizacionService autorizaciones;
    private com.salazarignacio.pos.dao.PermisoDAO permisoDAO;
    private Venta venta;

    @BeforeEach
    void preparar() throws Exception {
        ventaDAO = mock(VentaDAO.class);
        turnoDAO = mock(TurnoDAO.class);
        facturacion = mock(FacturacionService.class);
        autorizaciones = mock(AutorizacionService.class);
        permisoDAO = mock(com.salazarignacio.pos.dao.PermisoDAO.class);
        servicio = new DevolucionService(ventaDAO, turnoDAO, facturacion,
                new PermisoService(permisoDAO, autorizaciones, mock(UsuarioService.class)));
        venta = new Venta();
        venta.setId(5L);
        venta.setTotal(1000.0);
        venta.setMedioPago(MedioPago.EFECTIVO);
        when(ventaDAO.leer(5L)).thenReturn(venta);
        when(ventaDAO.anular(any(), any(), anyString(), anyString(), any(), any())).thenReturn(true);
    }

    private Turno turno(long id) {
        Turno t = new Turno();
        t.setId(id);
        return t;
    }

    @Test
    void enEfectivoLaPlataSaleDeLaCajaDelQueAnula() throws Exception {
        when(turnoDAO.abiertoDe("ana")).thenReturn(turno(7));
        servicio.anular(5, " se equivocó de producto ", "ana", "ADMIN", null);
        verify(ventaDAO).anular(eq(venta), any(LocalDateTime.class), eq("ana"), eq("se equivocó de producto"), isNull(), eq(7L));
    }

    @Test
    void enEfectivoSinCajaAbiertaNoSeAnula() throws Exception {
        assertThrows(CajaCerradaException.class, () -> servicio.anular(5, "motivo", "ana", "ADMIN", null));
        verify(ventaDAO, never()).anular(any(), any(), anyString(), anyString(), any(), any());
    }

    @Test
    void conTarjetaOFiadaNoSeTocaLaCaja() throws Exception {
        venta.setMedioPago(MedioPago.DEBITO);
        servicio.anular(5, "motivo", "ana", "ADMIN", null);
        verify(ventaDAO).anular(eq(venta), any(), eq("ana"), eq("motivo"), isNull(), isNull());

        venta.setMedioPago(MedioPago.FIADO);
        venta.setClienteId(3L);
        servicio.anular(5, "motivo", "ana", "ADMIN", null);
        verify(turnoDAO, never()).abiertoDe(anyString());
    }

    @Test
    void siEstabaFacturadaSeHaceLaNotaDeCredito() throws Exception {
        venta.setMedioPago(MedioPago.QR);
        Comprobante factura = new Comprobante();
        factura.setEstado(Comprobante.AUTORIZADO);
        doAnswer(inv -> {
            List<Venta> ventas = inv.getArgument(0);
            ventas.get(0).setComprobante(factura);
            return null;
        }).when(facturacion).completar(any());

        servicio.anular(5, "motivo", "ana", "ADMIN", null);

        verify(facturacion).notaCredito(factura);
        verify(facturacion, never()).cancelarOResolver(any());
    }

    @Test
    void unaFacturaSinAutorizarSeCancela() throws Exception {
        venta.setMedioPago(MedioPago.QR);
        Comprobante factura = new Comprobante();
        factura.setEstado(Comprobante.PENDIENTE);
        Comprobante cancelada = new Comprobante();
        cancelada.setEstado(Comprobante.CANCELADO);
        doAnswer(inv -> {
            List<Venta> ventas = inv.getArgument(0);
            ventas.get(0).setComprobante(factura);
            return null;
        }).when(facturacion).completar(any());
        when(facturacion.cancelarOResolver(factura)).thenReturn(cancelada);

        servicio.anular(5, "motivo", "ana", "ADMIN", null);

        verify(facturacion, never()).notaCredito(any());
    }

    @Test
    void hayQueDecirPorQueYNoSeAnulaDosVeces() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> servicio.anular(5, "  ", "ana", "ADMIN", null));
        venta.setAnuladaEn(LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, () -> servicio.anular(5, "motivo", "ana", "ADMIN", null));
        when(ventaDAO.leer(6L)).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> servicio.anular(6, "motivo", "ana", "ADMIN", null));
    }

    @Test
    void unCajeroNecesitaAutorizacionParaAnularYNoSeTocaNada() throws Exception {
        when(turnoDAO.abiertoDe("ana")).thenReturn(turno(7));
        when(autorizaciones.usar(isNull(), anyString(), any())).thenThrow(new AutorizacionRequeridaException("falta"));
        assertThrows(AutorizacionRequeridaException.class, () -> servicio.anular(5, "motivo", "ana", "CAJERO", null));
        verify(ventaDAO, never()).anular(any(), any(), anyString(), anyString(), any(), any());
        verify(facturacion, never()).notaCredito(any());
    }

    @Test
    void conAutorizacionLaAnulacionGuardaQuienAutorizo() throws Exception {
        when(turnoDAO.abiertoDe("ana")).thenReturn(turno(7));
        when(autorizaciones.usar(eq("firma"), anyString(), any())).thenReturn("marta");
        servicio.anular(5, "motivo", "ana", "CAJERO", "firma");
        verify(ventaDAO).anular(eq(venta), any(), eq("ana"), eq("motivo"), eq("marta"), eq(7L));
    }

    @Test
    void siElAdministradorLeSacaElPermisoNoSePuedeNiConAutorizacion() throws Exception {
        when(turnoDAO.abiertoDe("ana")).thenReturn(turno(7));
        when(permisoDAO.leerTodos()).thenReturn(List.of(
                new com.salazarignacio.pos.model.Permiso("CAJERO", "VENTA_ANULAR", "NO", null)));
        assertThrows(SinPermisoException.class, () -> servicio.anular(5, "motivo", "ana", "CAJERO", "firma"));
        verify(autorizaciones, never()).usar(any(), any(), any());
    }
}
