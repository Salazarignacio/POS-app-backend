package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.AnulacionDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.Anulacion;
import com.salazarignacio.pos.model.Turno;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Carritos cancelados sin cobrar: se guarda cada producto que tenía, a nombre de quien lo canceló. */
@Service
public class AnulacionService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final int MAXIMO = 200;

    private final AnulacionDAO dao;
    private final TurnoDAO turnoDAO;

    public AnulacionService(AnulacionDAO dao, TurnoDAO turnoDAO) {
        this.dao = dao;
        this.turnoDAO = turnoDAO;
    }

    /** Registra un carrito cancelado. Devuelve cuántos renglones se guardaron. */
    public int registrarCancelacion(List<Anulacion> items, String usuario) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("El carrito cancelado no tiene productos");
        }
        LocalDateTime ahora = LocalDateTime.now(ZONA).withNano(0);
        try {
            Turno turno = turnoDAO.abiertoDe(usuario);
            List<Anulacion> limpias = new ArrayList<>();
            for (Anulacion a : items) {
                if (limpias.size() >= MAXIMO) {
                    break;
                }
                Anulacion limpia = Anulacion.desdeCarrito(a, Anulacion.CANCELADA, usuario, ahora);
                if (limpia != null) {
                    limpia.setTurnoId(turno == null ? null : turno.getId());
                    limpias.add(limpia);
                }
            }
            if (limpias.isEmpty()) {
                throw new IllegalArgumentException("El carrito cancelado no tiene productos válidos");
            }
            dao.crear(limpias);
            return limpias.size();
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar la cancelación: " + e.getMessage(), e);
        }
    }
}
