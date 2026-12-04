package com.salazarignacio.pos.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class FiscalTest {

    @Test
    void unResponsableInscriptoHaceFacturaAaInscriptosYMonotributistasYBalResto() {
        String ri = Fiscal.RESPONSABLE_INSCRIPTO;
        assertEquals(Fiscal.FACTURA_A, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_RESPONSABLE_INSCRIPTO));
        assertEquals(Fiscal.FACTURA_A, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_MONOTRIBUTO));
        assertEquals(Fiscal.FACTURA_A, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_MONOTRIBUTO_SOCIAL));
        assertEquals(Fiscal.FACTURA_A, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_MONOTRIBUTO_PROMOVIDO));
        assertEquals(Fiscal.FACTURA_B, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_CONSUMIDOR_FINAL));
        assertEquals(Fiscal.FACTURA_B, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_EXENTO));
        assertEquals(Fiscal.FACTURA_B, Fiscal.tipoFactura(ri, Fiscal.RECEPTOR_NO_ALCANZADO));
    }

    @Test
    void unMonotributistaSiempreHaceFacturaC() {
        for (int condicion : Fiscal.CONDICIONES_RECEPTOR.keySet()) {
            assertEquals(Fiscal.FACTURA_C, Fiscal.tipoFactura(Fiscal.MONOTRIBUTO, condicion));
        }
        assertThrows(IllegalArgumentException.class, () -> Fiscal.tipoFactura(null, Fiscal.RECEPTOR_CONSUMIDOR_FINAL));
    }

    @Test
    void cadaFacturaTieneSuNotaDeCredito() {
        assertEquals(Fiscal.NOTA_CREDITO_A, Fiscal.notaCreditoDe(Fiscal.FACTURA_A));
        assertEquals(Fiscal.NOTA_CREDITO_B, Fiscal.notaCreditoDe(Fiscal.FACTURA_B));
        assertEquals(Fiscal.NOTA_CREDITO_C, Fiscal.notaCreditoDe(Fiscal.FACTURA_C));
        assertEquals("Nota de crédito B", Fiscal.nombre(Fiscal.NOTA_CREDITO_B));
        assertEquals("Factura C", Fiscal.nombre(Fiscal.FACTURA_C));
        assertFalse(Fiscal.discriminaIva(Fiscal.FACTURA_C));
        assertTrue(Fiscal.discriminaIva(Fiscal.FACTURA_B));
    }

    @Test
    void validaElDigitoVerificadorDelCuit() {
        assertTrue(Fiscal.cuitValido("20409378472"));
        assertTrue(Fiscal.cuitValido("30712345671"));
        assertTrue(Fiscal.cuitValido("27350000009"));
        assertFalse(Fiscal.cuitValido("20409378473"));
        assertFalse(Fiscal.cuitValido("2040937847"));
        assertFalse(Fiscal.cuitValido("20-40937847-2"));
        assertFalse(Fiscal.cuitValido(null));
        assertEquals("20409378472", Fiscal.soloDigitos("20-40937847-2"));
    }

    @Test
    void conoceLasAlicuotasDeArca() {
        assertEquals(5, Fiscal.codigoAlicuota(21));
        assertEquals(4, Fiscal.codigoAlicuota(10.5));
        assertEquals(6, Fiscal.codigoAlicuota(27));
        assertEquals(3, Fiscal.codigoAlicuota(0));
        assertTrue(Fiscal.alicuotaValida(21.0));
        assertTrue(Fiscal.alicuotaValida(10.50));
        assertFalse(Fiscal.alicuotaValida(19.0));
        assertFalse(Fiscal.alicuotaValida(null));
    }

    @Test
    void separaNetoEIvaDeUnPrecioConIvaIncluido() {
        Fiscal.Importes i = Fiscal.desglosar(List.of(new Fiscal.Renglon(121, 21)), 121, true);
        assertEquals(121, i.total());
        assertEquals(100, i.neto());
        assertEquals(21, i.iva());
        assertEquals(List.of(new Fiscal.AlicuotaIva(5, 21, 100, 21)), i.alicuotas());
    }

    @Test
    void repartiendoElDescuentoEntreAlicuotasLaSumaDaExactoElTotal() {
        // 1210 al 21 % + 221 al 10,5 % con $31 de descuento
        List<Fiscal.Renglon> r = List.of(new Fiscal.Renglon(1000, 21), new Fiscal.Renglon(210, 21), new Fiscal.Renglon(221, 10.5));
        Fiscal.Importes i = Fiscal.desglosar(r, 1400, true);
        assertEquals(1400, i.total());
        assertEquals(2, i.alicuotas().size());
        double suma = 0;
        for (Fiscal.AlicuotaIva a : i.alicuotas()) {
            suma += a.base() + a.importe();
            // El IVA de cada alícuota es su base por la tasa (al centavo)
            assertEquals(a.base() * a.porcentaje() / 100, a.importe(), 0.011);
        }
        assertEquals(1400, Math.round(suma * 100) / 100.0);
        assertEquals(i.total(), Math.round((i.neto() + i.iva()) * 100) / 100.0);
    }

    @Test
    void centavosRarosNoDescuadranElTotal() {
        Fiscal.Importes i = Fiscal.desglosar(List.of(new Fiscal.Renglon(33.33, 21), new Fiscal.Renglon(66.67, 10.5),
                new Fiscal.Renglon(0.01, 0)), 99.99, true);
        assertEquals(99.99, Math.round((i.neto() + i.iva()) * 100) / 100.0);
    }

    @Test
    void enUnaFacturaCTodoEsNeto() {
        Fiscal.Importes i = Fiscal.desglosar(List.of(new Fiscal.Renglon(121, 21)), 100, false);
        assertEquals(100, i.total());
        assertEquals(100, i.neto());
        assertEquals(0, i.iva());
        assertTrue(i.alicuotas().isEmpty());
    }

    @Test
    void sinRenglonesVaTodoAl21() {
        Fiscal.Importes i = Fiscal.desglosar(List.of(), 121, true);
        assertEquals(100, i.neto());
    }
}
