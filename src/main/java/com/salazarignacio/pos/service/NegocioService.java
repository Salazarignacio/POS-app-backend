package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.NegocioDAO;
import com.salazarignacio.pos.model.Negocio;
import java.sql.SQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class NegocioService {

    static final int MAX_NOMBRE = 80;
    static final int MAX_DIRECCION = 150;
    static final int MAX_TELEFONO = 50;

    @Autowired
    private NegocioDAO negocioDAO;

    public Negocio leer() throws SQLException {
        return negocioDAO.leer();
    }

    /** Guarda los datos sin espacios de más. El nombre es obligatorio; dirección y teléfono vacíos no se imprimen. */
    public Negocio guardar(Negocio datos) throws SQLException {
        if (datos == null) {
            throw new IllegalArgumentException("Faltan los datos del negocio");
        }
        String nombre = limpiar(datos.getNombre(), MAX_NOMBRE, "El nombre");
        if (nombre == null) {
            throw new IllegalArgumentException("Escribí el nombre del negocio");
        }
        Negocio negocio = new Negocio(nombre,
                limpiar(datos.getDireccion(), MAX_DIRECCION, "La dirección"),
                limpiar(datos.getTelefono(), MAX_TELEFONO, "El teléfono"));
        negocioDAO.guardar(negocio);
        return negocio;
    }

    /** Texto sin espacios de más, o null si quedó vacío. */
    private static String limpiar(String texto, int maximo, String campo) {
        if (texto == null) {
            return null;
        }
        String limpio = texto.trim().replaceAll("\s+", " ");
        if (limpio.isEmpty()) {
            return null;
        }
        if (limpio.length() > maximo) {
            throw new IllegalArgumentException(campo + " puede tener hasta " + maximo + " caracteres");
        }
        return limpio;
    }
}
