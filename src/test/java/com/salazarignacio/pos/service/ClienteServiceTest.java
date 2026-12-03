package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.ClienteDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.Cliente;
import com.salazarignacio.pos.model.Movimiento;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClienteServiceTest {

    @Mock
    private ClienteDAO clienteDAO;

    @Mock
    private VentaService ventaService;

    @Mock
    private TurnoDAO turnoDAO;

    @Mock
    private AutorizacionService autorizacionService;

    @InjectMocks
    private ClienteService service;

    private static Cliente cliente(String nombre, Double limite, String autorizacion) {
        Cliente c = new Cliente();
        c.setNombre(nombre);
        c.setLimite(limite);
        c.setAutorizacion(autorizacion);
        // El DAO simulado no asigna id como el real
        c.setId(3L);
        return c;
    }

    @Test
    void unCajeroNoCreaClientesSinAutorizacion() throws Exception {
        when(autorizacionService.validar(any(), any())).thenThrow(new AutorizacionRequeridaException("x"));
        assertThatThrownBy(() -> service.crear(cliente("Marta", null, null), "juan", false))
                .isInstanceOf(AutorizacionRequeridaException.class);
        verify(clienteDAO, never()).crear(any(), any());
    }

    @Test
    void conAutorizacionQuedaQuienLoCreoYQuienAutorizoPeroSinLimitePropio() throws Exception {
        when(autorizacionService.validar(eq("firma"), any())).thenReturn("duena");
        Cliente c = cliente("Marta", 999999.0, "firma");
        service.crear(c, "juan", false);
        assertThat(c.getCreadoPor()).isEqualTo("juan");
        assertThat(c.getAutorizadoPor()).isEqualTo("duena");
        // El límite lo fija un administrador, no el cajero
        assertThat(c.getLimite()).isNull();
        verify(clienteDAO).crear(eq(c), any());
    }

    @Test
    void unAdministradorCreaClientesConLimite() throws Exception {
        Cliente c = cliente("Marta", 20000.0, null);
        service.crear(c, "duena", true);
        assertThat(c.getAutorizadoPor()).isNull();
        assertThat(c.getLimite()).isEqualTo(20000.0);
        verify(autorizacionService, never()).validar(any(), any());
    }

    @Test
    void elLimiteNoPuedeSerNegativo() {
        assertThatThrownBy(() -> service.crear(cliente("Marta", -1.0, null), "duena", true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void elPagoQuedaANombreDeQuienLoCobro() throws Exception {
        Cliente marta = cliente("Marta", null, null);
        when(clienteDAO.leer(3L)).thenReturn(marta);
        Movimiento pago = new Movimiento();
        pago.setMonto(1000.0);
        pago.setMedioPago("TRANSFERENCIA");
        service.registrarPago(3L, pago, "juan");
        ArgumentCaptor<Movimiento> guardado = ArgumentCaptor.forClass(Movimiento.class);
        verify(clienteDAO).registrarMovimiento(guardado.capture());
        assertThat(guardado.getValue().getUsuario()).isEqualTo("juan");
        assertThat(guardado.getValue().getMedioPago()).isEqualTo("TRANSFERENCIA");
    }
}
