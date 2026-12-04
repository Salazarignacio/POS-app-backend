package com.salazarignacio.pos.arca;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Pedidos SOAP mínimos a los servicios de ARCA, y lectura de las respuestas. */
final class Soap {

    private static final Duration ESPERA = Duration.ofSeconds(20);

    private Soap() {
    }

    /** Manda el sobre y devuelve la respuesta leída. Un error de red o de servidor es de conexión. */
    static Document enviar(HttpClient http, String url, String accion, String sobre) {
        HttpRequest pedido = HttpRequest.newBuilder(URI.create(url))
                .timeout(ESPERA)
                .header("Content-Type", "text/xml; charset=utf-8")
                .header("SOAPAction", "\"" + accion + "\"")
                .POST(HttpRequest.BodyPublishers.ofString(sobre, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> respuesta;
        try {
            respuesta = http.send(pedido, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ArcaException("No hay conexión con ARCA: " + e.getMessage(), true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ArcaException("Se interrumpió el pedido a ARCA", true, e);
        }
        Document doc;
        try {
            doc = leer(respuesta.body());
        } catch (RuntimeException e) {
            // Sin XML: un 5xx o una página de error es un problema del lado de ARCA, se reintenta
            throw new ArcaException("ARCA respondió algo inesperado (HTTP " + respuesta.statusCode() + ")",
                    respuesta.statusCode() >= 500, e);
        }
        String falla = texto(doc, "faultstring");
        if (falla != null) {
            throw new ArcaException("ARCA: " + falla, false);
        }
        if (respuesta.statusCode() >= 500) {
            throw new ArcaException("ARCA no está respondiendo (HTTP " + respuesta.statusCode() + ")", true);
        }
        return doc;
    }

    /** Lee XML sin permitir entidades externas (la respuesta viene de afuera). */
    static Document leer(String xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setExpandEntityReferences(false);
            return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalArgumentException("XML inválido", e);
        }
    }

    /** Texto del primer elemento con ese nombre (sin importar el namespace), o null. */
    static String texto(Node raiz, String nombre) {
        Element e = elemento(raiz, nombre);
        if (e == null) {
            return null;
        }
        String t = e.getTextContent();
        return t == null || t.isBlank() ? null : t.trim();
    }

    static Element elemento(Node raiz, String nombre) {
        NodeList lista = raiz instanceof Document d ? d.getElementsByTagNameNS("*", nombre)
                : ((Element) raiz).getElementsByTagNameNS("*", nombre);
        return lista.getLength() == 0 ? null : (Element) lista.item(0);
    }

    static List<Element> elementos(Node raiz, String nombre) {
        NodeList lista = raiz instanceof Document d ? d.getElementsByTagNameNS("*", nombre)
                : ((Element) raiz).getElementsByTagNameNS("*", nombre);
        List<Element> r = new ArrayList<>();
        for (int i = 0; i < lista.getLength(); i++) {
            r.add((Element) lista.item(i));
        }
        return r;
    }

    /** Escapa texto para meterlo dentro de un elemento XML. */
    static String esc(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
