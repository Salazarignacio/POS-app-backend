package com.salazarignacio.pos.arca;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.net.http.HttpClient;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.w3c.dom.Document;

/**
 * WSAA, el servicio de autenticación de ARCA: con el certificado del negocio se firma un pedido de acceso
 * (TRA) y ARCA devuelve un token y una firma que valen unas 12 horas para usar la factura electrónica.
 */
final class Wsaa {

    // Argentina no tiene horario de verano: el offset es fijo
    private static final ZoneOffset ARGENTINA = ZoneOffset.ofHours(-3);
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private Wsaa() {
    }

    /** Pide un ticket de acceso para el servicio (por ejemplo "wsfe"). */
    static TicketAcceso pedir(HttpClient http, String url, X509Certificate certificado, PrivateKey clave, String servicio) {
        OffsetDateTime ahora = OffsetDateTime.now(ARGENTINA).truncatedTo(ChronoUnit.SECONDS);
        String cms = Base64.getEncoder().encodeToString(firmar(tra(servicio, ahora), certificado, clave));
        String sobre = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\""
                + " xmlns:wsaa=\"http://wsaa.view.sua.dvadac.desein.afip.gov\"><soapenv:Header/><soapenv:Body>"
                + "<wsaa:loginCms><wsaa:in0>" + cms + "</wsaa:in0></wsaa:loginCms></soapenv:Body></soapenv:Envelope>";
        Document respuesta;
        try {
            respuesta = Soap.enviar(http, url, "", sobre);
        } catch (ArcaException e) {
            if (e.getMessage() != null && e.getMessage().contains("TA valido")) {
                throw new ArcaException("ARCA ya entregó un acceso que todavía vale y se perdió (por ejemplo, al reiniciar"
                        + " sin base de datos). Hay que esperar a que venza, hasta 12 horas.", false, e);
            }
            throw e;
        }
        String ticket = Soap.texto(respuesta, "loginCmsReturn");
        if (ticket == null) {
            throw new ArcaException("ARCA no devolvió el acceso", false);
        }
        return leerTicket(ticket);
    }

    /** El pedido de acceso: vale 10 minutos para atrás y para adelante, por si el reloj de la PC no está justo. */
    static String tra(String servicio, OffsetDateTime ahora) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><loginTicketRequest version=\"1.0\"><header>"
                + "<uniqueId>" + ahora.toEpochSecond() + "</uniqueId>"
                + "<generationTime>" + FORMATO.format(ahora.minusMinutes(10)) + "</generationTime>"
                + "<expirationTime>" + FORMATO.format(ahora.plusMinutes(10)) + "</expirationTime>"
                + "</header><service>" + servicio + "</service></loginTicketRequest>";
    }

    /** Firma el pedido como CMS (PKCS#7) con el contenido adentro, como pide ARCA. */
    static byte[] firmar(String tra, X509Certificate certificado, PrivateKey clave) {
        try {
            ContentSigner firmante = new JcaContentSignerBuilder("SHA256withRSA").build(clave);
            CMSSignedDataGenerator gen = new CMSSignedDataGenerator();
            gen.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                    new JcaDigestCalculatorProviderBuilder().build()).build(firmante, certificado));
            gen.addCertificates(new JcaCertStore(List.of(certificado)));
            return gen.generate(new CMSProcessableByteArray(tra.getBytes(StandardCharsets.UTF_8)), true).getEncoded();
        } catch (Exception e) {
            throw new ArcaException("No se pudo firmar el pedido a ARCA con el certificado: " + e.getMessage(), false, e);
        }
    }

    static TicketAcceso leerTicket(String xml) {
        Document doc = Soap.leer(xml);
        String token = Soap.texto(doc, "token");
        String sign = Soap.texto(doc, "sign");
        String vence = Soap.texto(doc, "expirationTime");
        if (token == null || sign == null || vence == null) {
            throw new ArcaException("El acceso que devolvió ARCA está incompleto", false);
        }
        return new TicketAcceso(token, sign, OffsetDateTime.parse(vence));
    }

    /** Certificado en formato PEM (el .crt que entrega ARCA). */
    static X509Certificate leerCertificado(Path archivo) {
        try (Reader r = Files.newBufferedReader(archivo); PEMParser pem = new PEMParser(r)) {
            Object o = pem.readObject();
            if (!(o instanceof X509CertificateHolder holder)) {
                throw new ArcaException("El archivo " + archivo + " no es un certificado en formato PEM", false);
            }
            return new JcaX509CertificateConverter().getCertificate(holder);
        } catch (IOException | java.security.cert.CertificateException e) {
            throw new ArcaException("No se pudo leer el certificado " + archivo + ": " + e.getMessage(), false, e);
        }
    }

    /** Clave privada en formato PEM (la que se generó junto con el pedido de certificado). */
    static PrivateKey leerClave(Path archivo) {
        try (Reader r = Files.newBufferedReader(archivo); PEMParser pem = new PEMParser(r)) {
            Object o = pem.readObject();
            JcaPEMKeyConverter conv = new JcaPEMKeyConverter();
            if (o instanceof PEMKeyPair par) {
                return conv.getPrivateKey(par.getPrivateKeyInfo());
            }
            if (o instanceof PrivateKeyInfo info) {
                return conv.getPrivateKey(info);
            }
            throw new ArcaException("El archivo " + archivo + " no es una clave privada en formato PEM (sin contraseña)", false);
        } catch (IOException e) {
            throw new ArcaException("No se pudo leer la clave " + archivo + ": " + e.getMessage(), false, e);
        }
    }
}
