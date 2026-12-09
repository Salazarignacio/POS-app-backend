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

    @Mock
    private com.salazarignacio.pos.dao.PermisoDAO permisoDAO;

    @Mock
    private UsuarioService usuarioService;

    /** Permisos reales con los valores por defecto (la base de permisos simulada está vacía). */
    private PermisoService permisos() {
        return new PermisoService(permisoDAO, autorizacionService, usuarioService);
    }

    /** "juan" tiene la caja abierta (turno 7); "pedro" no. */
    @BeforeEach
    void cajaAbierta() throws Exception {
        Turno t = new Turno();
        t.setId(7L);
        t.setUsuario("juan");
        lenient().when(turnoDAO.abiertoDe("juan")).thenReturn(t);
    }

    private VentaService ventaService;

    @BeforeEach
    void crearServicio() {
        ventaService = new VentaService(ventaDAO, clienteDAO, turnoDAO, permisos());
    }

    private static VentaItem item(String articulo, double precio, double cantidad) {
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

        Venta guardada = ventaService.registrar(v, "ADMIN");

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
        assertThat(ventaService.registrar(negativo, "ADMIN").getTotal()).isEqualTo(1000.0);

        Venta excesivo = venta(item("Pan", 1000, 1));
        excesivo.setDescuento(5000.0);
        Venta guardada = ventaService.registrar(excesivo, "ADMIN");
        assertThat(guardada.getDescuento()).isEqualTo(1000.0);
        assertThat(guardada.getTotal()).isZero();
    }

    @Test
    void laFechaEsLaHoraDeArgentina() throws Exception {
        Venta guardada = ventaService.registrar(venta(item("Pan", 1000, 1)), "ADMIN");

        LocalDateTime ahoraArgentina = LocalDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires"));
        assertThat(ChronoUnit.SECONDS.between(guardada.getFecha(), ahoraArgentina)).isBetween(0L, 5L);
        assertThat(guardada.getFecha().getNano()).isZero();
    }

    @Test
    void rechazaUnaVentaSinProductos() throws Exception {
        assertThatThrownBy(() -> ventaService.registrar(venta(), "ADMIN"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no tiene productos");
        assertThatThrownBy(() -> ventaService.registrar(null, "ADMIN")).isInstanceOf(IllegalArgumentException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void rechazaCantidadesYPreciosInvalidos() throws Exception {
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", 1000, 0)), "ADMIN"))
                .hasMessageContaining("Cantidad inválida para Pan");
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", -1, 1)), "ADMIN"))
                .hasMessageContaining("Precio inválido para Pan");
        assertThatThrownBy(() -> ventaService.registrar(venta(item(" ", 1000, 1)), "ADMIN"))
                .hasMessageContaining("sin nombre");
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void unaVentaFiadaNecesitaUnClienteExistente() throws Exception {
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(7L);
        when(clienteDAO.leer(7L)).thenReturn(null);

        assertThatThrownBy(() -> ventaService.registrar(fiada, "ADMIN"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no existe");
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void registraUnaVentaFiadaSiElClienteExiste() throws Exception {
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(7L);
        when(clienteDAO.leer(7L)).thenReturn(new Cliente());

        ventaService.registrar(fiada, "ADMIN");

        verify(ventaDAO).crear(fiada);
    }

    @Test
    void unErrorDeLaBaseSeInformaComoErrorDelServidor() throws Exception {
        doThrow(new SQLException("se cayó la conexión")).when(ventaDAO).crear(any());

        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", 1000, 1)), "ADMIN"))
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
        Venta v = ventaService.registrar(venta(item("Pan", 1000, 1)), "ADMIN");
        assertThat(v.getTurnoId()).isEqualTo(7L);
        assertThat(v.getMedioPago()).isEqualTo(MedioPago.EFECTIVO);
    }

    @Test
    void respetaElMedioElegidoYUnaVentaFiadaEsSiempreFiado() throws Exception {
        Venta conDebito = venta(item("Pan", 1000, 1));
        conDebito.setMedioPago("debito");
        assertThat(ventaService.registrar(conDebito, "ADMIN").getMedioPago()).isEqualTo(MedioPago.DEBITO);

        when(clienteDAO.leer(3L)).thenReturn(new Cliente());
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(3L);
        fiada.setMedioPago("EFECTIVO");
        assertThat(ventaService.registrar(fiada, "ADMIN").getMedioPago()).isEqualTo(MedioPago.FIADO);
    }

    @Test
    void rechazaUnMedioDePagoInventado() throws Exception {
        Venta v = venta(item("Pan", 1000, 1));
        v.setMedioPago("CHEQUE");
        assertThatThrownBy(() -> ventaService.registrar(v, "ADMIN")).isInstanceOf(IllegalArgumentException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void sinCajaAbiertaNoSePuedeVender() throws Exception {
        Venta v = venta(item("Pan", 1000, 1));
        v.setUsuario("pedro");
        assertThatThrownBy(() -> ventaService.registrar(v, "ADMIN")).isInstanceOf(CajaCerradaException.class);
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
        Venta v = ventaService.registrar(venta(delCatalogo(1L, "Pan", 1000)), "CAJERO");
        assertThat(v.getAutorizadoPor()).isNull();
        assertThat(v.getItems().get(0).getPrecioLista()).isEqualTo(1000.0);
        verify(autorizacionService, never()).usar(any(), any(), any());
        verify(ventaDAO).crear(v);
    }

    @Test
    void conTopeDeDescuentoElCajeroDescuentaHastaElTopeSinPedirNada() throws Exception {
        when(permisoDAO.leerTodos()).thenReturn(List.of(
                new com.salazarignacio.pos.model.Permiso("CAJERO", "VENTA_DESCUENTO", "PERMITIDO", 10.0)));
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        // 5 % en el precio y 5 % de descuento general: 9,75 % en total
        Venta v = venta(delCatalogo(1L, "Pan", 950));
        v.setDescuento(47.5);
        assertThat(ventaService.registrar(v, "CAJERO").getAutorizadoPor()).isNull();
        verify(autorizacionService, never()).usar(any(), any(), any());
    }

    @Test
    void losDescuentosSeAcumulanParaElTope() throws Exception {
        when(permisoDAO.leerTodos()).thenReturn(List.of(
                new com.salazarignacio.pos.model.Permiso("CAJERO", "VENTA_DESCUENTO", "PERMITIDO", 10.0)));
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        // 10 % en el precio y 10 % de descuento general: 19 %, pasa el tope
        Venta v = venta(delCatalogo(1L, "Pan", 900));
        v.setDescuento(90.0);
        assertThatThrownBy(() -> ventaService.registrar(v, "CAJERO")).isInstanceOf(AutorizacionRequeridaException.class);
        verify(autorizacionService).usar(any(), org.mockito.ArgumentMatchers.contains("19 % menos"), any());
    }

    @Test
    void sinPermisoDeDescuentoNoSeVendeNiConAutorizacion() throws Exception {
        when(permisoDAO.leerTodos()).thenReturn(List.of(
                new com.salazarignacio.pos.model.Permiso("CAJERO", "VENTA_DESCUENTO", "NO", null)));
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        Venta v = venta(delCatalogo(1L, "Pan", 900));
        v.setAutorizacion("firma");
        assertThatThrownBy(() -> ventaService.registrar(v, "CAJERO")).isInstanceOf(SinPermisoException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void unCajeroQueBajaElPrecioNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> ventaService.registrar(venta(delCatalogo(1L, "Pan", 500)), "CAJERO"))
                .isInstanceOf(AutorizacionRequeridaException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void unCajeroQueDescuentaNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        Venta v = venta(delCatalogo(1L, "Pan", 1000));
        v.setDescuento(100.0);
        assertThatThrownBy(() -> ventaService.registrar(v, "CAJERO")).isInstanceOf(AutorizacionRequeridaException.class);
    }

    @Test
    void unCajeroQueVendeAlgoFueraDelCatalogoNecesitaAutorizacion() throws Exception {
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Cualquier cosa", 10, 1)), "CAJERO"))
                .isInstanceOf(AutorizacionRequeridaException.class);
    }

    @Test
    void elMotivoDeLoQueNoEstaEnElCatalogoDiceElPrecioYLaCantidad() throws Exception {
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        Venta v = venta(item("Papitas embolsadas", 1500, 2), item("Caramelo", 50.5, 1));
        assertThatThrownBy(() -> ventaService.registrar(v, "CAJERO")).isInstanceOf(AutorizacionRequeridaException.class);
        verify(autorizacionService).usar(any(), org.mockito.ArgumentMatchers.contains(
                "Papitas embolsadas a $1500 (2 u.), Caramelo a $50"), any());
    }

    @Test
    void conAutorizacionValidaSeGuardaQuienAutorizo() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        when(autorizacionService.usar(eq("firma"), any(), any())).thenReturn("duena");
        Venta v = venta(delCatalogo(1L, "Pan", 800));
        v.setAutorizacion("firma");
        ventaService.registrar(v, "CAJERO");
        assertThat(v.getAutorizadoPor()).isEqualTo("duena");
    }

    @Test
    void subirElPrecioNoNecesitaAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        ventaService.registrar(venta(delCatalogo(1L, "Pan", 1200)), "CAJERO");
        verify(autorizacionService, never()).usar(any(), any(), any());
    }

    @Test
    void lasAnulacionesSeGuardanConLaVentaYSeIgnoranLasInvalidas() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(1L, 1000.0));
        Venta v = venta(delCatalogo(1L, "Pan", 1000));
        com.salazarignacio.pos.model.Anulacion ok = new com.salazarignacio.pos.model.Anulacion();
        ok.setArticulo("Coca 2L");
        ok.setCantidad(2.0);
        ok.setPrecioUnitario(3000.0);
        ok.setUsuario("otro"); // se ignora: vale el de la venta
        com.salazarignacio.pos.model.Anulacion mala = new com.salazarignacio.pos.model.Anulacion();
        mala.setArticulo("Sin cantidad");
        v.setAnulaciones(new java.util.ArrayList<>(List.of(ok, mala)));

        ventaService.registrar(v, "CAJERO");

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
        ventaService.registrar(fiadaPorCajero(1000), "CAJERO");
        verify(autorizacionService, never()).usar(any(), any(), any());
    }

    @Test
    void fiarPorEncimaDelLimiteNecesitaAutorizacion() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(4500.0, 5000.0));
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> ventaService.registrar(fiadaPorCajero(1000), "CAJERO"))
                .isInstanceOf(AutorizacionRequeridaException.class);
        verify(autorizacionService).usar(any(), org.mockito.ArgumentMatchers.contains("Marta quedaría debiendo $5500 (límite $5000)"), any());
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void sinLimiteSeFiaLibremente() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(900000.0, null));
        ventaService.registrar(fiadaPorCajero(1000), "CAJERO");
        verify(autorizacionService, never()).usar(any(), any(), any());
    }

    @Test
    void unAdministradorFiaPorEncimaDelLimiteSinAutorizacion() throws Exception {
        when(clienteDAO.leer(3L)).thenReturn(clienteCon(4500.0, 5000.0));
        ventaService.registrar(fiadaPorCajero(1000), "ADMIN");
        verify(autorizacionService, never()).usar(any(), any(), any());
    }

    // ----- Productos por peso -----

    private static VentaItem pesado(long id, String articulo, double precioKilo, double kilos) {
        VentaItem it = item(articulo, precioKilo, kilos);
        it.setProductoId(id);
        return it;
    }

    @Test
    void unProductoPorPesoSeCobraPorKiloSinAutorizacion() throws Exception {
        // Queso a $10.000 el kilo: el cajero solo carga el peso
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(7L, 10000.0, 1L, 1000.0));
        when(ventaDAO.productosPorPeso(any())).thenReturn(java.util.Set.of(7L));

        Venta v = ventaService.registrar(venta(pesado(7L, "Queso cremoso", 10000, 0.35), delCatalogo(1L, "Pan", 1000)), "CAJERO");

        VentaItem queso = v.getItems().get(0);
        assertThat(queso.getPorPeso()).isTrue();
        assertThat(queso.getCantidad()).isEqualTo(0.35);
        assertThat(queso.getSubtotal()).isEqualTo(3500.0);
        assertThat(v.getItems().get(1).getPorPeso()).isFalse();
        assertThat(v.getTotal()).isEqualTo(4500.0);
        // Un producto pesado cuenta como un artículo
        assertThat(v.getCantidadArticulos()).isEqualTo(2);
        verify(autorizacionService, never()).usar(any(), any(), any());
    }

    @Test
    void elPesoSeRedondeaAlGramo() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(7L, 10000.0));
        when(ventaDAO.productosPorPeso(any())).thenReturn(java.util.Set.of(7L));

        Venta v = ventaService.registrar(venta(pesado(7L, "Queso", 10000, 0.12345)), "CAJERO");

        assertThat(v.getItems().get(0).getCantidad()).isEqualTo(0.123);
        assertThat(v.getTotal()).isEqualTo(1230.0);
    }

    @Test
    void bajarElPrecioPorKiloSigueNecesitandoAutorizacion() throws Exception {
        when(ventaDAO.preciosDeLista(any())).thenReturn(java.util.Map.of(7L, 10000.0));
        when(ventaDAO.productosPorPeso(any())).thenReturn(java.util.Set.of(7L));
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("hace falta"));

        assertThatThrownBy(() -> ventaService.registrar(venta(pesado(7L, "Queso", 8000, 0.5)), "CAJERO"))
                .isInstanceOf(AutorizacionRequeridaException.class);
    }

    @Test
    void unProductoPorUnidadNoAdmiteCantidadesConComa() throws Exception {
        VentaItem pan = delCatalogo(1L, "Coca 2L", 1000);
        pan.setCantidad(0.5);

        assertThatThrownBy(() -> ventaService.registrar(venta(pan), "CAJERO"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("entero");
    }

    @Test
    void laAppNoPuedeMarcarComoPesadoUnProductoQueNoLoEs() throws Exception {
        // Aunque el navegador mande porPeso=true, manda el catálogo
        VentaItem pan = delCatalogo(1L, "Pan", 1000);
        pan.setPorPeso(true);
        pan.setCantidad(0.5);

        assertThatThrownBy(() -> ventaService.registrar(venta(pan), "CAJERO"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
