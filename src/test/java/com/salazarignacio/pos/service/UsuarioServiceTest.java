package com.salazarignacio.pos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.UsuarioDAO;
import com.salazarignacio.pos.model.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class UsuarioServiceTest {

    private UsuarioDAO dao;
    private UsuarioService service;

    @BeforeEach
    void preparar() {
        dao = Mockito.mock(UsuarioDAO.class);
        service = new UsuarioService(dao, new BCryptPasswordEncoder(), "admin");
    }

    private static Usuario datos(String nombre, String contrasena, String rol) {
        Usuario u = new Usuario();
        u.setNombre(nombre);
        u.setContrasena(contrasena);
        u.setRol(rol);
        return u;
    }

    private static Usuario guardado(long id, String nombre, String rol, boolean activo) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre(nombre);
        u.setRol(rol);
        u.setActivo(activo);
        return u;
    }

    @Test
    void creaUnCajeroPorDefectoConLaContrasenaCifrada() throws Exception {
        Usuario u = service.crear(datos(" juan ", "clave-caja", null));
        assertEquals("juan", u.getNombre());
        assertEquals(Usuario.CAJERO, u.getRol());
        verify(dao).crear(any(), Mockito.argThat(hash -> hash.startsWith("$2")));
    }

    @Test
    void rechazaNombresInvalidosElDelAdminYContrasenasCortas() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> service.crear(datos("ju", "clave-caja", null)));
        assertThrows(IllegalArgumentException.class, () -> service.crear(datos("juan perez", "clave-caja", null)));
        assertThrows(IllegalArgumentException.class, () -> service.crear(datos("ADMIN", "clave-caja", null)));
        assertThrows(IllegalArgumentException.class, () -> service.crear(datos("juan", "123", null)));
        assertThrows(IllegalArgumentException.class, () -> service.crear(datos("juan", "clave-caja", "JEFE")));
        verify(dao, never()).crear(any(), anyString());
    }

    @Test
    void noPermiteNombresRepetidos() throws Exception {
        when(dao.leerPorNombre("juan")).thenReturn(new UsuarioDAO.ConHash(guardado(1, "juan", "CAJERO", true), "x"));
        assertThrows(IllegalArgumentException.class, () -> service.crear(datos("juan", "clave-caja", null)));
    }

    @Test
    void unAdministradorNoPuedeQuitarseElRolNiDesactivarse() throws Exception {
        when(dao.leer(2)).thenReturn(guardado(2, "maria", "ADMIN", true));
        Usuario bajarRol = new Usuario();
        bajarRol.setRol("CAJERO");
        Usuario desactivar = new Usuario();
        desactivar.setActivo(false);

        assertThrows(IllegalArgumentException.class, () -> service.actualizar(2, bajarRol, "maria"));
        assertThrows(IllegalArgumentException.class, () -> service.actualizar(2, desactivar, "maria"));
        // Otro administrador sí puede
        assertEquals(false, service.actualizar(2, desactivar, "admin").getActivo());
    }

    @Test
    void elRolSeLeeDeLaBaseYUnUsuarioInactivoNoTieneRol() throws Exception {
        when(dao.leerPorNombre("juan")).thenReturn(new UsuarioDAO.ConHash(guardado(1, "juan", "CAJERO", true), "x"));
        when(dao.leerPorNombre("pedro")).thenReturn(new UsuarioDAO.ConHash(guardado(3, "pedro", "CAJERO", false), "x"));

        assertEquals(Usuario.ADMIN, service.rolActual("admin"));
        assertEquals(Usuario.CAJERO, service.rolActual("juan"));
        assertNull(service.rolActual("pedro"));
        assertNull(service.rolActual("nadie"));
    }
}
