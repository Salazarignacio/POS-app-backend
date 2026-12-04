package com.salazarignacio.pos.arca;

import com.salazarignacio.pos.dao.ComprobanteDAO;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

/**
 * Conexión real con ARCA (WSAA + WSFEv1). Usa los servidores de prueba salvo que app.arca.produccion=true.
 * El acceso de ARCA dura unas 12 horas y se guarda en la base: ARCA no da otro mientras el anterior siga valiendo.
 */
@Component
public class ArcaWebService implements ArcaCliente {

    private static final String SERVICIO = "wsfe";

    private final boolean produccion;
    private final String certificado;
    private final String clave;
    private final ComprobanteDAO dao;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private TicketAcceso ticket;

    public ArcaWebService(@Value("${app.arca.produccion:false}") boolean produccion,
            @Value("${app.arca.certificado:}") String certificado,
            @Value("${app.arca.clave:}") String clave,
            ComprobanteDAO dao) {
        this.produccion = produccion;
        this.certificado = certificado == null ? "" : certificado.trim();
        this.clave = clave == null ? "" : clave.trim();
        this.dao = dao;
    }

    private String urlWsaa() {
        return produccion ? "https://wsaa.afip.gov.ar/ws/services/LoginCms"
                : "https://wsaahomo.afip.gov.ar/ws/services/LoginCms";
    }

    private String urlWsfe() {
        return produccion ? "https://servicios1.afip.gov.ar/wsfev1/service.asmx"
                : "https://wswhomo.afip.gov.ar/wsfev1/service.asmx";
    }

    @Override
    public boolean configurado() {
        return !certificado.isEmpty() && !clave.isEmpty()
                && Files.isReadable(Path.of(certificado)) && Files.isReadable(Path.of(clave));
    }

    @Override
    public boolean produccion() {
        return produccion;
    }

    @Override
    public String estadoServidores() {
        return Wsfe.estado(Soap.enviar(http, urlWsfe(), Wsfe.NS + "FEDummy", Wsfe.dummy()));
    }

    @Override
    public long ultimoAutorizado(long cuit, int puntoVenta, int tipo) {
        Document r = Soap.enviar(http, urlWsfe(), Wsfe.NS + "FECompUltimoAutorizado",
                Wsfe.ultimoAutorizado(acceso(), cuit, puntoVenta, tipo));
        return Wsfe.leerUltimo(r);
    }

    @Override
    public Resultado solicitar(long cuit, Solicitud solicitud) {
        Document r = Soap.enviar(http, urlWsfe(), Wsfe.NS + "FECAESolicitar", Wsfe.solicitar(acceso(), cuit, solicitud));
        return Wsfe.leerSolicitud(r);
    }

    @Override
    public Consulta consultar(long cuit, int puntoVenta, int tipo, long numero) {
        Document r = Soap.enviar(http, urlWsfe(), Wsfe.NS + "FECompConsultar",
                Wsfe.consultar(acceso(), cuit, puntoVenta, tipo, numero));
        return Wsfe.leerConsulta(r);
    }

    /** Acceso vigente: el guardado si todavía vale, si no uno nuevo. */
    private synchronized TicketAcceso acceso() {
        if (!configurado()) {
            throw new ArcaException("Falta el certificado o la clave de ARCA (app.arca.certificado y app.arca.clave)", false);
        }
        OffsetDateTime ahora = OffsetDateTime.now();
        String ambiente = SERVICIO + (produccion ? ":produccion" : ":homologacion");
        try {
            if (ticket == null || !ticket.vigente(ahora)) {
                ticket = dao.leerTicket(ambiente);
            }
            if (ticket == null || !ticket.vigente(ahora)) {
                X509Certificate cert = Wsaa.leerCertificado(Path.of(certificado));
                PrivateKey key = Wsaa.leerClave(Path.of(clave));
                ticket = Wsaa.pedir(http, urlWsaa(), cert, key, SERVICIO);
                dao.guardarTicket(ambiente, ticket);
            }
            return ticket;
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar el acceso de ARCA: " + e.getMessage(), e);
        }
    }
}
