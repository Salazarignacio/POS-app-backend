package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.ClienteDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.model.Cliente;
import com.salazarignacio.pos.model.Movimiento;
import java.sql.SQLException;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ClienteService {

    private final ClienteDAO clienteDAO;
    private final VentaService ventaService;

    private final TurnoDAO turnoDAO;

    private final PermisoService permisos;

    public ClienteService(ClienteDAO clienteDAO, VentaService ventaService, TurnoDAO turnoDAO,
            PermisoService permisos) {
        this.clienteDAO = clienteDAO;
        this.ventaService = ventaService;
        this.turnoDAO = turnoDAO;
        this.permisos = permisos;
    }

    public List<Cliente> listar() {
        try {
            return clienteDAO.leerTodos();
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los clientes: " + e.getMessage(), e);
        }
    }

    public Cliente buscar(long id) {
        try {
            Cliente c = clienteDAO.leer(id);
            if (c == null) {
                throw new IllegalArgumentException("No existe el cliente " + id);
            }
            return c;
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el cliente: " + e.getMessage(), e);
        }
    }

    /**
     * Crea un cliente de fiado, según los permisos del rol (puede pedir autorización): si no, alguien podría
     * inventar un cliente, fiarle mercadería y que la deuda nunca se cobre. El límite de crédito solo lo fija
     * quien puede editar clientes.
     */
    public Cliente crear(Cliente c, String usuario, String rol) {
        limpiar(c);
        c.setCreadoPor(usuario);
        if (!permisos.permitido(rol, Accion.CLIENTE_EDITAR)) {
            c.setLimite(null);
        }
        c.setAutorizadoPor(permisos.exigir(rol, c.getAutorizacion(), PermisoService.Requisito.de(
                Accion.CLIENTE_CREAR, "cliente nuevo de fiado (" + c.getNombre() + ")")));
        try {
            clienteDAO.crear(c, ventaService.ahora());
            return clienteDAO.leer(c.getId());
        } catch (SQLException e) {
            throw new RuntimeException("Error al crear el cliente: " + e.getMessage(), e);
        }
    }

    public Cliente actualizar(long id, Cliente c) {
        limpiar(c);
        try {
            if (!clienteDAO.actualizar(id, c)) {
                throw new IllegalArgumentException("No existe el cliente " + id);
            }
            return clienteDAO.leer(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al actualizar el cliente: " + e.getMessage(), e);
        }
    }

    /** Solo se puede borrar un cliente que no debe nada, para no perder deudas por error. */
    public void eliminar(long id) {
        Cliente c = buscar(id);
        if (c.getSaldo() > 0.009) {
            throw new IllegalArgumentException(c.getNombre() + " todavía debe $" + Math.round(c.getSaldo())
                    + ". Registrá el pago antes de borrarlo.");
        }
        try {
            clienteDAO.eliminar(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al borrar el cliente: " + e.getMessage(), e);
        }
    }

    public List<Movimiento> movimientos(long id) {
        buscar(id);
        try {
            return clienteDAO.leerMovimientos(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer la cuenta: " + e.getMessage(), e);
        }
    }

    /**
     * Registra un pago (total o parcial) y devuelve el cliente con el saldo actualizado.
     * Si quien cobra tiene la caja abierta, el pago queda en su turno (y si fue en efectivo, suma a su caja).
     */
    public Cliente registrarPago(long id, Movimiento pago, String usuario) {
        buscar(id);
        if (pago == null || pago.getMonto() == null || pago.getMonto() <= 0) {
            throw new IllegalArgumentException("El monto del pago tiene que ser mayor a cero");
        }
        Movimiento m = new Movimiento();
        m.setClienteId(id);
        m.setFecha(ventaService.ahora());
        m.setTipo(Movimiento.PAGO);
        m.setMonto(Math.round(pago.getMonto() * 100.0) / 100.0);
        m.setNota(recortar(pago.getNota(), 200));
        m.setMedioPago(MedioPago.validarAlCobrar(pago.getMedioPago()));
        m.setUsuario(usuario);
        try {
            // El pago entra al único cajón: se anota en la caja abierta, aunque sea de otro usuario
            Turno turno = turnoDAO.abierto();
            m.setTurnoId(turno == null ? null : turno.getId());
            clienteDAO.registrarMovimiento(m);
            return clienteDAO.leer(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar el pago: " + e.getMessage(), e);
        }
    }

    private void limpiar(Cliente c) {
        if (c == null || c.getNombre() == null || c.getNombre().isBlank()) {
            throw new IllegalArgumentException("El cliente necesita un nombre");
        }
        if (c.getLimite() != null) {
            if (c.getLimite() < 0) {
                throw new IllegalArgumentException("El límite de crédito no puede ser negativo");
            }
            c.setLimite(Math.round(c.getLimite() * 100.0) / 100.0);
        }
        c.setNombre(recortar(c.getNombre().trim().replaceAll("\\s+", " "), 100));
        String tel = c.getTelefono() == null ? "" : c.getTelefono().replaceAll("[^0-9+]", "");
        c.setTelefono(tel.isEmpty() ? null : recortar(tel, 40));
    }

    private static String recortar(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
