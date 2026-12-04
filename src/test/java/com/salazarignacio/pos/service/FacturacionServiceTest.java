package com.salazarignacio.pos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.arca.ArcaCliente;
import com.salazarignacio.pos.arca.ArcaException;
import com.salazarignacio.pos.arca.Fiscal;
import com.salazarignacio.pos.dao.ComprobanteDAO;
import com.salazarignacio.pos.dao.NegocioDAO;
import com.salazarignacio.pos.model.Comprobante;
import com.salazarignacio.pos.model.DatosFactura;
import com.salazarignacio.pos.model.Negocio;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FacturacionServiceTest {

    /** Base en memoria para los comprobantes. */
    static class Memoria extends ComprobanteDAO {
        final Map<Long, Comprobante> datos = new HashMap<>();
        final List<ClienteFiscal> clientes = new ArrayList<>();
        long proximo = 1;

        @Override
        public void crear(Comprobante c) {
            c.setId(proximo++);
            datos.put(c.getId(), c);
        }

        @Override
        public void actualizar(Comprobante c) {
            datos.put(c.getId(), c);
        }

        @Override
        public Comprobante leer(long id) {
            return datos.get(id);
        }

        @Override
        public List<Comprobante> pendientes(int limite) {
            return datos.values().stream().filter(c -> Comprobante.PENDIENTE.equals(c.getEstado())).toList();
        }

        @Override
        public Map<Long, List<Comprobante>> deVentas(Collection<Long> ventaIds) {
            Map<Long, List<Comprobante>> r = new HashMap<>();
            datos.values().stream().filter(c -> ventaIds.contains(c.getVentaId()))
                    .forEach(c -> r.computeIfAbsent(c.getVentaId(), k -> new ArrayList<>()).add(c));
            return r;
        }

        @Override
        public void guardarCliente(ClienteFiscal c, LocalDateTime ahora) {
            clientes.add(c);
        }
    }

    private static final long CUIT = 20409378472L;

    private Memoria dao;
    private NegocioDAO negocioDAO;
    private ArcaCliente arca;
    private FacturacionService servicio;
    private Negocio negocio;

    @BeforeEach
    void preparar() throws Exception {
        dao = new Memoria();
        negocioDAO = mock(NegocioDAO.class);
        arca = mock(ArcaCliente.class);
        servicio = new FacturacionService(dao, negocioDAO, arca, 10_000_000);
        negocio = new Negocio("Almacén", null, null);
        negocio.setFacturacion(true);
        negocio.setCuit(String.valueOf(CUIT));
        negocio.setCondicionIva(Fiscal.RESPONSABLE_INSCRIPTO);
        negocio.setPuntoVenta(2);
        negocio.setRazonSocial("Almacén SRL");
        negocio.setInicioActividades(LocalDate.of(2020, 1, 1));
        when(negocioDAO.leer()).thenReturn(negocio);
        when(arca.configurado()).thenReturn(true);
    }

    private static Venta venta(double total, DatosFactura factura) {
        Venta v = new Venta();
        v.setId(9L);
        VentaItem it = new VentaItem();
        it.setArticulo("Queso");
        it.setPrecioUnitario(total);
        it.setCantidad(1.0);
        it.setSubtotal(total);
        it.setIva(21.0);
        v.getItems().add(it);
        v.setTotal(total);
        v.setFactura(factura);
        return v;
    }

    private static DatosFactura datos(String modo, String doc, String nombre, Integer condicion) {
        DatosFactura f = new DatosFactura();
        f.setModo(modo);
        f.setDocumento(doc);
        f.setNombre(nombre);
        f.setCondicionIva(condicion);
        return f;
    }

    private void aprobar(String cae) {
        when(arca.solicitar(eq(CUIT), any())).thenReturn(
                new ArcaCliente.Resultado(true, cae, LocalDate.of(2026, 12, 14), null));
    }

    // ---------- Qué comprobante se pide ----------

    @Test
    void conLaFacturacionActivaPorDefectoSeFacturaAConsumidorFinal() {
        FacturacionService.Receptor r = servicio.receptorDe(venta(121, null));
        assertEquals(Fiscal.DOC_SIN_IDENTIFICAR, r.docTipo());
        assertEquals(0, r.docNro());
        assertEquals(Fiscal.RECEPTOR_CONSUMIDOR_FINAL, r.condicion());
    }

    @Test
    void sinFacturaNoSePideNada() {
        assertNull(servicio.receptorDe(venta(121, datos(DatosFactura.NINGUNA, null, null, null))));
        negocio.setFacturacion(false);
        assertNull(servicio.receptorDe(venta(121, null)));
        // Apagada, pedir factura es un error (no se vende creyendo que se facturó)
        assertThrows(IllegalArgumentException.class,
                () -> servicio.receptorDe(venta(121, datos(DatosFactura.CONSUMIDOR_FINAL, null, null, null))));
    }

    @Test
    void aUnClienteHayQueDarleCuitValidoCondicionYNombre() {
        assertThrows(IllegalArgumentException.class, () -> servicio.receptorDe(
                venta(121, datos(DatosFactura.CLIENTE, "20409378473", "Juan", Fiscal.RECEPTOR_MONOTRIBUTO))));
        assertThrows(IllegalArgumentException.class, () -> servicio.receptorDe(
                venta(121, datos(DatosFactura.CLIENTE, "20409378472", "Juan", null))));
        assertThrows(IllegalArgumentException.class, () -> servicio.receptorDe(
                venta(121, datos(DatosFactura.CLIENTE, "20409378472", " ", Fiscal.RECEPTOR_MONOTRIBUTO))));
        FacturacionService.Receptor r = servicio.receptorDe(
                venta(121, datos(DatosFactura.CLIENTE, "20-40937847-2", " Juan  Pérez ", Fiscal.RECEPTOR_MONOTRIBUTO)));
        assertEquals(Fiscal.DOC_CUIT, r.docTipo());
        assertEquals(CUIT, r.docNro());
        assertEquals("Juan Pérez", r.nombre());
    }

    @Test
    void unConsumidorFinalSePuedeIdentificarConDniYDesdeElUmbralEsObligatorio() {
        FacturacionService.Receptor r = servicio.receptorDe(venta(121, datos(DatosFactura.CONSUMIDOR_FINAL, "30.123.456", null, null)));
        assertEquals(Fiscal.DOC_DNI, r.docTipo());
        assertEquals(30123456, r.docNro());
        assertThrows(IllegalArgumentException.class,
                () -> servicio.receptorDe(venta(10_000_000, datos(DatosFactura.CONSUMIDOR_FINAL, null, null, null))));
        assertThrows(IllegalArgumentException.class,
                () -> servicio.receptorDe(venta(121, datos(DatosFactura.CONSUMIDOR_FINAL, "123", null, null))));
    }

    // ---------- Pedido del CAE ----------

    @Test
    void facturaBAConsumidorFinalConElNumeroSiguiente() {
        when(arca.ultimoAutorizado(CUIT, 2, Fiscal.FACTURA_B)).thenReturn(41L);
        aprobar("75000000000001");
        Venta v = venta(121, null);

        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));

        assertEquals(Comprobante.AUTORIZADO, c.getEstado());
        assertEquals(Fiscal.FACTURA_B, c.getTipo());
        assertEquals(42, c.getNumero());
        assertEquals("00002-00000042", c.getNumeroCompleto());
        assertEquals("75000000000001", c.getCae());
        assertNotNull(c.getQr());
        assertNull(c.getNumeroIntentado());
        ArgumentCaptor<ArcaCliente.Solicitud> s = ArgumentCaptor.forClass(ArcaCliente.Solicitud.class);
        verify(arca).solicitar(eq(CUIT), s.capture());
        assertEquals(42, s.getValue().numero());
        assertEquals(100, s.getValue().neto());
        assertEquals(21, s.getValue().iva());
        assertEquals(Fiscal.RECEPTOR_CONSUMIDOR_FINAL, s.getValue().condicionReceptor());
        assertTrue(dao.clientes.isEmpty()); // un consumidor final anónimo no se guarda
    }

    @Test
    void aUnMonotributistaLeHaceFacturaAYGuardaElCliente() {
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(0L);
        aprobar("75000000000002");
        Venta v = venta(121, datos(DatosFactura.CLIENTE, "30712345671", "Kiosco SA", Fiscal.RECEPTOR_MONOTRIBUTO));

        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));

        assertEquals(Fiscal.FACTURA_A, c.getTipo());
        assertEquals(1, c.getNumero());
        assertEquals(1, dao.clientes.size());
        assertEquals("Kiosco SA", dao.clientes.get(0).nombre());
    }

    @Test
    void unMonotributistaHaceFacturaCSinIva() {
        negocio.setCondicionIva(Fiscal.MONOTRIBUTO);
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(0L);
        aprobar("75000000000003");
        Venta v = venta(121, null);

        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));

        assertEquals(Fiscal.FACTURA_C, c.getTipo());
        assertEquals(121, c.getNeto());
        assertEquals(0, c.getIva());
        assertTrue(c.getAlicuotas().isEmpty());
    }

    @Test
    void siArcaRechazaQuedaRechazadaConElMotivo() {
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(5L);
        when(arca.solicitar(eq(CUIT), any())).thenReturn(new ArcaCliente.Resultado(false, null, null, "10016: número repetido"));
        Venta v = venta(121, null);

        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));

        assertEquals(Comprobante.RECHAZADO, c.getEstado());
        assertEquals("10016: número repetido", c.getError());
        assertNull(c.getNumero());
        assertNull(c.getNumeroIntentado());
    }

    @Test
    void sinConexionQuedaPendienteYAlReintentarSeTomaElCaeSiArcaYaLaHabiaAutorizado() {
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(7L);
        when(arca.solicitar(eq(CUIT), any())).thenThrow(new ArcaException("No hay conexión con ARCA", true));
        Venta v = venta(121, null);

        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));
        assertEquals(Comprobante.PENDIENTE, c.getEstado());
        assertEquals(8, c.getNumeroIntentado());
        assertEquals("No hay conexión con ARCA", c.getError());

        // La respuesta se había perdido, pero ARCA sí la autorizó: se adopta sin pedir otro número
        when(arca.consultar(CUIT, 2, Fiscal.FACTURA_B, 8)).thenReturn(
                new ArcaCliente.Consulta("75000000000008", LocalDate.of(2026, 12, 14), 121, 0));
        servicio.reintentarPendientes();

        Comprobante r = dao.leer(c.getId());
        assertEquals(Comprobante.AUTORIZADO, r.getEstado());
        assertEquals(8, r.getNumero());
        assertEquals("75000000000008", r.getCae());
        verify(arca).solicitar(eq(CUIT), any()); // una sola vez
    }

    @Test
    void siArcaNoTieneElNumeroIntentadoSePideDeNuevo() {
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(7L);
        when(arca.solicitar(eq(CUIT), any()))
                .thenThrow(new ArcaException("sin conexión", true))
                .thenReturn(new ArcaCliente.Resultado(true, "75000000000009", LocalDate.of(2026, 12, 14), null));
        Venta v = venta(121, null);
        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));
        when(arca.consultar(anyLong(), anyInt(), anyInt(), anyLong())).thenReturn(null);

        Comprobante r = servicio.reintentar(c.getId());

        assertEquals(Comprobante.AUTORIZADO, r.getEstado());
        assertEquals(8, r.getNumero());
        assertEquals(2, r.getIntentos());
    }

    @Test
    void sinCertificadoQuedaPendienteSinLlamarAArca() {
        when(arca.configurado()).thenReturn(false);
        Venta v = venta(121, null);

        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));

        assertEquals(Comprobante.PENDIENTE, c.getEstado());
        assertTrue(c.getError().contains("certificado"));
        verify(arca, never()).solicitar(anyLong(), any());
    }

    @Test
    void unRechazadoSePuedeReintentar() {
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(0L);
        when(arca.solicitar(eq(CUIT), any()))
                .thenReturn(new ArcaCliente.Resultado(false, null, null, "punto de venta no habilitado"))
                .thenReturn(new ArcaCliente.Resultado(true, "75000000000010", LocalDate.of(2026, 12, 14), null));
        Venta v = venta(121, null);
        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));
        assertEquals(Comprobante.RECHAZADO, c.getEstado());

        assertEquals(Comprobante.AUTORIZADO, servicio.reintentar(c.getId()).getEstado());
    }

    @Test
    void laNotaDeCreditoReferenciaALaFactura() {
        when(arca.ultimoAutorizado(eq(CUIT), eq(2), anyInt())).thenReturn(41L, 3L);
        aprobar("75000000000011");
        Venta v = venta(121, null);
        Comprobante factura = servicio.facturar(v, servicio.receptorDe(v));

        Comprobante nc = servicio.notaCredito(factura);

        assertEquals(Fiscal.NOTA_CREDITO_B, nc.getTipo());
        assertEquals(Comprobante.AUTORIZADO, nc.getEstado());
        assertEquals(4, nc.getNumero());
        assertEquals(factura.getId(), nc.getAsociadoId());
        ArgumentCaptor<ArcaCliente.Solicitud> s = ArgumentCaptor.forClass(ArcaCliente.Solicitud.class);
        verify(arca, org.mockito.Mockito.times(2)).solicitar(eq(CUIT), s.capture());
        ArcaCliente.Asociado a = s.getAllValues().get(1).asociado();
        assertEquals(Fiscal.FACTURA_B, a.tipo());
        assertEquals(42, a.numero());
        assertEquals(CUIT, a.cuit());

        // La venta muestra las dos
        Venta conComprobantes = new Venta();
        conComprobantes.setId(9L);
        servicio.completar(List.of(conComprobantes));
        assertEquals(factura.getId(), conComprobantes.getComprobante().getId());
        assertEquals(nc.getId(), conComprobantes.getNotaCredito().getId());
    }

    @Test
    void unaFacturaEnElAireNoSeCancelaSinSaberSiArcaLaAutorizo() {
        when(arca.ultimoAutorizado(anyLong(), anyInt(), anyInt())).thenReturn(7L);
        when(arca.solicitar(eq(CUIT), any())).thenThrow(new ArcaException("sin conexión", true));
        Venta v = venta(121, null);
        Comprobante c = servicio.facturar(v, servicio.receptorDe(v));
        when(arca.consultar(anyLong(), anyInt(), anyInt(), anyLong())).thenThrow(new ArcaException("sin conexión", true));

        assertThrows(IllegalStateException.class, () -> servicio.cancelarOResolver(c));

        // Un pendiente que nunca llegó a ARCA sí se cancela
        when(arca.configurado()).thenReturn(false);
        Comprobante otro = servicio.facturar(venta(50, null), servicio.receptorDe(venta(50, null)));
        assertEquals(Comprobante.CANCELADO, servicio.cancelarOResolver(otro).getEstado());
    }
}
