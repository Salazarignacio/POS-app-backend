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

    @InjectMocks
    private TurnoService service;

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
        assertThatThrownBy(() -> service.registrarMovimiento("juan", mov("retiro", 100)))
                .isInstanceOf(CajaCerradaException.class);
    }

    @Test
    void unMovimientoTieneQueSerRetiroOIngreso() {
        assertThatThrownBy(() -> service.registrarMovimiento("juan", mov("PRESTAMO", 100)))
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
}
