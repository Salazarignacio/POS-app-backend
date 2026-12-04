package com.salazarignacio.pos.model;

import com.salazarignacio.pos.arca.Fiscal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Factura o nota de crédito electrónica de una venta.
 * PENDIENTE: todavía no tiene CAE (por ejemplo, sin internet): se reintenta sola.
 * AUTORIZADO: ARCA le dio CAE, es válida. RECHAZADO: ARCA dijo que no (ver error).
 * CANCELADO: la venta se anuló antes de que se autorizara.
 */
public class Comprobante {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String AUTORIZADO = "AUTORIZADO";
    public static final String RECHAZADO = "RECHAZADO";
    public static final String CANCELADO = "CANCELADO";

    private Long id;
    private Long ventaId;
    private int tipo;
    private int puntoVenta;
    private Long numero;
    private LocalDate fecha;
    private String cae;
    private LocalDate caeVencimiento;
    private String estado = PENDIENTE;
    private long emisorCuit;
    private int docTipo;
    private long docNro;
    private String receptorNombre;
    private int receptorCondicion;
    private String receptorDomicilio;
    private double total;
    private double neto;
    private double iva;
    private List<Fiscal.AlicuotaIva> alicuotas = new ArrayList<>();
    /** En una nota de crédito: la factura que anula. */
    private Long asociadoId;
    /** Número que se le pidió a ARCA sin respuesta: al reintentar se consulta antes de pedir otro. */
    private Long numeroIntentado;
    private String error;
    private int intentos;
    private LocalDateTime creado;

    public String getLetra() {
        return Fiscal.letra(tipo);
    }

    public String getNombre() {
        return Fiscal.nombre(tipo);
    }

    /** "00001-00000123", como va impreso. */
    public String getNumeroCompleto() {
        return numero == null ? null : String.format("%05d-%08d", puntoVenta, numero);
    }

    public String getCondicionReceptorTexto() {
        return Fiscal.CONDICIONES_RECEPTOR.getOrDefault(receptorCondicion, "");
    }

    /** Código de 3 dígitos del tipo (006 = Factura B), como va impreso. */
    public String getCodigoTipo() {
        return String.format("%03d", tipo);
    }

    /**
     * Observaciones con que ARCA autorizó el comprobante (por ejemplo, la 10217 sobre el crédito fiscal), sin el
     * código: van impresas en la factura. En uno no autorizado, el campo error es el motivo y no se imprime.
     */
    public List<String> getLeyendas() {
        if (!AUTORIZADO.equals(estado) || error == null || error.isBlank()) {
            return List.of();
        }
        List<String> r = new ArrayList<>();
        for (String m : error.split("; ")) {
            String texto = m.replaceFirst("^\\d+: ", "").trim();
            if (!texto.isEmpty()) {
                r.add(texto);
            }
        }
        return r;
    }

    /** Dirección del código QR que va impreso (RG 4892). Solo si está autorizado. */
    public String getQr() {
        if (!AUTORIZADO.equals(estado) || cae == null || numero == null || fecha == null) {
            return null;
        }
        String json = String.format(Locale.ROOT,
                "{\"ver\":1,\"fecha\":\"%s\",\"cuit\":%d,\"ptoVta\":%d,\"tipoCmp\":%d,\"nroCmp\":%d,\"importe\":%.2f,"
                        + "\"moneda\":\"PES\",\"ctz\":1,\"tipoDocRec\":%d,\"nroDocRec\":%d,\"tipoCodAut\":\"E\",\"codAut\":%s}",
                fecha, emisorCuit, puntoVenta, tipo, numero, total, docTipo, docNro, cae);
        return "https://www.afip.gob.ar/fe/qr/?p=" + Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getVentaId() {
        return ventaId;
    }

    public void setVentaId(Long ventaId) {
        this.ventaId = ventaId;
    }

    public int getTipo() {
        return tipo;
    }

    public void setTipo(int tipo) {
        this.tipo = tipo;
    }

    public int getPuntoVenta() {
        return puntoVenta;
    }

    public void setPuntoVenta(int puntoVenta) {
        this.puntoVenta = puntoVenta;
    }

    public Long getNumero() {
        return numero;
    }

    public void setNumero(Long numero) {
        this.numero = numero;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public void setFecha(LocalDate fecha) {
        this.fecha = fecha;
    }

    public String getCae() {
        return cae;
    }

    public void setCae(String cae) {
        this.cae = cae;
    }

    public LocalDate getCaeVencimiento() {
        return caeVencimiento;
    }

    public void setCaeVencimiento(LocalDate caeVencimiento) {
        this.caeVencimiento = caeVencimiento;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public long getEmisorCuit() {
        return emisorCuit;
    }

    public void setEmisorCuit(long emisorCuit) {
        this.emisorCuit = emisorCuit;
    }

    public int getDocTipo() {
        return docTipo;
    }

    public void setDocTipo(int docTipo) {
        this.docTipo = docTipo;
    }

    public long getDocNro() {
        return docNro;
    }

    public void setDocNro(long docNro) {
        this.docNro = docNro;
    }

    public String getReceptorNombre() {
        return receptorNombre;
    }

    public void setReceptorNombre(String receptorNombre) {
        this.receptorNombre = receptorNombre;
    }

    public int getReceptorCondicion() {
        return receptorCondicion;
    }

    public void setReceptorCondicion(int receptorCondicion) {
        this.receptorCondicion = receptorCondicion;
    }

    public String getReceptorDomicilio() {
        return receptorDomicilio;
    }

    public void setReceptorDomicilio(String receptorDomicilio) {
        this.receptorDomicilio = receptorDomicilio;
    }

    public double getTotal() {
        return total;
    }

    public void setTotal(double total) {
        this.total = total;
    }

    public double getNeto() {
        return neto;
    }

    public void setNeto(double neto) {
        this.neto = neto;
    }

    public double getIva() {
        return iva;
    }

    public void setIva(double iva) {
        this.iva = iva;
    }

    public List<Fiscal.AlicuotaIva> getAlicuotas() {
        return alicuotas;
    }

    public void setAlicuotas(List<Fiscal.AlicuotaIva> alicuotas) {
        this.alicuotas = alicuotas == null ? new ArrayList<>() : alicuotas;
    }

    public Long getAsociadoId() {
        return asociadoId;
    }

    public void setAsociadoId(Long asociadoId) {
        this.asociadoId = asociadoId;
    }

    public Long getNumeroIntentado() {
        return numeroIntentado;
    }

    public void setNumeroIntentado(Long numeroIntentado) {
        this.numeroIntentado = numeroIntentado;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public int getIntentos() {
        return intentos;
    }

    public void setIntentos(int intentos) {
        this.intentos = intentos;
    }

    public LocalDateTime getCreado() {
        return creado;
    }

    public void setCreado(LocalDateTime creado) {
        this.creado = creado;
    }
}
