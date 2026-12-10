package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.ConciliacionDAO;
import com.salazarignacio.pos.model.Conciliacion;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConciliacionServiceTest {

    private static final LocalDate AYER = LocalDate.of(2026, 12, 9);

    @Mock
    private ConciliacionDAO dao;

    @InjectMocks
    private ConciliacionService service;

    private static Conciliacion.Operacion venta(long id, String medio, double monto, String operacion) {
        return new Conciliacion.Operacion("VENTA", id, AYER.atTime(10, 0), "marta", monto, medio, operacion, null);
    }

    @Test
    void cobrarEnEfectivoYRegistrarComoDebitoAparecePorqueElPosnetDiceMenos() throws Exception {
        // La venta 2 se cobró en efectivo pero la cajera la marcó como débito: el posnet nunca la vio
        when(dao.operaciones(AYER)).thenReturn(List.of(
                venta(1, "DEBITO", 12000, "1234"),
                venta(2, "DEBITO", 8000, null),
                new Conciliacion.Operacion("COBRO_FIADO", 7, AYER.atTime(11, 0), "marta", 5000, "QR", null, "Juan")));
        when(dao.reales(AYER)).thenReturn(Map.of(
                "DEBITO", new ConciliacionDAO.Real(12000, "duena", LocalDateTime.now())));

        Conciliacion c = service.dia(AYER);
        Conciliacion.Medio debito = c.medios().stream().filter(m -> m.medio().equals("DEBITO")).findFirst().orElseThrow();
        assertThat(debito.sistema()).isEqualTo(20000);
        assertThat(debito.cantidad()).isEqualTo(2);
        assertThat(debito.real()).isEqualTo(12000);
        assertThat(debito.diferencia()).isEqualTo(-8000);
        assertThat(debito.sinOperacion()).isEqualTo(1);

        Conciliacion.Medio qr = c.medios().stream().filter(m -> m.medio().equals("QR")).findFirst().orElseThrow();
        assertThat(qr.sistema()).isEqualTo(5000);
        assertThat(qr.real()).isNull();
        assertThat(qr.diferencia()).isNull();
        // Los pagos de fiado no llevan número de operación: no cuentan como "sin número"
        assertThat(qr.sinOperacion()).isZero();
        assertThat(c.medios()).extracting(Conciliacion.Medio::medio).containsExactly("DEBITO", "CREDITO", "QR", "TRANSFERENCIA");
    }

    @Test
    void validaLoQueCargaElAdministrador() throws Exception {
        assertThatThrownBy(() -> service.guardar(AYER, "EFECTIVO", 100.0, "duena")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.guardar(AYER, "DEBITO", -1.0, "duena")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.guardar(service.hoy().plusDays(1), "DEBITO", 1.0, "duena"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(dao, never()).guardar(any(), anyString(), any(), anyString(), any());

        when(dao.operaciones(AYER)).thenReturn(List.of());
        when(dao.reales(AYER)).thenReturn(Map.of());
        service.guardar(AYER, "DEBITO", 1500.004, "duena");
        verify(dao).guardar(eq(AYER), eq("DEBITO"), eq(1500.0), eq("duena"), any());
        service.guardar(AYER, "QR", null, "duena");
        verify(dao).guardar(eq(AYER), eq("QR"), eq(null), eq("duena"), any());
    }

    @Test
    void elNumeroDeOperacionSeLimpia() {
        assertThat(VentaService.limpiarOperacion("   ")).isNull();
        assertThat(VentaService.limpiarOperacion("  00 12\t 34 ")).isEqualTo("00 12 34");
        assertThat(VentaService.limpiarOperacion("x".repeat(60))).hasSize(40);
    }
}
