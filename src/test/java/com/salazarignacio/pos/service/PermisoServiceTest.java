package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.PermisoDAO;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.model.EstadoPermiso;
import com.salazarignacio.pos.model.Permiso;
import com.salazarignacio.pos.model.Usuario;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PermisoServiceTest {

    @Mock
    private PermisoDAO dao;

    @Mock
    private AutorizacionService autorizaciones;

    @Mock
    private UsuarioService usuarios;

    private PermisoService permisos;

    private final List<Permiso> enLaBase = new ArrayList<>();

    @BeforeEach
    void preparar() throws Exception {
        org.mockito.Mockito.lenient().when(dao.leerTodos()).thenReturn(enLaBase);
        permisos = new PermisoService(dao, autorizaciones, usuarios);
    }

    private static PermisoService.Requisito retiro(double monto) {
        return new PermisoService.Requisito(Accion.CAJA_RETIRO, monto, "retiro de $" + monto);
    }

    @Test
    void losValoresPorDefectoDejanAlCajeroComoAntes() {
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.VENTA_DESCUENTO, 5.0)).isEqualTo(EstadoPermiso.AUTORIZACION);
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.CAJA_RETIRO, 1.0)).isEqualTo(EstadoPermiso.AUTORIZACION);
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.VENTA_ANULAR, null)).isEqualTo(EstadoPermiso.AUTORIZACION);
        assertThat(permisos.permitido(Usuario.CAJERO, Accion.PRODUCTO_EDITAR)).isFalse();
        assertThat(permisos.permitido(Usuario.CAJERO, Accion.VENTAS_VER)).isFalse();
        assertThat(permisos.permitido(Usuario.CAJERO, Accion.PROVEEDOR_CREAR)).isTrue();
        assertThat(permisos.permitido(Usuario.ENCARGADO, Accion.PRODUCTO_EDITAR)).isTrue();
        assertThat(permisos.permitido(Usuario.ENCARGADO, Accion.PRODUCTO_BORRAR)).isFalse();
    }

    @Test
    void elAdministradorPuedeTodoYUnRolDesconocidoNada() {
        for (Accion a : Accion.values()) {
            assertThat(permisos.permitido(Usuario.ADMIN, a)).isTrue();
            assertThat(permisos.evaluar(null, a, null)).isEqualTo(EstadoPermiso.NO);
            assertThat(permisos.evaluar("OTRO", a, null)).isEqualTo(EstadoPermiso.NO);
        }
    }

    @Test
    void porEncimaDelTopeHaceFaltaAutorizacion() {
        enLaBase.add(new Permiso(Usuario.CAJERO, "CAJA_RETIRO", "PERMITIDO", 20000.0));
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.CAJA_RETIRO, 20000.0)).isEqualTo(EstadoPermiso.PERMITIDO);
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.CAJA_RETIRO, 20000.5)).isEqualTo(EstadoPermiso.AUTORIZACION);
        // Tope en blanco = sin límite
        assertThat(permisos.evaluar(Usuario.ENCARGADO, Accion.CAJA_RETIRO, 1e9)).isEqualTo(EstadoPermiso.PERMITIDO);
    }

    @Test
    void sinNecesidadDeAutorizacionNoSeUsaNinguna() {
        assertThat(permisos.exigir(Usuario.ENCARGADO, null, retiro(5000))).isNull();
        verify(autorizaciones, never()).usar(any(), any(), any());
    }

    @Test
    void loQueNoEstaPermitidoNoSePuedeNiConAutorizacion() {
        enLaBase.add(new Permiso(Usuario.CAJERO, "CAJA_RETIRO", "NO", null));
        assertThatThrownBy(() -> permisos.exigir(Usuario.CAJERO, "firma", retiro(100)))
                .isInstanceOf(SinPermisoException.class)
                .hasMessageContaining("retirar efectivo");
        verify(autorizaciones, never()).usar(any(), any(), any());
    }

    @Test
    void elMotivoListaSoloLoQueNecesitaAutorizacion() {
        when(autorizaciones.usar(eq("firma"), anyString(), any())).thenReturn("duena");
        String quien = permisos.exigir(Usuario.ENCARGADO, "firma", List.of(
                PermisoService.Requisito.de(Accion.VENTA_FUERA_CATALOGO, "Pan casero no está en el catálogo"),
                PermisoService.Requisito.de(Accion.FIADO_SOBRE_LIMITE, "Marta quedaría debiendo $9000")));
        assertThat(quien).isEqualTo("duena");
        ArgumentCaptor<String> motivo = ArgumentCaptor.forClass(String.class);
        verify(autorizaciones).usar(eq("firma"), motivo.capture(), any());
        assertThat(motivo.getValue()).contains("Marta quedaría debiendo").doesNotContain("Pan casero");
    }

    @SuppressWarnings("unchecked")
    private Predicate<String> quienPuedeAutorizar(String rol, PermisoService.Requisito... requisitos) {
        when(autorizaciones.usar(any(), anyString(), any())).thenReturn("x");
        permisos.exigir(rol, "firma", List.of(requisitos));
        ArgumentCaptor<Predicate<String>> puede = ArgumentCaptor.forClass(Predicate.class);
        verify(autorizaciones).usar(any(), anyString(), puede.capture());
        return puede.getValue();
    }

    @Test
    void unEncargadoAutorizaSoloLoQueElPuedeHacerYDentroDeSuTope() {
        when(usuarios.rolActual("duena")).thenReturn(Usuario.ADMIN);
        when(usuarios.rolActual("marta")).thenReturn(Usuario.ENCARGADO);
        org.mockito.Mockito.lenient().when(usuarios.rolActual("juan")).thenReturn(Usuario.CAJERO);
        enLaBase.add(new Permiso(Usuario.ENCARGADO, "CAJA_RETIRO", "PERMITIDO", 50000.0));

        Predicate<String> puede = quienPuedeAutorizar(Usuario.CAJERO, retiro(30000));
        assertThat(puede.test("duena")).isTrue();
        assertThat(puede.test("marta")).isTrue();
        assertThat(puede.test("juan")).isFalse();
        assertThat(puede.test("desconocido")).isFalse();

        // Fuera de su tope, solo el administrador
        assertThat(permisos.puedeAutorizar("marta", List.of(retiro(80000)))).isFalse();
        assertThat(permisos.puedeAutorizar("duena", List.of(retiro(80000)))).isTrue();
        // El encargado tiene "con autorización" para fiar sobre el límite: no lo puede autorizar
        assertThat(permisos.puedeAutorizar("marta",
                List.of(PermisoService.Requisito.de(Accion.FIADO_SOBRE_LIMITE, "x")))).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void guardarValidaYRecargaLosPermisos() throws Exception {
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.CAJA_RETIRO, 10000.0)).isEqualTo(EstadoPermiso.AUTORIZACION);
        Permiso retiro = new Permiso(Usuario.CAJERO, "CAJA_RETIRO", "PERMITIDO", 20000.0);
        // Lo que va a quedar en la base al guardar
        enLaBase.add(retiro);
        permisos.guardar(List.of(retiro), "duena");
        ArgumentCaptor<List<Permiso>> guardados = ArgumentCaptor.forClass(List.class);
        verify(dao).guardar(guardados.capture());
        assertThat(guardados.getValue().get(0).getModificadoPor()).isEqualTo("duena");
        // Después de guardar se relee de la base: el cambio vale al instante
        assertThat(permisos.evaluar(Usuario.CAJERO, Accion.CAJA_RETIRO, 10000.0)).isEqualTo(EstadoPermiso.PERMITIDO);
    }

    @Test
    void guardarRechazaLoQueNoTieneSentido() {
        assertThatThrownBy(() -> permisos.guardar(List.of(new Permiso(Usuario.ADMIN, "CAJA_RETIRO", "NO", null)), "duena"))
                .hasMessageContaining("Rol inválido");
        assertThatThrownBy(() -> permisos.guardar(List.of(new Permiso(Usuario.CAJERO, "BORRAR_TODO", "NO", null)), "duena"))
                .hasMessageContaining("Acción desconocida");
        // Una pantalla o tarea de oficina no va "con autorización"
        assertThatThrownBy(() -> permisos.guardar(
                List.of(new Permiso(Usuario.CAJERO, "PRODUCTO_EDITAR", "AUTORIZACION", null)), "duena"))
                .hasMessageContaining("no se puede hacer con autorización");
        assertThatThrownBy(() -> permisos.guardar(
                List.of(new Permiso(Usuario.CAJERO, "VENTA_DESCUENTO", "PERMITIDO", 150.0)), "duena"))
                .hasMessageContaining("100 %");
        assertThatThrownBy(() -> permisos.guardar(
                List.of(new Permiso(Usuario.CAJERO, "CAJA_RETIRO", "PERMITIDO", -1.0)), "duena"))
                .hasMessageContaining("negativo");
    }

    @Test
    void losPermisosDeUnRolSonParaLaApp() {
        Map<String, Map<String, Object>> cajero = permisos.deRol(Usuario.CAJERO);
        assertThat(cajero).hasSize(Accion.values().length);
        assertThat(cajero.get("CAJA_RETIRO")).containsEntry("estado", "AUTORIZACION");
        assertThat(permisos.deRol(Usuario.ADMIN).get("PRODUCTO_BORRAR")).containsEntry("estado", "PERMITIDO");
    }
}
