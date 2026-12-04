package com.salazarignacio.pos.arca;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reglas de la factura electrónica de ARCA que no dependen de la conexión: qué comprobante corresponde,
 * los códigos que usa ARCA, la validación del CUIT y el desglose del IVA.
 */
public final class Fiscal {

    private Fiscal() {
    }

    // ---------- Condición frente al IVA del negocio que factura ----------
    public static final String RESPONSABLE_INSCRIPTO = "RESPONSABLE_INSCRIPTO";
    public static final String MONOTRIBUTO = "MONOTRIBUTO";

    // ---------- Condición frente al IVA del cliente (códigos de ARCA, RG 5616) ----------
    public static final int RECEPTOR_RESPONSABLE_INSCRIPTO = 1;
    public static final int RECEPTOR_EXENTO = 4;
    public static final int RECEPTOR_CONSUMIDOR_FINAL = 5;
    public static final int RECEPTOR_MONOTRIBUTO = 6;
    public static final int RECEPTOR_NO_CATEGORIZADO = 7;
    public static final int RECEPTOR_MONOTRIBUTO_SOCIAL = 13;
    public static final int RECEPTOR_NO_ALCANZADO = 15;
    public static final int RECEPTOR_MONOTRIBUTO_PROMOVIDO = 16;

    /** Condiciones del cliente que se pueden elegir, con el texto que va impreso. */
    public static final Map<Integer, String> CONDICIONES_RECEPTOR = new LinkedHashMap<>();

    static {
        CONDICIONES_RECEPTOR.put(RECEPTOR_CONSUMIDOR_FINAL, "Consumidor Final");
        CONDICIONES_RECEPTOR.put(RECEPTOR_RESPONSABLE_INSCRIPTO, "IVA Responsable Inscripto");
        CONDICIONES_RECEPTOR.put(RECEPTOR_MONOTRIBUTO, "Responsable Monotributo");
        CONDICIONES_RECEPTOR.put(RECEPTOR_MONOTRIBUTO_SOCIAL, "Monotributista Social");
        CONDICIONES_RECEPTOR.put(RECEPTOR_MONOTRIBUTO_PROMOVIDO, "Monotributo Trabajador Independiente Promovido");
        CONDICIONES_RECEPTOR.put(RECEPTOR_EXENTO, "IVA Sujeto Exento");
        CONDICIONES_RECEPTOR.put(RECEPTOR_NO_ALCANZADO, "IVA No Alcanzado");
        CONDICIONES_RECEPTOR.put(RECEPTOR_NO_CATEGORIZADO, "Sujeto No Categorizado");
    }

    // ---------- Documento del cliente ----------
    public static final int DOC_CUIT = 80;
    public static final int DOC_DNI = 96;
    public static final int DOC_SIN_IDENTIFICAR = 99;

    // ---------- Tipos de comprobante ----------
    public static final int FACTURA_A = 1;
    public static final int NOTA_CREDITO_A = 3;
    public static final int FACTURA_B = 6;
    public static final int NOTA_CREDITO_B = 8;
    public static final int FACTURA_C = 11;
    public static final int NOTA_CREDITO_C = 13;

    /** Alícuotas de IVA (en %) y su código en ARCA. */
    private static final Map<BigDecimal, Integer> ALICUOTAS = new TreeMap<>();

    static {
        ALICUOTAS.put(new BigDecimal("0"), 3);
        ALICUOTAS.put(new BigDecimal("2.5"), 9);
        ALICUOTAS.put(new BigDecimal("5"), 8);
        ALICUOTAS.put(new BigDecimal("10.5"), 4);
        ALICUOTAS.put(new BigDecimal("21"), 5);
        ALICUOTAS.put(new BigDecimal("27"), 6);
    }

    public static final double IVA_POR_DEFECTO = 21;

    public static boolean esCondicionEmisor(String condicion) {
        return RESPONSABLE_INSCRIPTO.equals(condicion) || MONOTRIBUTO.equals(condicion);
    }

    public static boolean esCondicionReceptor(Integer condicion) {
        return condicion != null && CONDICIONES_RECEPTOR.containsKey(condicion);
    }

    /** Monotributistas (de cualquier tipo): un Responsable Inscripto les hace Factura A. */
    public static boolean esMonotributo(int condicionReceptor) {
        return condicionReceptor == RECEPTOR_MONOTRIBUTO || condicionReceptor == RECEPTOR_MONOTRIBUTO_SOCIAL
                || condicionReceptor == RECEPTOR_MONOTRIBUTO_PROMOVIDO;
    }

    /**
     * Factura que corresponde según quién vende y a quién.
     * - Monotributo: siempre Factura C.
     * - Responsable Inscripto: Factura A a otro Responsable Inscripto o a un monotributista;
     *   Factura B a consumidor final, exento, no alcanzado o no categorizado.
     */
    public static int tipoFactura(String condicionEmisor, int condicionReceptor) {
        if (MONOTRIBUTO.equals(condicionEmisor)) {
            return FACTURA_C;
        }
        if (!RESPONSABLE_INSCRIPTO.equals(condicionEmisor)) {
            throw new IllegalArgumentException("Falta la condición frente al IVA del negocio");
        }
        return condicionReceptor == RECEPTOR_RESPONSABLE_INSCRIPTO || esMonotributo(condicionReceptor) ? FACTURA_A : FACTURA_B;
    }

    /** La nota de crédito que anula una factura del tipo dado. */
    public static int notaCreditoDe(int tipoFactura) {
        return switch (tipoFactura) {
            case FACTURA_A -> NOTA_CREDITO_A;
            case FACTURA_B -> NOTA_CREDITO_B;
            case FACTURA_C -> NOTA_CREDITO_C;
            default -> throw new IllegalArgumentException("No es una factura: " + tipoFactura);
        };
    }

    public static boolean esNotaCredito(int tipo) {
        return tipo == NOTA_CREDITO_A || tipo == NOTA_CREDITO_B || tipo == NOTA_CREDITO_C;
    }

    public static String letra(int tipo) {
        return switch (tipo) {
            case FACTURA_A, NOTA_CREDITO_A -> "A";
            case FACTURA_B, NOTA_CREDITO_B -> "B";
            case FACTURA_C, NOTA_CREDITO_C -> "C";
            default -> "?";
        };
    }

    /** "Factura B", "Nota de crédito A"... */
    public static String nombre(int tipo) {
        return (esNotaCredito(tipo) ? "Nota de crédito " : "Factura ") + letra(tipo);
    }

    /** En las facturas A el IVA va discriminado; en las C no hay IVA (el monotributista no lo cobra). */
    public static boolean discriminaIva(int tipo) {
        return !"C".equals(letra(tipo));
    }

    /** CUIT o CUIL válido: 11 dígitos con el dígito verificador correcto. */
    public static boolean cuitValido(String cuit) {
        if (cuit == null || !cuit.matches("\\d{11}")) {
            return false;
        }
        int[] pesos = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
        int suma = 0;
        for (int i = 0; i < 10; i++) {
            suma += (cuit.charAt(i) - '0') * pesos[i];
        }
        int resto = 11 - (suma % 11);
        int verificador = resto == 11 ? 0 : resto == 10 ? 9 : resto;
        return verificador == cuit.charAt(10) - '0';
    }

    /** Deja solo los dígitos ("20-12345678-6" → "20123456786"). */
    public static String soloDigitos(String texto) {
        return texto == null ? "" : texto.replaceAll("\\D", "");
    }

    public static boolean alicuotaValida(Double porcentaje) {
        return porcentaje != null && ALICUOTAS.containsKey(normalizar(porcentaje));
    }

    public static int codigoAlicuota(double porcentaje) {
        Integer codigo = ALICUOTAS.get(normalizar(porcentaje));
        if (codigo == null) {
            throw new IllegalArgumentException("Alícuota de IVA no válida: " + porcentaje + "%");
        }
        return codigo;
    }

    private static BigDecimal normalizar(double porcentaje) {
        BigDecimal b = BigDecimal.valueOf(porcentaje).stripTrailingZeros();
        return b.scale() < 0 ? b.setScale(0) : b;
    }

    /** Un renglón para el desglose: lo que se cobró (IVA incluido) y su alícuota. */
    public record Renglon(double subtotal, double iva) {
    }

    /** Base e IVA de una alícuota. */
    public record AlicuotaIva(int codigo, double porcentaje, double base, double importe) {
    }

    /** Importes de un comprobante: total = neto + iva. */
    public record Importes(double total, double neto, double iva, List<AlicuotaIva> alicuotas) {
    }

    /**
     * Separa el total cobrado (precios con IVA incluido) en neto e IVA por alícuota.
     * El descuento de la venta se reparte entre las alícuotas en proporción a lo que suma cada una;
     * la última se lleva los centavos del redondeo, así la suma da exactamente el total.
     * Sin discriminar (Factura C) todo es neto.
     */
    public static Importes desglosar(List<Renglon> renglones, double total, boolean discriminar) {
        BigDecimal tot = plata(total);
        if (!discriminar) {
            return new Importes(tot.doubleValue(), tot.doubleValue(), 0, List.of());
        }
        Map<BigDecimal, BigDecimal> porAlicuota = new TreeMap<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Renglon r : renglones) {
            BigDecimal pct = normalizar(r.iva());
            codigoAlicuota(r.iva()); // valida
            BigDecimal sub = plata(r.subtotal());
            porAlicuota.merge(pct, sub, BigDecimal::add);
            subtotal = subtotal.add(sub);
        }
        if (porAlicuota.isEmpty()) {
            porAlicuota.put(normalizar(IVA_POR_DEFECTO), tot);
            subtotal = tot;
        }

        List<AlicuotaIva> alicuotas = new ArrayList<>();
        BigDecimal neto = BigDecimal.ZERO;
        BigDecimal iva = BigDecimal.ZERO;
        BigDecimal repartido = BigDecimal.ZERO;
        int i = 0;
        for (Map.Entry<BigDecimal, BigDecimal> e : porAlicuota.entrySet()) {
            boolean ultima = ++i == porAlicuota.size();
            BigDecimal totalAlicuota;
            if (ultima) {
                totalAlicuota = tot.subtract(repartido);
            } else if (subtotal.signum() == 0) {
                totalAlicuota = BigDecimal.ZERO;
            } else {
                totalAlicuota = e.getValue().multiply(tot).divide(subtotal, 2, RoundingMode.HALF_UP);
            }
            repartido = repartido.add(totalAlicuota);
            BigDecimal factor = BigDecimal.ONE.add(e.getKey().movePointLeft(2));
            BigDecimal base = totalAlicuota.divide(factor, 2, RoundingMode.HALF_UP);
            BigDecimal importe = totalAlicuota.subtract(base);
            neto = neto.add(base);
            iva = iva.add(importe);
            alicuotas.add(new AlicuotaIva(codigoAlicuota(e.getKey().doubleValue()), e.getKey().doubleValue(),
                    base.doubleValue(), importe.doubleValue()));
        }
        return new Importes(tot.doubleValue(), neto.doubleValue(), iva.doubleValue(), alicuotas);
    }

    private static BigDecimal plata(double valor) {
        return BigDecimal.valueOf(valor).setScale(2, RoundingMode.HALF_UP);
    }
}
