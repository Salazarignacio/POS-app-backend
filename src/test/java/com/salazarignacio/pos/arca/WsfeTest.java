package com.salazarignacio.pos.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

class WsfeTest {

    private static final TicketAcceso TA = new TicketAcceso("tok<en", "si&gn", OffsetDateTime.now().plusHours(1));

    private static String respuesta(String cuerpo) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soap:Body>" + cuerpo + "</soap:Body></soap:Envelope>";
    }

    @Test
    void armaElPedidoDeCaeEnElOrdenDelWsdl() {
        ArcaCliente.Solicitud s = new ArcaCliente.Solicitud(3, Fiscal.NOTA_CREDITO_B, 15, LocalDate.of(2026, 12, 4),
                Fiscal.DOC_SIN_IDENTIFICAR, 0, Fiscal.RECEPTOR_CONSUMIDOR_FINAL, 121, 100, 21,
                List.of(new Fiscal.AlicuotaIva(5, 21, 100, 21)),
                new ArcaCliente.Asociado(Fiscal.FACTURA_B, 3, 14, 20409378472L, LocalDate.of(2026, 12, 1)));
        String xml = Wsfe.solicitar(TA, 20409378472L, s);

        Document doc = Soap.leer(xml); // es XML válido (el token se escapó)
        assertEquals("tok<en", Soap.texto(doc, "Token"));
        assertEquals("si&gn", Soap.texto(doc, "Sign"));
        assertEquals("20409378472", Soap.texto(doc, "Cuit"));
        assertEquals("8", Soap.texto(Soap.elemento(doc, "FeCabReq"), "CbteTipo"));
        assertEquals("20261204", Soap.texto(Soap.elemento(doc, "FECAEDetRequest"), "CbteFch"));
        assertEquals("121.00", Soap.texto(doc, "ImpTotal"));
        assertEquals("100.00", Soap.texto(doc, "ImpNeto"));
        assertEquals("21.00", Soap.texto(doc, "ImpIVA"));
        assertEquals("5", Soap.texto(doc, "CondicionIVAReceptorId"));
        assertEquals("14", Soap.texto(Soap.elemento(doc, "CbteAsoc"), "Nro"));
        assertEquals("20261201", Soap.texto(Soap.elemento(doc, "CbteAsoc"), "CbteFch"));
        assertEquals("100.00", Soap.texto(Soap.elemento(doc, "AlicIva"), "BaseImp"));

        // Orden del detalle según el WSDL
        int[] posiciones = {xml.indexOf("<ar:Concepto>"), xml.indexOf("<ar:DocTipo>"), xml.indexOf("<ar:CbteFch>"),
            xml.indexOf("<ar:ImpTotal>"), xml.indexOf("<ar:ImpIVA>"), xml.indexOf("<ar:MonId>"),
            xml.indexOf("<ar:MonCotiz>"), xml.indexOf("<ar:CondicionIVAReceptorId>"), xml.indexOf("<ar:CbtesAsoc>"),
            xml.indexOf("<ar:Iva>")};
        for (int i = 1; i < posiciones.length; i++) {
            assertTrue(posiciones[i - 1] >= 0 && posiciones[i - 1] < posiciones[i], "orden en la posición " + i);
        }
    }

    @Test
    void unaFacturaCNoMandaIva() {
        ArcaCliente.Solicitud s = new ArcaCliente.Solicitud(1, Fiscal.FACTURA_C, 1, LocalDate.of(2026, 12, 4),
                Fiscal.DOC_SIN_IDENTIFICAR, 0, Fiscal.RECEPTOR_CONSUMIDOR_FINAL, 100, 100, 0, List.of(), null);
        String xml = Wsfe.solicitar(TA, 20409378472L, s);
        assertFalse(xml.contains("<ar:Iva>"));
        assertFalse(xml.contains("CbtesAsoc"));
    }

    @Test
    void leeUnCaeAprobado() {
        Document doc = Soap.leer(respuesta("<FECAESolicitarResponse xmlns=\"http://ar.gov.afip.dif.FEV1/\"><FECAESolicitarResult>"
                + "<FeCabResp><Resultado>A</Resultado></FeCabResp><FeDetResp><FECAEDetResponse><Resultado>A</Resultado>"
                + "<CAE>75123456789012</CAE><CAEFchVto>20261214</CAEFchVto></FECAEDetResponse></FeDetResp>"
                + "</FECAESolicitarResult></FECAESolicitarResponse>"));
        ArcaCliente.Resultado r = Wsfe.leerSolicitud(doc);
        assertTrue(r.aprobado());
        assertEquals("75123456789012", r.cae());
        assertEquals(LocalDate.of(2026, 12, 14), r.vencimiento());
        assertNull(r.mensajes());
    }

    @Test
    void leeUnRechazoConSusObservaciones() {
        Document doc = Soap.leer(respuesta("<FECAESolicitarResponse xmlns=\"http://ar.gov.afip.dif.FEV1/\"><FECAESolicitarResult>"
                + "<FeCabResp><Resultado>R</Resultado></FeCabResp><FeDetResp><FECAEDetResponse><Resultado>R</Resultado>"
                + "<Observaciones><Obs><Code>10242</Code><Msg>Falta la condicion frente al IVA</Msg></Obs></Observaciones>"
                + "</FECAEDetResponse></FeDetResp></FECAESolicitarResult></FECAESolicitarResponse>"));
        ArcaCliente.Resultado r = Wsfe.leerSolicitud(doc);
        assertFalse(r.aprobado());
        assertEquals("10242: Falta la condicion frente al IVA", r.mensajes());
    }

    @Test
    void leeElUltimoNumeroYLosErrores() {
        assertEquals(41, Wsfe.leerUltimo(Soap.leer(respuesta("<FECompUltimoAutorizadoResponse><FECompUltimoAutorizadoResult>"
                + "<PtoVta>1</PtoVta><CbteTipo>6</CbteTipo><CbteNro>41</CbteNro></FECompUltimoAutorizadoResult>"
                + "</FECompUltimoAutorizadoResponse>"))));
        ArcaException e = assertThrows(ArcaException.class, () -> Wsfe.leerUltimo(Soap.leer(respuesta(
                "<FECompUltimoAutorizadoResponse><FECompUltimoAutorizadoResult><Errors><Err><Code>600</Code>"
                        + "<Msg>No autorizado</Msg></Err></Errors></FECompUltimoAutorizadoResult></FECompUltimoAutorizadoResponse>"))));
        assertFalse(e.esDeConexion());
        assertTrue(e.getMessage().contains("600: No autorizado"));
    }

    @Test
    void unaConsultaDeUnNumeroQueNoExisteDevuelveNull() {
        assertNull(Wsfe.leerConsulta(Soap.leer(respuesta("<FECompConsultarResponse><FECompConsultarResult><Errors><Err>"
                + "<Code>602</Code><Msg>No existen datos</Msg></Err></Errors></FECompConsultarResult></FECompConsultarResponse>"))));
        ArcaCliente.Consulta c = Wsfe.leerConsulta(Soap.leer(respuesta("<FECompConsultarResponse><FECompConsultarResult>"
                + "<ResultGet><DocNro>0</DocNro><ImpTotal>121</ImpTotal><CodAutorizacion>75000000000001</CodAutorizacion>"
                + "<FchVto>20261214</FchVto></ResultGet></FECompConsultarResult></FECompConsultarResponse>")));
        assertEquals("75000000000001", c.cae());
        assertEquals(121, c.total());
    }

    @Test
    void noLeeXmlConEntidadesExternas() {
        assertThrows(IllegalArgumentException.class, () -> Soap.leer(
                "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>"));
    }
}
