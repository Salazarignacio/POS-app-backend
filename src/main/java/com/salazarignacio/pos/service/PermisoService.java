package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.PermisoDAO;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.model.EstadoPermiso;
import com.salazarignacio.pos.model.Permiso;
import com.salazarignacio.pos.model.Usuario;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Permisos configurables por rol. El administrador puede todo, siempre. Para cajeros y encargados,
 * cada acción (ver Accion) está PERMITIDA, CON AUTORIZACIÓN o NO permitida, según lo que haya elegido
 * el administrador (o el valor por defecto de la acción).
 *
 * Reglas para autorizar en la caja:
 * - un administrador autoriza cualquier cosa;
 * - un encargado autoriza solo lo que él mismo tiene PERMITIDO (y dentro de su tope, si lo hay);
 * - se controla al usar la autorización, con los permisos de ese momento.
 */
@Service
public class PermisoService {

    /** Roles que se configuran; el administrador no (puede todo). */
    public static final List<String> ROLES_CONFIGURABLES = List.of(Usuario.CAJERO, Usuario.ENCARGADO);

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    /**
     * Algo que la operación necesita: la acción, el valor a comparar con el tope (porcentaje o pesos; puede
     * ser null) y una descripción para el mensaje ("Pan a $500 (lista $1000)").
     */
    public record Requisito(Accion accion, Double valor, String detalle) {
        public static Requisito de(Accion accion, String detalle) {
            return new Requisito(accion, null, detalle);
        }
    }

    private final PermisoDAO dao;
    private final AutorizacionService autorizaciones;
    private final UsuarioService usuarios;
    // Permisos guardados, por rol y acción. null = hay que leerlos de la base.
    private volatile Map<String, Permiso> guardados;

    public PermisoService(PermisoDAO dao, AutorizacionService autorizaciones, UsuarioService usuarios) {
        this.dao = dao;
        this.autorizaciones = autorizaciones;
        this.usuarios = usuarios;
    }

    // List.of(...).contains(null) tira NullPointerException: un pedido sin rol no es configurable
    private static boolean configurable(String rol) {
        return rol != null && ROLES_CONFIGURABLES.contains(rol);
    }

    private static String clave(String rol, Accion accion) {
        return rol + ":" + accion.name();
    }

    private Map<String, Permiso> guardados() {
        Map<String, Permiso> g = guardados;
        if (g == null) {
            try {
                g = new HashMap<>();
                for (Permiso p : dao.leerTodos()) {
                    Accion a = Accion.de(p.getAccion());
                    if (a != null && configurable(p.getRol()) && EstadoPermiso.de(p.getEstado()) != null) {
                        g.put(clave(p.getRol(), a), p);
                    }
                }
            } catch (SQLException e) {
                throw new RuntimeException("Error al leer los permisos: " + e.getMessage(), e);
            }
            guardados = g;
        }
        return g;
    }

    /** El permiso que rige para un rol configurable: el guardado o, si no hay, el de por defecto. */
    public Permiso efectivo(String rol, Accion accion) {
        Permiso p = guardados().get(clave(rol, accion));
        if (p != null) {
            return p;
        }
        return new Permiso(rol, accion.name(), accion.porDefecto(rol).name(), null);
    }

    /**
     * Qué necesita el rol para hacer la acción con este valor (null si no aplica tope).
     * Un PERMITIDO con tope pasa a necesitar autorización por encima del tope.
     */
    public EstadoPermiso evaluar(String rol, Accion accion, Double valor) {
        if (Usuario.ADMIN.equals(rol)) {
            return EstadoPermiso.PERMITIDO;
        }
        if (!configurable(rol)) {
            return EstadoPermiso.NO;
        }
        Permiso p = efectivo(rol, accion);
        EstadoPermiso estado = EstadoPermiso.de(p.getEstado());
        if (estado == EstadoPermiso.PERMITIDO && accion.getTope() != null && p.getTope() != null
                && valor != null && valor > p.getTope() + 0.005) {
            return EstadoPermiso.AUTORIZACION;
        }
        return estado;
    }

    /** ¿El rol puede hacer la acción sin pedir nada? (para pantallas y tareas que no llevan autorización) */
    public boolean permitido(String rol, Accion accion) {
        return evaluar(rol, accion, null) == EstadoPermiso.PERMITIDO;
    }

    /**
     * Controla una operación. Devuelve quién la autorizó (null si no hizo falta), o tira:
     * - SinPermisoException si el rol no puede hacer alguna de las acciones;
     * - AutorizacionRequeridaException si hace falta autorización y no hay una válida de alguien que pueda darla.
     * Una sola autorización cubre todo lo que necesita la operación, y se consume.
     */
    public String exigir(String rol, String autorizacion, List<Requisito> requisitos) {
        List<Requisito> pendientes = new ArrayList<>();
        for (Requisito r : requisitos) {
            EstadoPermiso e = evaluar(rol, r.accion(), r.valor());
            if (e == EstadoPermiso.NO || (e == EstadoPermiso.AUTORIZACION && !r.accion().isAdmiteAutorizacion())) {
                throw new SinPermisoException("No tenés permiso para: " + r.accion().getDescripcion().toLowerCase()
                        + (r.detalle() == null ? "" : " (" + r.detalle() + ")") + ".");
            }
            if (e == EstadoPermiso.AUTORIZACION) {
                pendientes.add(r);
            }
        }
        if (pendientes.isEmpty()) {
            return null;
        }
        String motivo = "Hace falta autorización: " + pendientes.stream()
                .map(r -> r.detalle() == null ? r.accion().getDescripcion().toLowerCase() : r.detalle())
                .collect(Collectors.joining("; ")) + ".";
        return autorizaciones.usar(autorizacion, motivo, quien -> puedeAutorizar(quien, pendientes));
    }

    /** Variante para una sola acción. */
    public String exigir(String rol, String autorizacion, Requisito requisito) {
        return exigir(rol, autorizacion, List.of(requisito));
    }

    /** ¿Esta persona (por su rol de ahora) puede autorizar todo esto? */
    public boolean puedeAutorizar(String quien, List<Requisito> requisitos) {
        String rol = usuarios.rolActual(quien);
        if (Usuario.ADMIN.equals(rol)) {
            return true;
        }
        if (!Usuario.ENCARGADO.equals(rol)) {
            return false;
        }
        return requisitos.stream().allMatch(r -> evaluar(rol, r.accion(), r.valor()) == EstadoPermiso.PERMITIDO);
    }

    /** ¿El rol puede autorizar algo en la caja? (para el login de autorización) */
    public static boolean autoriza(String rol) {
        return Usuario.ADMIN.equals(rol) || Usuario.ENCARGADO.equals(rol);
    }

    /** Los permisos de un rol, para que la app muestre lo que corresponde: { ACCION: { estado, tope } }. */
    public Map<String, Map<String, Object>> deRol(String rol) {
        Map<String, Map<String, Object>> r = new LinkedHashMap<>();
        for (Accion a : Accion.values()) {
            Map<String, Object> p = new LinkedHashMap<>();
            if (Usuario.ADMIN.equals(rol)) {
                p.put("estado", EstadoPermiso.PERMITIDO.name());
            } else if (configurable(rol)) {
                Permiso e = efectivo(rol, a);
                p.put("estado", e.getEstado());
                if (e.getTope() != null) {
                    p.put("tope", e.getTope());
                }
            } else {
                p.put("estado", EstadoPermiso.NO.name());
            }
            r.put(a.name(), p);
        }
        return r;
    }

    /** La grilla completa para la pantalla de permisos del administrador. */
    public List<Map<String, Object>> grilla() {
        List<Map<String, Object>> filas = new ArrayList<>();
        for (Accion a : Accion.values()) {
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("accion", a.name());
            fila.put("grupo", a.getGrupo());
            fila.put("descripcion", a.getDescripcion());
            fila.put("admiteAutorizacion", a.isAdmiteAutorizacion());
            fila.put("tope", a.getTope() == null ? null : a.getTope().name());
            for (String rol : ROLES_CONFIGURABLES) {
                Permiso p = efectivo(rol, a);
                Map<String, Object> celda = new LinkedHashMap<>();
                celda.put("estado", p.getEstado());
                celda.put("tope", p.getTope());
                celda.put("porDefecto", a.porDefecto(rol).name());
                celda.put("modificadoPor", p.getModificadoPor());
                celda.put("modificadoEn", p.getModificadoEn());
                fila.put(rol, celda);
            }
            filas.add(fila);
        }
        return filas;
    }

    /** Guarda los cambios del administrador (todos o ninguno) y devuelve la grilla nueva. */
    public List<Map<String, Object>> guardar(List<Permiso> cambios, String quien) {
        if (cambios == null || cambios.isEmpty()) {
            throw new IllegalArgumentException("No hay cambios para guardar");
        }
        LocalDateTime ahora = LocalDateTime.now(ZONA).withNano(0);
        List<Permiso> limpios = new ArrayList<>();
        for (Permiso c : cambios) {
            if (c == null || !configurable(c.getRol())) {
                throw new IllegalArgumentException("Rol inválido: solo se configuran CAJERO y ENCARGADO");
            }
            Accion a = Accion.de(c.getAccion());
            if (a == null) {
                throw new IllegalArgumentException("Acción desconocida: " + c.getAccion());
            }
            EstadoPermiso estado = EstadoPermiso.de(c.getEstado());
            if (estado == null) {
                throw new IllegalArgumentException("Estado inválido para " + a.getDescripcion());
            }
            if (estado == EstadoPermiso.AUTORIZACION && !a.isAdmiteAutorizacion()) {
                throw new IllegalArgumentException("\"" + a.getDescripcion() + "\" no se puede hacer con autorización:"
                        + " está permitido o no");
            }
            Double tope = null;
            if (a.getTope() != null && estado == EstadoPermiso.PERMITIDO && c.getTope() != null) {
                if (c.getTope() < 0) {
                    throw new IllegalArgumentException("El tope no puede ser negativo");
                }
                if (a.getTope() == Accion.Tope.PORCENTAJE && c.getTope() > 100) {
                    throw new IllegalArgumentException("El tope de descuento no puede pasar el 100 %");
                }
                tope = Math.round(c.getTope() * 100.0) / 100.0;
            }
            Permiso p = new Permiso(c.getRol(), a.name(), estado.name(), tope);
            p.setModificadoPor(quien);
            p.setModificadoEn(ahora);
            limpios.add(p);
        }
        try {
            dao.guardar(limpios);
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar los permisos: " + e.getMessage(), e);
        } finally {
            guardados = null;
        }
        return grilla();
    }

    /** Vuelve todos los permisos a los valores por defecto. */
    public List<Map<String, Object>> restablecer() {
        try {
            dao.borrarTodos();
        } catch (SQLException e) {
            throw new RuntimeException("Error al restablecer los permisos: " + e.getMessage(), e);
        } finally {
            guardados = null;
        }
        return grilla();
    }
}
