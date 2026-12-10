package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.model.CajaMovimiento;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Turnos de caja. Cada usuario abre su turno con el efectivo inicial, vende, puede registrar retiros
 * e ingresos de plata, y al cerrar cuenta el efectivo. El sistema calcula cuánto efectivo debería haber:
 *
 *   inicial + ventas en efectivo + cobros de fiado en efectivo + ingresos - retiros
 *
 * Lo que se cobra con débito, crédito, transferencia o QR no está en el cajón: se muestra aparte.
 *
 * Fondo de caja (opcional, lo fija el administrador): el efectivo que queda en el cajón para el cambio. Con fondo,
 * el "inicial" del cálculo es el fondo y no lo que declara el cajero: si declarara menos de lo que hay para
 * quedarse con la diferencia, igual aparece como faltante al cerrar. Lo que contó al abrir queda guardado, y si
 * no coincide con el fondo, el administrador ve la diferencia de apertura.
 */
@Service
public class TurnoService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    private final TurnoDAO dao;
    private final PermisoService permisos;

    public TurnoService(TurnoDAO dao, PermisoService permisos) {
        this.dao = dao;
        this.permisos = permisos;
    }

    /** Turno abierto del usuario con su resumen, o null si no tiene la caja abierta. */
    public Turno actual(String usuario) {
        try {
            Turno abierto = dao.abiertoDe(usuario);
            return abierto == null ? null : completar(dao.leer(abierto.getId()));
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer la caja: " + e.getMessage(), e);
        }
    }

    // synchronized: dos usuarios abriendo a la vez no pueden quedar los dos con la caja abierta
    public synchronized Turno abrir(String usuario, Double montoInicial) {
        if (montoInicial == null || montoInicial < 0) {
            throw new IllegalArgumentException("Indicá con cuánto efectivo empieza la caja (puede ser 0)");
        }
        try {
            Turno abierta = dao.abierto();
            if (abierta != null) {
                if (usuario.equals(abierta.getUsuario())) {
                    throw new IllegalArgumentException("Ya tenés la caja abierta");
                }
                // Un solo cajón: primero se cierra (contando) la caja que está abierta
                throw new CajaOcupadaException(abierta.getUsuario());
            }
            Turno t = new Turno();
            t.setUsuario(usuario);
            t.setApertura(ahora());
            Double fondo = dao.fondo();
            if (fondo != null) {
                t.setMontoInicial(fondo);
                t.setMontoDeclarado(redondear(montoInicial));
            } else {
                t.setMontoInicial(redondear(montoInicial));
            }
            dao.abrir(t);
            return completar(t);
        } catch (SQLException e) {
            throw new RuntimeException("Error al abrir la caja: " + e.getMessage(), e);
        }
    }

    /**
     * Retiro o ingreso de efectivo en el turno abierto del usuario.
     * Retirar depende de los permisos del rol (puede pedir autorización, o tenerla hasta un tope): si no,
     * un retiro inventado taparía la plata que falta. Ingresar efectivo no necesita autorización.
     */
    public Turno registrarMovimiento(String usuario, CajaMovimiento datos, String rol) {
        if (datos == null || datos.getMonto() == null || datos.getMonto() <= 0) {
            throw new IllegalArgumentException("El monto tiene que ser mayor a cero");
        }
        String tipo = datos.getTipo() == null ? "" : datos.getTipo().trim().toUpperCase();
        if (!tipo.equals(CajaMovimiento.RETIRO) && !tipo.equals(CajaMovimiento.INGRESO)) {
            throw new IllegalArgumentException("El movimiento tiene que ser RETIRO o INGRESO");
        }
        String autorizadoPor = null;
        if (tipo.equals(CajaMovimiento.RETIRO)) {
            double monto = redondear(datos.getMonto());
            autorizadoPor = permisos.exigir(rol, datos.getAutorizacion(), new PermisoService.Requisito(
                    Accion.CAJA_RETIRO, monto, "retiro de $" + (monto == Math.rint(monto)
                            ? String.valueOf((long) monto) : String.format("%.2f", monto))));
        }
        try {
            Turno t = dao.abiertoDe(usuario);
            if (t == null) {
                throw new CajaCerradaException();
            }
            CajaMovimiento m = new CajaMovimiento();
            m.setTurnoId(t.getId());
            m.setFecha(ahora());
            m.setTipo(tipo);
            m.setMonto(redondear(datos.getMonto()));
            m.setNota(recortar(datos.getNota()));
            m.setUsuario(usuario);
            m.setAutorizadoPor(autorizadoPor);
            dao.agregarMovimiento(m);
            return completar(dao.leer(t.getId()));
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar el movimiento: " + e.getMessage(), e);
        }
    }

    /** Cierra el turno abierto del usuario con el efectivo contado. */
    public Turno cerrarActual(String usuario, Double contado, String nota) {
        try {
            Turno t = dao.abiertoDe(usuario);
            if (t == null) {
                throw new IllegalArgumentException("No tenés la caja abierta");
            }
            return cerrar(t.getId(), contado, nota, usuario);
        } catch (SQLException e) {
            throw new RuntimeException("Error al cerrar la caja: " + e.getMessage(), e);
        }
    }

    /** Cierra cualquier turno abierto (un administrador, si un cajero se fue sin cerrar). Null si no existe. */
    public Turno cerrar(long id, Double contado, String nota, String cerradoPor) {
        if (contado == null || contado < 0) {
            throw new IllegalArgumentException("Indicá cuánto efectivo hay en la caja");
        }
        try {
            Turno t = dao.leer(id);
            if (t == null) {
                return null;
            }
            if (!dao.cerrar(id, ahora(), redondear(contado), recortar(nota), cerradoPor)) {
                throw new IllegalArgumentException("Esa caja ya estaba cerrada");
            }
            return completar(dao.leer(id));
        } catch (SQLException e) {
            throw new RuntimeException("Error al cerrar la caja: " + e.getMessage(), e);
        }
    }

    public Turno buscar(long id) {
        try {
            Turno t = dao.leer(id);
            return t == null ? null : completar(t);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer la caja: " + e.getMessage(), e);
        }
    }

    /** Turnos abiertos entre dos días (ambos incluidos) y los que siguen abiertos. */
    public List<Turno> listar(LocalDate desde, LocalDate hasta) {
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' es posterior a 'hasta'");
        }
        try {
            List<Turno> lista = dao.leerEntre(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
            lista.forEach(TurnoService::completar);
            return lista;
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer las cajas: " + e.getMessage(), e);
        }
    }

    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    /** Calcula totales, efectivo esperado y diferencia a partir de lo que cargó el DAO. */
    static Turno completar(Turno t) {
        double totalVentas = 0;
        int cantidad = 0;
        for (var e : t.getVentasPorMedio().entrySet()) {
            // Las ventas fiadas no son plata cobrada: se muestran pero no suman al total cobrado
            if (!MedioPago.FIADO.equals(e.getKey())) {
                totalVentas += e.getValue();
            }
            cantidad += t.getCantidadPorMedio().getOrDefault(e.getKey(), 0);
        }
        double ingresos = 0;
        double retiros = 0;
        for (CajaMovimiento m : t.getMovimientos()) {
            if (CajaMovimiento.INGRESO.equals(m.getTipo())) {
                ingresos += m.getMonto();
            } else {
                retiros += m.getMonto();
            }
        }
        double esperado = (t.getMontoInicial() == null ? 0 : t.getMontoInicial())
                + t.getVentasPorMedio().getOrDefault(MedioPago.EFECTIVO, 0.0)
                + t.getCobrosFiadoPorMedio().getOrDefault(MedioPago.EFECTIVO, 0.0)
                + ingresos - retiros;

        t.setTotalVentas(redondear(totalVentas));
        t.setCantidadVentas(cantidad);
        t.setIngresos(redondear(ingresos));
        t.setRetiros(redondear(retiros));
        t.setEfectivoEsperado(redondear(esperado));
        t.setDiferencia(t.getMontoContado() == null ? null : redondear(t.getMontoContado() - esperado));
        t.setDiferenciaApertura(t.getMontoDeclarado() == null || t.getMontoInicial() == null
                ? null : redondear(t.getMontoDeclarado() - t.getMontoInicial()));

        double anulado = 0;
        for (var a : t.getAnulaciones()) {
            anulado += a.getMonto();
        }
        t.setCantidadAnulaciones(t.getAnulaciones().size());
        t.setMontoAnulado(redondear(anulado));
        return t;
    }

    /** Fondo de caja, o null si no se usa. */
    public Double fondo() {
        try {
            return dao.fondo();
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el fondo de caja: " + e.getMessage(), e);
        }
    }

    /** Fija el fondo de caja (null o vacío: sin fondo). Vale para las cajas que se abran desde ahora. */
    public Double guardarFondo(Double fondo) {
        if (fondo != null && (fondo < 0 || fondo.isNaN() || fondo.isInfinite())) {
            throw new IllegalArgumentException("El fondo de caja tiene que ser un monto válido (o vacío para no usarlo)");
        }
        Double valor = fondo == null ? null : redondear(fondo);
        try {
            dao.guardarFondo(valor);
            return valor;
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar el fondo de caja: " + e.getMessage(), e);
        }
    }

    private LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }

    private static String recortar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String t = texto.trim();
        return t.length() > 200 ? t.substring(0, 200) : t;
    }

    private static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
