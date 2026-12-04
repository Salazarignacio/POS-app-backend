package com.salazarignacio.pos.service;

import com.salazarignacio.pos.arca.Fiscal;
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
        datosFiscales(datos, negocio);
        negocioDAO.guardar(negocio);
        return negocio;
    }

    /**
     * Datos para la factura electrónica. Se pueden dejar a medio cargar con la facturación apagada;
     * para encenderla tienen que estar completos y el CUIT tiene que ser válido.
     */
    private static void datosFiscales(Negocio datos, Negocio negocio) {
        String cuit = Fiscal.soloDigitos(datos.getCuit());
        negocio.setRazonSocial(limpiar(datos.getRazonSocial(), 120, "La razón social"));
        negocio.setCuit(cuit.isEmpty() ? null : cuit);
        negocio.setCondicionIva(datos.getCondicionIva() == null || datos.getCondicionIva().isBlank() ? null : datos.getCondicionIva());
        negocio.setIngresosBrutos(limpiar(datos.getIngresosBrutos(), 30, "Ingresos brutos"));
        negocio.setInicioActividades(datos.getInicioActividades());
        negocio.setPuntoVenta(datos.getPuntoVenta());
        negocio.setFacturacion(Boolean.TRUE.equals(datos.getFacturacion()));

        if (negocio.getCuit() != null && !Fiscal.cuitValido(negocio.getCuit())) {
            throw new IllegalArgumentException("El CUIT no es válido: revisá los 11 números");
        }
        if (negocio.getCondicionIva() != null && !Fiscal.esCondicionEmisor(negocio.getCondicionIva())) {
            throw new IllegalArgumentException("La condición frente al IVA tiene que ser Responsable Inscripto o Monotributo");
        }
        if (negocio.getPuntoVenta() != null && (negocio.getPuntoVenta() < 1 || negocio.getPuntoVenta() > 99998)) {
            throw new IllegalArgumentException("El punto de venta tiene que ser un número entre 1 y 99998");
        }
        if (negocio.getFacturacion()) {
            if (negocio.getRazonSocial() == null || negocio.getCuit() == null || negocio.getCondicionIva() == null
                    || negocio.getPuntoVenta() == null || negocio.getInicioActividades() == null) {
                throw new IllegalArgumentException("Para facturar completá razón social, CUIT, condición frente al IVA,"
                        + " inicio de actividades y punto de venta");
            }
        }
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
