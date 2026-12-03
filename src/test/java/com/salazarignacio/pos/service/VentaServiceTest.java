package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

        Venta guardada = ventaService.registrar(v);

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
        assertThat(ventaService.registrar(negativo).getTotal()).isEqualTo(1000.0);

        Venta excesivo = venta(item("Pan", 1000, 1));
        excesivo.setDescuento(5000.0);
        Venta guardada = ventaService.registrar(excesivo);
        assertThat(guardada.getDescuento()).isEqualTo(1000.0);
        assertThat(guardada.getTotal()).isZero();
    }

    @Test
    void laFechaEsLaHoraDeArgentina() throws Exception {
        Venta guardada = ventaService.registrar(venta(item("Pan", 1000, 1)));

        LocalDateTime ahoraArgentina = LocalDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires"));
        assertThat(ChronoUnit.SECONDS.between(guardada.getFecha(), ahoraArgentina)).isBetween(0L, 5L);
        assertThat(guardada.getFecha().getNano()).isZero();
    }

    @Test
    void rechazaUnaVentaSinProductos() throws Exception {
        assertThatThrownBy(() -> ventaService.registrar(venta()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no tiene productos");
        assertThatThrownBy(() -> ventaService.registrar(null)).isInstanceOf(IllegalArgumentException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void rechazaCantidadesYPreciosInvalidos() throws Exception {
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", 1000, 0))))
                .hasMessageContaining("Cantidad inválida para Pan");
        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", -1, 1))))
                .hasMessageContaining("Precio inválido para Pan");
        assertThatThrownBy(() -> ventaService.registrar(venta(item(" ", 1000, 1))))
                .hasMessageContaining("sin nombre");
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void unaVentaFiadaNecesitaUnClienteExistente() throws Exception {
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(7L);
        when(clienteDAO.leer(7L)).thenReturn(null);

        assertThatThrownBy(() -> ventaService.registrar(fiada))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no existe");
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void registraUnaVentaFiadaSiElClienteExiste() throws Exception {
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(7L);
        when(clienteDAO.leer(7L)).thenReturn(new Cliente());

        ventaService.registrar(fiada);

        verify(ventaDAO).crear(fiada);
    }

    @Test
    void unErrorDeLaBaseSeInformaComoErrorDelServidor() throws Exception {
        doThrow(new SQLException("se cayó la conexión")).when(ventaDAO).crear(any());

        assertThatThrownBy(() -> ventaService.registrar(venta(item("Pan", 1000, 1))))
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
        Venta v = ventaService.registrar(venta(item("Pan", 1000, 1)));
        assertThat(v.getTurnoId()).isEqualTo(7L);
        assertThat(v.getMedioPago()).isEqualTo(MedioPago.EFECTIVO);
    }

    @Test
    void respetaElMedioElegidoYUnaVentaFiadaEsSiempreFiado() throws Exception {
        Venta conDebito = venta(item("Pan", 1000, 1));
        conDebito.setMedioPago("debito");
        assertThat(ventaService.registrar(conDebito).getMedioPago()).isEqualTo(MedioPago.DEBITO);

        when(clienteDAO.leer(3L)).thenReturn(new Cliente());
        Venta fiada = venta(item("Pan", 1000, 1));
        fiada.setClienteId(3L);
        fiada.setMedioPago("EFECTIVO");
        assertThat(ventaService.registrar(fiada).getMedioPago()).isEqualTo(MedioPago.FIADO);
    }

    @Test
    void rechazaUnMedioDePagoInventado() throws Exception {
        Venta v = venta(item("Pan", 1000, 1));
        v.setMedioPago("CHEQUE");
        assertThatThrownBy(() -> ventaService.registrar(v)).isInstanceOf(IllegalArgumentException.class);
        verify(ventaDAO, never()).crear(any());
    }

    @Test
    void sinCajaAbiertaNoSePuedeVender() throws Exception {
        Venta v = venta(item("Pan", 1000, 1));
        v.setUsuario("pedro");
        assertThatThrownBy(() -> ventaService.registrar(v)).isInstanceOf(CajaCerradaException.class);
        verify(ventaDAO, never()).crear(any());
    }
}
