package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.CajaMovimiento;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TurnoServiceTest {

    @Mock
    private TurnoDAO dao;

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

    private TurnoService service;

    @org.junit.jupiter.api.BeforeEach
    void crearServicio() {
        service = new TurnoService(dao, permisos());
    }

    private static CajaMovimiento mov(String tipo, double monto) {
        CajaMovimiento m = new CajaMovimiento();
        m.setTipo(tipo);
        m.setMonto(monto);
        return m;
    }

    private static Turno turnoConMovimientos() {
        Turno t = new Turno();
        t.setId(1L);
        t.setMontoInicial(10000.0);
        t.getVentasPorMedio().put(MedioPago.EFECTIVO, 25000.0);
        t.getCantidadPorMedio().put(MedioPago.EFECTIVO, 10);
        t.getVentasPorMedio().put(MedioPago.DEBITO, 18000.5);
        t.getCantidadPorMedio().put(MedioPago.DEBITO, 4);
        t.getVentasPorMedio().put(MedioPago.FIADO, 3000.0);
        t.getCantidadPorMedio().put(MedioPago.FIADO, 1);
        t.getCobrosFiadoPorMedio().put(MedioPago.EFECTIVO, 2000.0);
        t.getCobrosFiadoPorMedio().put(MedioPago.TRANSFERENCIA, 5000.0);
        t.getMovimientos().add(mov(CajaMovimiento.RETIRO, 8000));
        t.getMovimientos().add(mov(CajaMovimiento.INGRESO, 1000));
        return t;
    }

    @Test
    void elEfectivoEsperadoSoloCuentaLoQueEntraOSaleDelCajon() {
        Turno t = TurnoService.completar(turnoConMovimientos());

        // 10000 inicial + 25000 ventas efectivo + 2000 cobro fiado efectivo + 1000 ingreso - 8000 retiro
        assertThat(t.getEfectivoEsperado()).isEqualTo(30000.0);
        // Lo fiado no es plata cobrada
        assertThat(t.getTotalVentas()).isEqualTo(43000.5);
        assertThat(t.getCantidadVentas()).isEqualTo(15);
        assertThat(t.getRetiros()).isEqualTo(8000.0);
        assertThat(t.getIngresos()).isEqualTo(1000.0);
        assertThat(t.getDiferencia()).isNull();
    }

    @Test
    void laDiferenciaEsContadoMenosEsperado() {
        Turno t = turnoConMovimientos();
        t.setMontoContado(29500.0);
        assertThat(TurnoService.completar(t).getDiferencia()).isEqualTo(-500.0);
    }

    @Test
    void noSePuedenAbrirDosCajasALaVez() throws Exception {
        when(dao.abiertoDe("juan")).thenReturn(new Turno());
        assertThatThrownBy(() -> service.abrir("juan", 5000.0)).isInstanceOf(IllegalArgumentException.class);
        verify(dao, never()).abrir(any());
    }

    @Test
    void abrirPideUnMontoInicialValido() throws Exception {
        assertThatThrownBy(() -> service.abrir("juan", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.abrir("juan", -1.0)).isInstanceOf(IllegalArgumentException.class);
        verify(dao, never()).abrir(any());
    }

    @Test
    void unRetiroSinCajaAbiertaSeRechaza() throws Exception {
        when(dao.abiertoDe("juan")).thenReturn(null);
        assertThatThrownBy(() -> service.registrarMovimiento("juan", mov("retiro", 100), "ADMIN"))
                .isInstanceOf(CajaCerradaException.class);
    }

    @Test
    void unMovimientoTieneQueSerRetiroOIngreso() {
        assertThatThrownBy(() -> service.registrarMovimiento("juan", mov("PRESTAMO", 100), "ADMIN"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void noSeCierraDosVecesLaMismaCaja() throws Exception {
        Turno t = new Turno();
        t.setId(4L);
        when(dao.leer(4L)).thenReturn(t);
        when(dao.cerrar(anyLong(), any(), anyDouble(), any(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.cerrar(4L, 1000.0, null, "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ya estaba cerrada");
    }

    @Test
    void unCajeroNoRetiraSinAutorizacion() throws Exception {
        when(autorizacionService.usar(any(), any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> service.registrarMovimiento("juan", mov("RETIRO", 100), "CAJERO"))
                .isInstanceOf(AutorizacionRequeridaException.class);
        verify(dao, never()).agregarMovimiento(any());
    }

    @Test
    void unCajeroIngresaSinAutorizacion() throws Exception {
        Turno t = new Turno();
        t.setId(2L);
        when(dao.abiertoDe("juan")).thenReturn(t);
        when(dao.leer(2L)).thenReturn(t);
        service.registrarMovimiento("juan", mov("INGRESO", 100), "CAJERO");
        verify(autorizacionService, never()).usar(any(), any(), any());
        verify(dao).agregarMovimiento(any());
    }

    @Test
    void elCierreCiegoNoMuestraLoEsperado() {
        Turno t = TurnoService.completar(turnoConMovimientos()).ciego();
        assertThat(t.isCiego()).isTrue();
        assertThat(t.getEfectivoEsperado()).isNull();
        assertThat(t.getVentasPorMedio()).isNull();
        assertThat(t.getTotalVentas()).isNull();
        assertThat(t.getDiferencia()).isNull();
    }
}
