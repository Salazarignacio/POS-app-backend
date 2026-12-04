package com.salazarignacio.pos.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ComprobanteTest {

    @Test
    void lasObservacionesDeArcaSeImprimenSinElCodigo() {
        Comprobante c = new Comprobante();
        c.setEstado(Comprobante.AUTORIZADO);
        c.setError("10217: El credito fiscal discriminado solo podra ser computado a efectos del Procedimiento; 10063: Otra leyenda");
        assertEquals(List.of("El credito fiscal discriminado solo podra ser computado a efectos del Procedimiento", "Otra leyenda"),
                c.getLeyendas());
    }

    @Test
    void elMotivoDeUnRechazoNoEsUnaLeyenda() {
        Comprobante c = new Comprobante();
        c.setEstado(Comprobante.RECHAZADO);
        c.setError("10016: número repetido");
        assertTrue(c.getLeyendas().isEmpty());
        c.setEstado(Comprobante.AUTORIZADO);
        c.setError(null);
        assertTrue(c.getLeyendas().isEmpty());
    }
}
