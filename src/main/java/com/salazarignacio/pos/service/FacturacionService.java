package com.salazarignacio.pos.service;

import com.salazarignacio.pos.arca.ArcaCliente;
import com.salazarignacio.pos.arca.ArcaException;
import com.salazarignacio.pos.arca.Fiscal;
import com.salazarignacio.pos.dao.ComprobanteDAO;
import com.salazarignacio.pos.dao.NegocioDAO;
import com.salazarignacio.pos.model.Comprobante;
import com.salazarignacio.pos.model.DatosFactura;
import com.salazarignacio.pos.model.Negocio;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Factura electrónica de ARCA.
 *
 * Al cobrar, la venta se registra siempre; después se pide el CAE. Si no hay internet o ARCA no responde,
 * el comprobante queda PENDIENTE y se reintenta solo cada unos minutos. Antes de pedir un número se guarda
 * cuál se pidió: si la respuesta se perdió, al reintentar se le pregunta a ARCA por ese número antes de pedir
 * otro, así no quedan facturas duplicadas ni números salteados.
 */
@Service
public class FacturacionService {

    private static final Logger log = LoggerFactory.getLogger(FacturacionService.class);
    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final int MAX_NOMBRE = 120;
    private static final int MAX_DOMICILIO = 150;

    private final ComprobanteDAO dao;
    private final NegocioDAO negocioDAO;
    private final ArcaCliente arca;
    private final double umbralIdentificacion;

    public FacturacionService(ComprobanteDAO dao, NegocioDAO negocioDAO, ArcaCliente arca,
            @Value("${app.arca.umbral-identificacion:10000000}") double umbralIdentificacion) {
        this.dao = dao;
        this.negocioDAO = negocioDAO;
        this.arca = arca;
        this.umbralIdentificacion = umbralIdentificacion;
    }

    /** A quién se le factura. docTipo 99 y docNro 0 = consumidor final sin identificar. */
    public record Receptor(int docTipo, long docNro, String nombre, int condicion, String domicilio) {
    }

    /**
     * Qué comprobante pide la venta, validado antes de registrarla (así un CUIT mal escrito no deja una venta
     * a medias). Null = sin factura. Sin datos, si la facturación está activa, se factura a consumidor final.
     */
    public Receptor receptorDe(Venta venta) {
        Negocio negocio = negocio();
        DatosFactura f = venta == null ? null : venta.getFactura();
        String modo = f == null || f.getModo() == null || f.getModo().isBlank()
                ? (negocio.facturaActiva() ? DatosFactura.CONSUMIDOR_FINAL : DatosFactura.NINGUNA)
                : f.getModo().trim().toUpperCase();
        if (modo.equals(DatosFactura.NINGUNA)) {
            return null;
        }
        if (!negocio.facturaActiva()) {
            throw new IllegalArgumentException("La factura electrónica no está activada (Datos del negocio)");
        }
        String documento = Fiscal.soloDigitos(f == null ? null : f.getDocumento());
        String nombre = limpiar(f == null ? null : f.getNombre(), MAX_NOMBRE);
        String domicilio = limpiar(f == null ? null : f.getDomicilio(), MAX_DOMICILIO);

        if (modo.equals(DatosFactura.CONSUMIDOR_FINAL)) {
            if (documento.isEmpty()) {
                if (totalEstimado(venta) >= umbralIdentificacion) {
                    throw new IllegalArgumentException("Para facturar $" + String.format("%,.0f", umbralIdentificacion)
                            + " o más a consumidor final hay que identificar al comprador (DNI o CUIT)");
                }
                return new Receptor(Fiscal.DOC_SIN_IDENTIFICAR, 0, null, Fiscal.RECEPTOR_CONSUMIDOR_FINAL, null);
            }
            if (documento.length() == 11) {
                exigirCuit(documento);
                return new Receptor(Fiscal.DOC_CUIT, Long.parseLong(documento), nombre, Fiscal.RECEPTOR_CONSUMIDOR_FINAL, domicilio);
            }
            if (documento.length() < 7 || documento.length() > 8) {
                throw new IllegalArgumentException("El DNI tiene que tener 7 u 8 números (o poné un CUIT de 11)");
            }
            return new Receptor(Fiscal.DOC_DNI, Long.parseLong(documento), nombre, Fiscal.RECEPTOR_CONSUMIDOR_FINAL, domicilio);
        }
        if (!modo.equals(DatosFactura.CLIENTE)) {
            throw new IllegalArgumentException("Tipo de factura desconocido: " + modo);
        }
        exigirCuit(documento);
        Integer condicion = f.getCondicionIva();
        if (!Fiscal.esCondicionReceptor(condicion)) {
            throw new IllegalArgumentException("Elegí la condición frente al IVA del cliente");
        }
        if (nombre == null) {
            throw new IllegalArgumentException("Escribí el nombre o la razón social del cliente");
        }
        return new Receptor(Fiscal.DOC_CUIT, Long.parseLong(documento), nombre, condicion, domicilio);
    }

    private static void exigirCuit(String cuit) {
        if (!Fiscal.cuitValido(cuit)) {
            throw new IllegalArgumentException("El CUIT no es válido: revisá los 11 números");
        }
    }

    /** Total con los precios que mandó la caja (el servidor lo recalcula igual al registrar). */
    private static double totalEstimado(Venta venta) {
        double total = 0;
        for (VentaItem it : venta.getItems()) {
            if (it != null && it.getPrecioUnitario() != null && it.getCantidad() != null) {
                total += it.getPrecioUnitario() * it.getCantidad();
            }
        }
        return total - (venta.getDescuento() == null ? 0 : Math.max(0, venta.getDescuento()));
    }

    /**
     * Crea la factura de una venta ya registrada y pide el CAE. No lanza por problemas con ARCA:
     * el comprobante vuelve PENDIENTE o RECHAZADO con el motivo.
     */
    public Comprobante facturar(Venta venta, Receptor receptor) {
        Negocio negocio = negocio();
        int tipo = Fiscal.tipoFactura(negocio.getCondicionIva(), receptor.condicion());
        List<Fiscal.Renglon> renglones = new ArrayList<>();
        for (VentaItem it : venta.getItems()) {
            renglones.add(new Fiscal.Renglon(it.getSubtotal(), it.getIva() == null ? Fiscal.IVA_POR_DEFECTO : it.getIva()));
        }
        Fiscal.Importes importes = Fiscal.desglosar(renglones, venta.getTotal(), Fiscal.discriminaIva(tipo));

        Comprobante c = new Comprobante();
        c.setVentaId(venta.getId());
        c.setTipo(tipo);
        c.setPuntoVenta(negocio.getPuntoVenta());
        c.setEmisorCuit(Long.parseLong(negocio.getCuit()));
        c.setDocTipo(receptor.docTipo());
        c.setDocNro(receptor.docNro());
        c.setReceptorNombre(receptor.nombre());
        c.setReceptorCondicion(receptor.condicion());
        c.setReceptorDomicilio(receptor.domicilio());
        aplicar(c, importes);
        c.setCreado(ahora());
        try {
            dao.crear(c);
            if (receptor.docTipo() != Fiscal.DOC_SIN_IDENTIFICAR) {
                dao.guardarCliente(new ComprobanteDAO.ClienteFiscal(receptor.docTipo(), receptor.docNro(),
                        receptor.nombre(), receptor.condicion(), receptor.domicilio()), ahora());
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar la factura: " + e.getMessage(), e);
        }
        return emitir(c);
    }

    /** Nota de crédito por el total de una factura autorizada (al anular la venta). */
    public Comprobante notaCredito(Comprobante factura) {
        Comprobante nc = new Comprobante();
        nc.setVentaId(factura.getVentaId());
        nc.setTipo(Fiscal.notaCreditoDe(factura.getTipo()));
        nc.setPuntoVenta(factura.getPuntoVenta());
        nc.setEmisorCuit(factura.getEmisorCuit());
        nc.setDocTipo(factura.getDocTipo());
        nc.setDocNro(factura.getDocNro());
        nc.setReceptorNombre(factura.getReceptorNombre());
        nc.setReceptorCondicion(factura.getReceptorCondicion());
        nc.setReceptorDomicilio(factura.getReceptorDomicilio());
        nc.setTotal(factura.getTotal());
        nc.setNeto(factura.getNeto());
        nc.setIva(factura.getIva());
        nc.setAlicuotas(factura.getAlicuotas());
        nc.setAsociadoId(factura.getId());
        nc.setCreado(ahora());
        try {
            dao.crear(nc);
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar la nota de crédito: " + e.getMessage(), e);
        }
        return emitir(nc);
    }

    private static void aplicar(Comprobante c, Fiscal.Importes importes) {
        c.setTotal(importes.total());
        c.setNeto(importes.neto());
        c.setIva(importes.iva());
        c.setAlicuotas(importes.alicuotas());
    }

    /**
     * Pide el CAE de un comprobante pendiente. Uno solo a la vez: ARCA numera en orden y dos pedidos juntos
     * chocarían por el mismo número.
     */
    public synchronized Comprobante emitir(Comprobante comprobante) {
        Comprobante c = releer(comprobante);
        if (!Comprobante.PENDIENTE.equals(c.getEstado())) {
            return c;
        }
        if (!arca.configurado()) {
            c.setError("Falta el certificado de ARCA: la factura queda pendiente hasta que se configure");
            guardar(c);
            return c;
        }
        c.setIntentos(c.getIntentos() + 1);
        try {
            if (c.getNumeroIntentado() != null && adoptarSiYaEstaba(c)) {
                return c;
            }
            c.setNumeroIntentado(null);
            long numero = arca.ultimoAutorizado(c.getEmisorCuit(), c.getPuntoVenta(), c.getTipo()) + 1;
            c.setNumeroIntentado(numero);
            c.setFecha(hoy());
            guardar(c); // antes de mandarlo: si la respuesta se pierde, se sabe qué número se pidió
            ArcaCliente.Resultado r = arca.solicitar(c.getEmisorCuit(), solicitud(c, numero));
            c.setNumeroIntentado(null);
            if (r.aprobado()) {
                c.setNumero(numero);
                c.setCae(r.cae());
                c.setCaeVencimiento(r.vencimiento());
                c.setEstado(Comprobante.AUTORIZADO);
                c.setError(r.mensajes()); // observaciones de ARCA, si hubo
            } else {
                c.setEstado(Comprobante.RECHAZADO);
                c.setError(r.mensajes());
            }
        } catch (ArcaException e) {
            if (!e.esDeConexion()) {
                // ARCA contestó que no: el número no se usó
                c.setNumeroIntentado(null);
                c.setEstado(Comprobante.RECHAZADO);
            }
            c.setError(e.getMessage());
            log.warn("Comprobante {}: {}", c.getId(), e.getMessage());
        } catch (RuntimeException e) {
            c.setError("Error inesperado: " + e.getMessage());
            log.error("Comprobante {}", c.getId(), e);
        }
        guardar(c);
        return c;
    }

    /** Si ARCA ya autorizó el número que se había pedido (y es este comprobante), se toma ese CAE. */
    private boolean adoptarSiYaEstaba(Comprobante c) {
        ArcaCliente.Consulta q = arca.consultar(c.getEmisorCuit(), c.getPuntoVenta(), c.getTipo(), c.getNumeroIntentado());
        if (q == null || Math.abs(q.total() - c.getTotal()) > 0.009 || q.docNro() != c.getDocNro()) {
            return false;
        }
        c.setNumero(c.getNumeroIntentado());
        c.setNumeroIntentado(null);
        c.setCae(q.cae());
        c.setCaeVencimiento(q.vencimiento());
        c.setEstado(Comprobante.AUTORIZADO);
        c.setError(null);
        guardar(c);
        return true;
    }

    private ArcaCliente.Solicitud solicitud(Comprobante c, long numero) {
        ArcaCliente.Asociado asociado = null;
        if (c.getAsociadoId() != null) {
            Comprobante f = leer(c.getAsociadoId());
            asociado = new ArcaCliente.Asociado(f.getTipo(), f.getPuntoVenta(), f.getNumero(), f.getEmisorCuit(), f.getFecha());
        }
        return new ArcaCliente.Solicitud(c.getPuntoVenta(), c.getTipo(), numero, c.getFecha(), c.getDocTipo(), c.getDocNro(),
                c.getReceptorCondicion(), c.getTotal(), c.getNeto(), c.getIva(), c.getAlicuotas(), asociado);
    }

    /** Vuelve a intentar un pendiente o un rechazado (por ejemplo, después de corregir los datos del negocio). */
    public Comprobante reintentar(long id) {
        Comprobante c = leer(id);
        synchronized (this) {
            c = releer(c);
            if (Comprobante.RECHAZADO.equals(c.getEstado())) {
                c.setEstado(Comprobante.PENDIENTE);
                guardar(c);
            }
        }
        return emitir(c);
    }

    /**
     * Cancela un comprobante que nunca se autorizó (la venta se anuló antes). Si se había pedido un número
     * y no se sabe si ARCA lo autorizó, primero se averigua: si lo autorizó, devuelve el comprobante autorizado.
     */
    public synchronized Comprobante cancelarOResolver(Comprobante comprobante) {
        Comprobante c = emitirSiQuedoEnElAire(releer(comprobante));
        if (Comprobante.PENDIENTE.equals(c.getEstado()) && c.getNumeroIntentado() != null) {
            throw new IllegalStateException("Esta factura se mandó a ARCA y todavía no hubo respuesta. "
                    + "Probá anular de nuevo cuando haya conexión.");
        }
        if (Comprobante.PENDIENTE.equals(c.getEstado()) || Comprobante.RECHAZADO.equals(c.getEstado())) {
            c.setEstado(Comprobante.CANCELADO);
            guardar(c);
        }
        return c;
    }

    /** Un pendiente que ya se mandó a ARCA: se consulta antes de cancelarlo. */
    private Comprobante emitirSiQuedoEnElAire(Comprobante c) {
        if (Comprobante.PENDIENTE.equals(c.getEstado()) && c.getNumeroIntentado() != null && arca.configurado()) {
            try {
                adoptarSiYaEstaba(c);
            } catch (ArcaException e) {
                log.warn("No se pudo consultar el comprobante {}: {}", c.getId(), e.getMessage());
            }
        }
        return c;
    }

    /** Cada unos minutos, los pendientes (por ejemplo, de cuando no hubo internet). Se corta al primer corte. */
    @Scheduled(initialDelay = 60_000, fixedDelayString = "#{${app.arca.reintento-minutos:5} * 60000}")
    public void reintentarPendientes() {
        if (!arca.configurado()) {
            return;
        }
        try {
            for (Comprobante c : dao.pendientes(20)) {
                if (Comprobante.PENDIENTE.equals(emitir(c).getEstado())) {
                    break; // sigue sin conexión: se prueba en la próxima vuelta
                }
            }
        } catch (SQLException e) {
            log.error("No se pudieron leer las facturas pendientes", e);
        }
    }

    /** Agrega a cada venta su factura y su nota de crédito, si tiene. */
    public void completar(List<Venta> ventas) {
        if (ventas.isEmpty()) {
            return;
        }
        Map<Long, Venta> porId = new LinkedHashMap<>();
        ventas.forEach(v -> porId.put(v.getId(), v));
        try {
            dao.deVentas(porId.keySet()).forEach((ventaId, comprobantes) -> {
                Venta v = porId.get(ventaId);
                for (Comprobante c : comprobantes) {
                    if (Fiscal.esNotaCredito(c.getTipo())) {
                        v.setNotaCredito(c);
                    } else {
                        v.setComprobante(c);
                    }
                }
            });
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer las facturas: " + e.getMessage(), e);
        }
    }

    public record Estado(boolean activa, boolean certificado, boolean produccion, String servidores,
            int pendientes, int rechazados) {
    }

    /** Cómo está la facturación. Con probar=true además se consulta a los servidores de ARCA. */
    public Estado estado(boolean probar) {
        String servidores = null;
        if (probar) {
            try {
                servidores = arca.estadoServidores();
            } catch (ArcaException e) {
                servidores = e.getMessage();
            }
        }
        try {
            Map<String, Integer> problemas = dao.contarProblemas();
            return new Estado(negocio().facturaActiva(), arca.configurado(), arca.produccion(), servidores,
                    problemas.getOrDefault(Comprobante.PENDIENTE, 0), problemas.getOrDefault(Comprobante.RECHAZADO, 0));
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer las facturas: " + e.getMessage(), e);
        }
    }

    public List<ComprobanteDAO.ClienteFiscal> buscarClientes(String texto) {
        if (texto == null || texto.trim().length() < 2) {
            return List.of();
        }
        try {
            return dao.buscarClientes(texto.trim());
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar clientes: " + e.getMessage(), e);
        }
    }

    public Comprobante leer(long id) {
        try {
            Comprobante c = dao.leer(id);
            if (c == null) {
                throw new IllegalArgumentException("No existe el comprobante " + id);
            }
            return c;
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el comprobante: " + e.getMessage(), e);
        }
    }

    private Comprobante releer(Comprobante c) {
        return c.getId() == null ? c : leer(c.getId());
    }

    private void guardar(Comprobante c) {
        try {
            dao.actualizar(c);
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar el comprobante: " + e.getMessage(), e);
        }
    }

    private Negocio negocio() {
        try {
            return negocioDAO.leer();
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los datos del negocio: " + e.getMessage(), e);
        }
    }

    private static String limpiar(String texto, int maximo) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String t = texto.trim().replaceAll("\\s+", " ");
        return t.length() > maximo ? t.substring(0, maximo) : t;
    }

    private LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }

    private LocalDate hoy() {
        return LocalDate.now(ZONA);
    }
}
