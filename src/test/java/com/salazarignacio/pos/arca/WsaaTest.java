package com.salazarignacio.pos.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.io.Writer;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPKCS8Generator;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

class WsaaTest {

    private static KeyPair par;
    private static X509Certificate certificado;

    @BeforeAll
    static void generarCertificadoDePrueba() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        par = gen.generateKeyPair();
        X500Name nombre = new X500Name("CN=prueba, SERIALNUMBER=CUIT 20409378472");
        Date desde = new Date(System.currentTimeMillis() - 60_000);
        Date hasta = new Date(System.currentTimeMillis() + 86_400_000L);
        certificado = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(nombre, BigInteger.ONE, desde, hasta, nombre, par.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(par.getPrivate())));
    }

    @Test
    void elPedidoDeAccesoValeDiezMinutosParaCadaLado() {
        OffsetDateTime ahora = OffsetDateTime.of(2026, 12, 4, 15, 0, 0, 0, ZoneOffset.ofHours(-3));
        Document tra = Soap.leer(Wsaa.tra("wsfe", ahora));
        assertEquals("wsfe", Soap.texto(tra, "service"));
        assertEquals("2026-12-04T14:50:00-03:00", Soap.texto(tra, "generationTime"));
        assertEquals("2026-12-04T15:10:00-03:00", Soap.texto(tra, "expirationTime"));
        assertEquals(String.valueOf(ahora.toEpochSecond()), Soap.texto(tra, "uniqueId"));
    }

    @Test
    void firmaElPedidoConElCertificadoYLoLlevaAdentro() throws Exception {
        String tra = Wsaa.tra("wsfe", OffsetDateTime.now(ZoneOffset.ofHours(-3)));
        CMSSignedData cms = new CMSSignedData(Wsaa.firmar(tra, certificado, par.getPrivate()));

        assertEquals(tra, new String((byte[]) cms.getSignedContent().getContent(), StandardCharsets.UTF_8));
        SignerInformation firma = cms.getSignerInfos().getSigners().iterator().next();
        assertTrue(firma.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificado)));
        assertEquals(1, cms.getCertificates().getMatches(null).size());
    }

    @Test
    void leeElCertificadoYLaClaveEnFormatoPem(@TempDir Path dir) throws Exception {
        Path crt = dir.resolve("negocio.crt");
        Path pkcs1 = dir.resolve("pkcs1.key");
        Path pkcs8 = dir.resolve("pkcs8.key");
        escribir(crt, certificado);
        escribir(pkcs1, par); // "BEGIN RSA PRIVATE KEY", como la genera openssl genrsa
        escribir(pkcs8, new JcaPKCS8Generator(par.getPrivate(), null).generate()); // "BEGIN PRIVATE KEY"

        assertEquals(certificado, Wsaa.leerCertificado(crt));
        PrivateKey a = Wsaa.leerClave(pkcs1);
        PrivateKey b = Wsaa.leerClave(pkcs8);
        assertTrue(java.util.Arrays.equals(par.getPrivate().getEncoded(), a.getEncoded()));
        assertTrue(java.util.Arrays.equals(par.getPrivate().getEncoded(), b.getEncoded()));

        ArcaException e = assertThrows(ArcaException.class, () -> Wsaa.leerCertificado(pkcs8));
        assertFalse(e.esDeConexion());
        assertThrows(ArcaException.class, () -> Wsaa.leerClave(crt));
    }

    @Test
    void leeElAccesoQueDevuelveArca() {
        TicketAcceso t = Wsaa.leerTicket("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><loginTicketResponse version=\"1.0\">"
                + "<header><source>CN=wsaahomo</source><destination>SERIALNUMBER=CUIT 20409378472</destination>"
                + "<uniqueId>1</uniqueId><generationTime>2026-12-04T15:00:00.000-03:00</generationTime>"
                + "<expirationTime>2026-12-05T03:00:00.000-03:00</expirationTime></header>"
                + "<credentials><token>TOKEN</token><sign>SIGN</sign></credentials></loginTicketResponse>");
        assertEquals("TOKEN", t.token());
        assertEquals("SIGN", t.sign());
        assertTrue(t.vigente(OffsetDateTime.parse("2026-12-05T02:49:00-03:00")));
        assertFalse(t.vigente(OffsetDateTime.parse("2026-12-05T02:51:00-03:00")));
    }

    private static void escribir(Path archivo, Object objeto) throws Exception {
        StringWriter texto = new StringWriter();
        try (JcaPEMWriter pem = new JcaPEMWriter(texto)) {
            pem.writeObject(objeto instanceof KeyPair kp ? kp.getPrivate() : objeto);
        }
        try (Writer w = Files.newBufferedWriter(archivo)) {
            w.write(texto.toString());
        }
    }
}
