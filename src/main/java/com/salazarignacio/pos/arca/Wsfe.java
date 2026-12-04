package com.salazarignacio.pos.arca;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** WSFEv1, el servicio de factura electrónica de ARCA: arma los pedidos y lee las respuestas. */
final class Wsfe {

    static final String NS = "http://ar.gov.afip.dif.FEV1/";
    static final DateTimeFormatter FECHA = DateTimeFormatter.BASIC_ISO_DATE; // AAAAMMDD
    /** "No existen datos" al consultar un comprobante que ARCA no tiene. */
    static final String SIN_DATOS = "602";

    private Wsfe() {
    }

    static String sobre(String cuerpo) {
        return "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:ar=\"" + NS + "\">"
                + "<soapenv:Header/><soapenv:Body>" + cuerpo + "</soapenv:Body></soapenv:Envelope>";
    }

    static String auth(TicketAcceso ta, long cuit) {
        return "<ar:Auth><ar:Token>" + Soap.esc(ta.token()) + "</ar:Token><ar:Sign>" + Soap.esc(ta.sign())
                + "</ar:Sign><ar:Cuit>" + cuit + "</ar:Cuit></ar:Auth>";
    }

    static String dummy() {
        return sobre("<ar:FEDummy/>");
    }

    static String ultimoAutorizado(TicketAcceso ta, long cuit, int puntoVenta, int tipo) {
        return sobre("<ar:FECompUltimoAutorizado>" + auth(ta, cuit) + "<ar:PtoVta>" + puntoVenta + "</ar:PtoVta>"
                + "<ar:CbteTipo>" + tipo + "</ar:CbteTipo></ar:FECompUltimoAutorizado>");
    }

    static String consultar(TicketAcceso ta, long cuit, int puntoVenta, int tipo, long numero) {
        return sobre("<ar:FECompConsultar>" + auth(ta, cuit) + "<ar:FeCompConsReq><ar:CbteTipo>" + tipo + "</ar:CbteTipo>"
                + "<ar:CbteNro>" + numero + "</ar:CbteNro><ar:PtoVta>" + puntoVenta + "</ar:PtoVta>"
                + "</ar:FeCompConsReq></ar:FECompConsultar>");
    }

    /**
     * Pedido de CAE de un comprobante de venta de productos (concepto 1), en pesos.
     * El orden de los elementos es el del WSDL de ARCA.
     */
    static String solicitar(TicketAcceso ta, long cuit, ArcaCliente.Solicitud s) {
        StringBuilder d = new StringBuilder();
        d.append("<ar:Concepto>1</ar:Concepto>")
                .append("<ar:DocTipo>").append(s.docTipo()).append("</ar:DocTipo>")
                .append("<ar:DocNro>").append(s.docNro()).append("</ar:DocNro>")
                .append("<ar:CbteDesde>").append(s.numero()).append("</ar:CbteDesde>")
                .append("<ar:CbteHasta>").append(s.numero()).append("</ar:CbteHasta>")
                .append("<ar:CbteFch>").append(FECHA.format(s.fecha())).append("</ar:CbteFch>")
                .append("<ar:ImpTotal>").append(importe(s.total())).append("</ar:ImpTotal>")
                .append("<ar:ImpTotConc>0.00</ar:ImpTotConc>")
                .append("<ar:ImpNeto>").append(importe(s.neto())).append("</ar:ImpNeto>")
                .append("<ar:ImpOpEx>0.00</ar:ImpOpEx>")
                .append("<ar:ImpTrib>0.00</ar:ImpTrib>")
                .append("<ar:ImpIVA>").append(importe(s.iva())).append("</ar:ImpIVA>")
                .append("<ar:MonId>PES</ar:MonId>")
                .append("<ar:MonCotiz>1</ar:MonCotiz>")
                .append("<ar:CondicionIVAReceptorId>").append(s.condicionReceptor()).append("</ar:CondicionIVAReceptorId>");
        if (s.asociado() != null) {
            ArcaCliente.Asociado a = s.asociado();
            d.append("<ar:CbtesAsoc><ar:CbteAsoc>")
                    .append("<ar:Tipo>").append(a.tipo()).append("</ar:Tipo>")
                    .append("<ar:PtoVta>").append(a.puntoVenta()).append("</ar:PtoVta>")
                    .append("<ar:Nro>").append(a.numero()).append("</ar:Nro>")
                    .append("<ar:Cuit>").append(a.cuit()).append("</ar:Cuit>")
                    .append("<ar:CbteFch>").append(FECHA.format(a.fecha())).append("</ar:CbteFch>")
                    .append("</ar:CbteAsoc></ar:CbtesAsoc>");
        }
        if (s.alicuotas() != null && !s.alicuotas().isEmpty()) {
            d.append("<ar:Iva>");
            for (Fiscal.AlicuotaIva a : s.alicuotas()) {
                d.append("<ar:AlicIva><ar:Id>").append(a.codigo()).append("</ar:Id>")
                        .append("<ar:BaseImp>").append(importe(a.base())).append("</ar:BaseImp>")
                        .append("<ar:Importe>").append(importe(a.importe())).append("</ar:Importe></ar:AlicIva>");
            }
            d.append("</ar:Iva>");
        }
        return sobre("<ar:FECAESolicitar>" + auth(ta, cuit) + "<ar:FeCAEReq><ar:FeCabReq><ar:CantReg>1</ar:CantReg>"
                + "<ar:PtoVta>" + s.puntoVenta() + "</ar:PtoVta><ar:CbteTipo>" + s.tipo() + "</ar:CbteTipo></ar:FeCabReq>"
                + "<ar:FeDetReq><ar:FECAEDetRequest>" + d + "</ar:FECAEDetRequest></ar:FeDetReq></ar:FeCAEReq>"
                + "</ar:FECAESolicitar>");
    }

    static String importe(double valor) {
        return String.format(Locale.ROOT, "%.2f", valor);
    }

    // ---------- Respuestas ----------

    /** Errores generales de la respuesta ("código: mensaje"). Vacío si no hay. */
    static List<String> errores(Document doc) {
        return mensajes(doc, "Err");
    }

    private static List<String> mensajes(org.w3c.dom.Node raiz, String etiqueta) {
        List<String> r = new ArrayList<>();
        for (Element e : Soap.elementos(raiz, etiqueta)) {
            r.add(Soap.texto(e, "Code") + ": " + Soap.texto(e, "Msg"));
        }
        return r;
    }

    static String estado(Document doc) {
        return "app " + Soap.texto(doc, "AppServer") + ", base " + Soap.texto(doc, "DbServer")
                + ", autenticación " + Soap.texto(doc, "AuthServer");
    }

    static long leerUltimo(Document doc) {
        List<String> errores = errores(doc);
        if (!errores.isEmpty()) {
            throw new ArcaException("ARCA: " + String.join("; ", errores), false);
        }
        String nro = Soap.texto(doc, "CbteNro");
        return nro == null ? 0 : Long.parseLong(nro);
    }

    static ArcaCliente.Resultado leerSolicitud(Document doc) {
        Element det = Soap.elemento(doc, "FECAEDetResponse");
        List<String> motivos = new ArrayList<>(errores(doc));
        if (det != null) {
            motivos.addAll(mensajes(det, "Obs"));
        }
        String resultado = det != null ? Soap.texto(det, "Resultado") : Soap.texto(doc, "Resultado");
        String cae = det != null ? Soap.texto(det, "CAE") : null;
        String vence = det != null ? Soap.texto(det, "CAEFchVto") : null;
        String texto = motivos.isEmpty() ? null : String.join("; ", motivos);
        if ("A".equals(resultado) && cae != null && vence != null) {
            return new ArcaCliente.Resultado(true, cae, LocalDate.parse(vence, FECHA), texto);
        }
        if (resultado == null && det == null && motivos.isEmpty()) {
            throw new ArcaException("ARCA no devolvió el resultado del comprobante", true);
        }
        return new ArcaCliente.Resultado(false, null, null, texto == null ? "ARCA rechazó el comprobante" : texto);
    }

    static ArcaCliente.Consulta leerConsulta(Document doc) {
        List<String> errores = errores(doc);
        if (errores.stream().anyMatch(e -> e.startsWith(SIN_DATOS + ":"))) {
            return null;
        }
        if (!errores.isEmpty()) {
            throw new ArcaException("ARCA: " + String.join("; ", errores), false);
        }
        Element r = Soap.elemento(doc, "ResultGet");
        if (r == null || Soap.texto(r, "CodAutorizacion") == null) {
            return null;
        }
        return new ArcaCliente.Consulta(Soap.texto(r, "CodAutorizacion"),
                LocalDate.parse(Soap.texto(r, "FchVto"), FECHA),
                Double.parseDouble(Soap.texto(r, "ImpTotal")),
                Long.parseLong(Soap.texto(r, "DocNro")));
    }
}
