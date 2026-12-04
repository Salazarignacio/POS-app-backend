package com.salazarignacio.pos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.salazarignacio.pos.dao.NegocioDAO;
import com.salazarignacio.pos.model.Negocio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NegocioServiceTest {

    @Mock
    private NegocioDAO negocioDAO;

    @InjectMocks
    private NegocioService negocioService;

    @Test
    void guardaSinEspaciosDeMasYDejaVaciosComoNull() throws Exception {
        Negocio guardado = negocioService.guardar(new Negocio("  Almacén   Rosa ", "   ", " 11 2345-6789 "));

        assertEquals("Almacén Rosa", guardado.getNombre());
        assertNull(guardado.getDireccion());
        assertEquals("11 2345-6789", guardado.getTelefono());
        verify(negocioDAO).guardar(guardado);
    }

    @Test
    void elNombreEsObligatorio() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> negocioService.guardar(new Negocio("   ", "Calle 1", null)));
        assertThrows(IllegalArgumentException.class, () -> negocioService.guardar(new Negocio(null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> negocioService.guardar(null));
        verify(negocioDAO, never()).guardar(any());
    }

    @Test
    void rechazaTextosDemasiadoLargos() throws Exception {
        String largo = "a".repeat(NegocioService.MAX_NOMBRE + 1);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> negocioService.guardar(new Negocio(largo, null, null)));
        assertEquals("El nombre puede tener hasta 80 caracteres", e.getMessage());
        verify(negocioDAO, never()).guardar(any());
    }
}
