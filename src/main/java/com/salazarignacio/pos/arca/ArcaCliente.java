package com.salazarignacio.pos.arca;

import java.time.LocalDate;
import java.util.List;

/** Lo que el sistema le pide a ARCA para facturar. La implementación real es {@link ArcaWebService}. */
public interface ArcaCliente {

    /** ¿Están el certificado y la clave? Sin ellos no se puede facturar. */
    boolean configurado();

    /** ¿Son los servidores reales (true) o los de prueba? */
    boolean produccion();

    /** Estado de los servidores de ARCA, por ejemplo "OK". Lanza ArcaException si no responden. */
    String estadoServidores();

    /** Último número autorizado para ese punto de venta y tipo de comprobante (0 si no hay ninguno). */
    long ultimoAutorizado(long cuit, int puntoVenta, int tipo);

    /** Pide el CAE de un comprobante. */
    Resultado solicitar(long cuit, Solicitud solicitud);

    /** Un comprobante ya autorizado, o null si ARCA no lo tiene. */
    Consulta consultar(long cuit, int puntoVenta, int tipo, long numero);

    /** Comprobante al que se refiere una nota de crédito. */
    record Asociado(int tipo, int puntoVenta, long numero, long cuit, LocalDate fecha) {
    }

    record Solicitud(int puntoVenta, int tipo, long numero, LocalDate fecha, int docTipo, long docNro,
            int condicionReceptor, double total, double neto, double iva, List<Fiscal.AlicuotaIva> alicuotas,
            Asociado asociado) {
    }

    /** Respuesta al pedido de CAE: aprobado con CAE, o rechazado con el motivo. */
    record Resultado(boolean aprobado, String cae, LocalDate vencimiento, String mensajes) {
    }

    record Consulta(String cae, LocalDate vencimiento, double total, long docNro) {
    }
}
