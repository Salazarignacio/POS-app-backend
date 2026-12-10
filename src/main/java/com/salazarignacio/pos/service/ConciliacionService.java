package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.ConciliacionDAO;
import com.salazarignacio.pos.model.Conciliacion;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Conciliación diaria de débito, crédito, QR y transferencias (ver Conciliacion). El administrador escribe lo que
 * le muestra el posnet o la billetera para el día y la app marca la diferencia con lo registrado. Para encontrar
 * la venta que no aparece, lista cada operación con hora, cajero, monto y número de operación.
 */
@Service
public class ConciliacionService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    private final ConciliacionDAO dao;

    public ConciliacionService(ConciliacionDAO dao) {
        this.dao = dao;
    }

    public Conciliacion dia(LocalDate fecha) {
        try {
            List<Conciliacion.Operacion> operaciones = dao.operaciones(fecha);
            Map<String, ConciliacionDAO.Real> reales = dao.reales(fecha);
            List<Conciliacion.Medio> medios = new ArrayList<>();
            for (String medio : ConciliacionDAO.MEDIOS) {
                List<Conciliacion.Operacion> delMedio = operaciones.stream().filter(o -> medio.equals(o.medio())).toList();
                double sistema = redondear(delMedio.stream().mapToDouble(Conciliacion.Operacion::monto).sum());
                int sinOperacion = (int) delMedio.stream()
                        .filter(o -> "VENTA".equals(o.tipo()) && (o.operacion() == null || o.operacion().isBlank()))
                        .count();
                ConciliacionDAO.Real real = reales.get(medio);
                medios.add(new Conciliacion.Medio(medio, sistema, delMedio.size(),
                        real == null ? null : real.monto(),
                        real == null ? null : redondear(real.monto() - sistema),
                        real == null ? null : real.usuario(),
                        real == null ? null : real.actualizado(),
                        sinOperacion, delMedio));
            }
            return new Conciliacion(fecha, medios);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer la conciliación: " + e.getMessage(), e);
        }
    }

    /** Lo que dice el posnet o la billetera para ese día y medio. Vacío (null) lo borra. */
    public Conciliacion guardar(LocalDate fecha, String medio, Double montoReal, String usuario) {
        if (fecha == null) {
            throw new IllegalArgumentException("Falta la fecha");
        }
        if (medio == null || !ConciliacionDAO.MEDIOS.contains(medio)) {
            throw new IllegalArgumentException("Medio inválido: se concilian débito, crédito, QR y transferencias");
        }
        if (montoReal != null && (montoReal < 0 || montoReal.isNaN() || montoReal.isInfinite())) {
            throw new IllegalArgumentException("Escribí un monto válido (o dejalo vacío)");
        }
        if (fecha.isAfter(LocalDate.now(ZONA))) {
            throw new IllegalArgumentException("No se puede conciliar un día que todavía no pasó");
        }
        try {
            dao.guardar(fecha, medio, montoReal == null ? null : redondear(montoReal), usuario,
                    LocalDateTime.now(ZONA).withNano(0));
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar la conciliación: " + e.getMessage(), e);
        }
        return dia(fecha);
    }

    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
