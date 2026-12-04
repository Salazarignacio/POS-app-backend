package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salazarignacio.pos.model.StockCarga;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class StockServiceTest {

    private static StockCarga carga(Object... pares) {
        StockCarga c = new StockCarga();
        for (int i = 0; i < pares.length; i += 2) {
            StockCarga.Renglon r = new StockCarga.Renglon();
            r.setProductoId((Long) pares[i]);
            r.setCantidad(pares[i + 1] == null ? null : ((Number) pares[i + 1]).doubleValue());
            c.getItems().add(r);
        }
        return c;
    }

    @Test
    void unProductoRepetidoSeSuma() {
        // En un conteo el mismo producto puede estar en dos estantes
        StockCarga limpia = StockService.validar(carga(1L, 5, 2L, 3, 1L, 4), "se contó", false);
        assertThat(limpia.getItems()).hasSize(2);
        assertThat(limpia.getItems().get(0).getProductoId()).isEqualTo(1L);
        assertThat(limpia.getItems().get(0).getCantidad()).isEqualTo(9.0);
    }

    @Test
    void losKilosSeSumanHastaElGramo() {
        // Queso contado en dos hormas: 1,2345 kg + 0,8 kg
        StockCarga limpia = StockService.validar(carga(1L, 1.2345, 1L, 0.8), "se contó", false);
        assertThat(limpia.getItems()).hasSize(1);
        assertThat(limpia.getItems().get(0).getCantidad()).isEqualTo(2.035);
    }

    @Test
    void enUnConteoCeroEsValidoPeroEnUnaEntradaNo() {
        assertThat(StockService.validar(carga(1L, 0), "se contó", false).getItems()).hasSize(1);
        assertThatThrownBy(() -> StockService.validar(carga(1L, 0), "llegó", true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rechazaCargasInvalidas() {
        assertThatThrownBy(() -> StockService.validar(null, "llegó", true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StockService.validar(carga(), "llegó", true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StockService.validar(carga(1L, -3), "se contó", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StockService.validar(carga(null, 3), "llegó", true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StockService.validar(carga(1L, null), "llegó", true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rechazaUnTipoDeMovimientoDesconocido() {
        StockService service = new StockService(null);
        LocalDate hoy = LocalDate.of(2026, 12, 3);
        assertThatThrownBy(() -> service.movimientos(hoy, hoy, null, "ROBO"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.movimientos(hoy, hoy.minusDays(1), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
