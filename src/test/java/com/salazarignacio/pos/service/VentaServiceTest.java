package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.ClienteDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.dao.VentaDAO;
import com.salazarignacio.pos.model.Cliente;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VentaServiceTest {

    @Mock
    private VentaDAO ventaDAO;

    @Mock
    private ClienteDAO clienteDAO;

    @Mock
    private TurnoDAO turnoDAO;

    @Mock
    private AutorizacionService autorizacionService;

    /** "juan" tiene la caja abierta (turno 7); "pedro" no. */
    @BeforeEach
    void cajaAbierta() throws Exception {
        Turno t = new Turno();
        t.setId(7L);
        t.setUsuario("juan");
        lenient().when(turnoDAO.abiertoDe("juan")).thenReturn(t);
    }

    @InjectMocks
    private VentaService ventaService;

    private static VentaItem item(String articulo, double precio, int cantidad) {
        VentaItem it = new VentaItem();
        it.setArticulo(articulo);
        it.setPrecioUnitario(precio);
        it.setCantidad(cantidad);
        return it;
    }

    private static Venta venta(VentaItem... items) {
        Venta v = new Venta();
        v.setUsuario("juan");
        v.setItems(new java.util.ArrayList<>(List.of(items)));
        return v;
    }

    @Test
    void recalculaLosImportesEnElServidorIgnorandoLosDelCliente() throws Exception {
        Venta v = venta(item("Yerba", 2500.10, 2), item("Galletitas", 1199.99, 3));
        // Valores que manda el navegador y que no deben usarse
        v.setSubtotal(1.0);
        v.setTotal(1.0);
        v.setCantidadArticulos(99);
        v.setDescuento(100.0);

        Venta guardada = ventaService.registrar(v, true);

        assertThat(guardada.getItems()).extracting(VentaItem::getSubtotal).containsExactly(5000.20, 3599.97);
        assertThat(guardada.getSubtotal()).isEqualTo(8600.17);
        assertThat(guardada.getDescuento()).isEqualTo(100.0);
        assertThat(guardada.getTotal()).isEqualTo(8500.17);
        assertThat(guardada.getCantidadArticulos()).isEqualTo(5);
        verify(ventaDAO).crear(v);
    }

    @Test
    void elDescuentoNoPuedeSerNegativoNiMayorQueElSubtotal() throws Exception {
        Venta negativo = venta(item("Pan", 1000, 1));
        negativo.setDescuento(-500.0);
        assertThat(ventaService.registrar(negativo, true).getTotal()).isEqualTo(1000.0);

        Venta excesivo = venta(item("Pan", 1000, 1));
        excesivo.setDescuento(5000.0);
        Venta guardada = ventaService.registrar(excesivo, true);
        assertThat(guardada.getDescuento()).isEqualTo(1000.0);
        assertThat(guardada.getTotal()).isZero();
    }

    @Test
    void laFechaEsLaHoraDeArgentina() throws Exception {
        Venta guardada = ventaService.registrar(venta(item("Pan", 1000, 1)), true);

        LocalDateTime ahoraArgentina = LocalDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires"));
        assertThat(ChronoUnit.SECONDS.between(guardada.getFecha(), ahoraArgentina)).isBetween(0L, 5L);
        assertThat(guardada.getFecha().getNano()).isZero();
    }

    @Test
    void rechazaUnaVentaSinProductos() throws Exception {
        assertThatThrownBy(() -> ventaService.registrar(venta(), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no tiene productos");
        assertThatThrownBy(() -> ventaService.registrar(null, true)).isInstanceOf(IllegalArgumentException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void rechazaCantidadesYPreciosInvalidos() throws Exception {
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", 1000, 0)), true))
                .hasMessageContaining("Cantidad inválida para Pan");
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", -1, 1)), true))
                .hasMessageContaining("Precio inválido para Pan");
        assertThatThrownBy(() -> ventaService.registrar(venta(item(" ", 1000, 1)), true))
                .hasMessageContaining("sin nombre");
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void unaVentaFiadaNecesitaUnClienteExistente() throws Exception {
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(7L);
        when(clienteDAO.leer(7L)).thenReturn(null);

        assertThatThrownBy(() -> ventaService.registrar(fiada, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no existe");
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void registraUnaVentaFiadaSiElClienteExiste() throws Exception {
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(7L);
        when(clienteDAO.leer(7L)).thenReturn(new Cliente());

        ventaService.registrar(fiada, true);

        verify(ventaDAO).crear(fiada);
    }

    @Test
    void unErrorDeLaBaseSeInformaComoErrorDelServidor() throws Exception {
        doThrow(new SQLException("se cayó la conexión")).when(ventaDAO).crear(any());

        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", 1000, 1)), true))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("se cayó la conexión");
    }

    @Test
    void listarIncluyeElDiaHastaCompleto() throws Exception {
        LocalDate desde = LocalDate.of(2026, 11, 1);
        LocalDate hasta = LocalDate.of(2026, 11, 30);

        ventaService.listar(desde, hasta);

        verify(ventaDAO).leerEntre(LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 12, 1, 0, 0));
    }

    @Test
    void listarRechazaUnRangoInvertido() {
        assertThatThrownBy(() -> ventaService.listar(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void laVentaQuedaEnLaCajaAbiertaYSinMedioEsEfectivo() throws Exception {
        Venta v = ventaService.registrar(venta(item("Pan", 1000, 1)), true);
        assertThat(v.getTurnoId()).isEqualTo(7L);
        assertThat(v.getMedioPago()).isEqualTo(MedioPago.EFECTIVO);
    }

    @Test
    void respetaElMedioElegidoYUnaVentaFiadaEsSiempreFiado() throws Exception {
        Venta conDebito = venta(item("Pan", 1000, 1));
        conDebito.setMedioPago("debito");
        assertThat(ventaService.registrar(conDebito, true).getMedioPago()).isEqualTo(MedioPago.DEBITO);

        when(clienteDAO.leer(3L)).thenReturn(new Cliente());
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(3L);
        fiada.setMedioPago("EFECTIVO");
        assertThat(ventaService.registrar(fiada, true).getMedioPago()).isEqualTo(MedioPago.FIADO);
    }

    @Test
    void rechazaUnMedioDePagoInventado() throws Exception {
        Venta v = venta(item("Pan", 1000, 1));
        v.setMedioPago("CHEQUE");
        assertThatThrownBy(() -> ventaService.registrar(v, true)).isInstanceOf(IllegalArgumentException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void sinCajaAbiertaNoSePuedeVender() throws Exception {
        Venta v = venta(item("Pan", 1000, 1));
        v.setUsuario("pedro");
        assertThatThrownBy(() -> ventaService.registrar(v, true)).isInstanceOf(CajaCerradaException.class);
        verify(ventaDAO, never()).crear(any());
    }

    // ----- Controles contra robos (cajero, no administrador) -----

    private static VentaItem delCatalogo(long id, String articulo, double precio) {
        VentaItem it = item(articulo, precio, 1);
        it.setProductoId(id);
        return it;
    }

    @Test
    void unCajeroAPrecioDeListaNoNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        Venta v = ventaService.registrar(venta(delCatalogo(1L, "Pan", 1000)), false);
        assertThat(v.getAutorizadoPor()).isNull();
        assertThat(v.getItems().get(0).getPrecioLista()).isEqualTo(1000.0);
        verify(autorizacionService, never()).validar(any(), any());
        verify(ventaDAO).crear(v);
    }

    @Test
    void unCajeroQueBajaElPrecioNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.validar(any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> ventaService.registrar(venta(delCatalogo(1L, "Pan", 500)), false))
                .isInstanceOf(AutorizacionRequeridaException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void unCajeroQueDescuentaNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.validar(any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        Venta v = venta(delCatalogo(1L, "Pan", 1000));
        v.setDescuento(100.0);
        assertThatThrownBy(() -> ventaService.registrar(v, false)).isInstanceOf(AutorizacionRequeridaException.class);
    }

    @Test
    void unCajeroQueVendeAlgoFueraDelCatalogoNecesitaAutorizacion() throws Exception {
        when(autorizacionService.validar(any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Cualquier cosa", 10, 1)), false))
                .isInstanceOf(AutorizacionRequeridaException.class);
    }

    @Test
    void conAutorizacionValidaSeGuardaQuienAutorizo() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.validar(eq("firma"), any())).thenReturn("duena");
        Venta v = venta(delCatalogo(1L, "Pan", 800));
        v.setAutorizacion("firma");
        ventaService.registrar(v, false);
        assertThat(v.getAutorizadoPor()).isEqualTo("duena");
    }

    @Test
    void subirElPrecioNoNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        ventaService.registrar(venta(delCatalogo(1L, "Pan", 1200)), false);
        verify(autorizacionService, never()).validar(any(), any());
    }

    @Test
    void lasAnulacionesSeGuardanConLaVentaYSeIgnoranLasInvalidas() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        Venta v = venta(delCatalogo(1L, "Pan", 1000));
        com.salazarignacio.pos.model.Anulacion ok = new com.salazarignacio.pos.model.Anulacion();
        ok.setArticulo("Coca 2L");
        ok.setCantidad(2);
        ok.setPrecioUnitario(3000.0);
        ok.setUsuario("otro"); // se ignora: vale el de la venta
        com.salazarignacio.pos.model.Anulacion mala = new com.salazarignacio.pos.model.Anulacion();
        mala.setArticulo("Sin cantidad");
        v.setAnulaciones(new java.util.ArrayList<>(List.of(ok, mala)));

        ventaService.registrar(v, false);

        assertThat(v.getAnulaciones()).hasSize(1);
        var a = v.getAnulaciones().get(0);
        assertThat(a.getMonto()).isEqualTo(6000.0);
        assertThat(a.getUsuario()).isEqualTo("juan");
        assertThat(a.getTurnoId()).isEqualTo(7L);
        assertThat(a.getTipo()).isEqualTo("QUITADO");
    }

    // ----- Límite de crédito del fiado -----

    private static Cliente clienteCon(Double saldo, Double limite) {
        Cliente c = new Cliente();
        c.setId(3L);
        c.setNombre("Marta");
        c.setSaldo(saldo);
        c.setLimite(limite);
        return c;
    }

    private Venta fiadaPorCajero(double precio) throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, precio));
        Venta v = venta(delCatalogo(1L, "Pan", precio));
        v.setClienteId(3L);
        return v;
    }

    @Test
    void fiarDentroDelLimiteNoNecesitaAutorizacion() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(4000.0, 5000.0));
        ventaService.registrar(fiadaPorCajero(1000), false);
        verify(autorizacionService, never()).validar(any(), any());
    }

    @Test
    void fiarPorEncimaDelLimiteNecesitaAutorizacion() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(4500.0, 5000.0));
        when(autorizacionService.validar(any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> ventaService.registrar(fiadaPorCajero(1000), false))
                .isInstanceOf(AutorizacionRequeridaException.class);
        verify(autorizacionService).validar(any(), org.mockito.ArgumentMatchers.contains("Marta quedaría debiendo $5500 (límite $5000)"));
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void sinLimiteSeFiaLibremente() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(900000.0, null));
        ventaService.registrar(fiadaPorCajero(1000), false);
        verify(autorizacionService, never()).validar(any(), any());
    }

    @Test
    void unAdministradorFiaPorEncimaDelLimiteSinAutorizacion() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(4500.0, 5000.0));
        ventaService.registrar(fiadaPorCajero(1000), true);
        verify(autorizacionService, never()).validar(any(), any());
    }
}
