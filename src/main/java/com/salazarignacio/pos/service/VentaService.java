package com.salazarignacio.pos.service;

import com.salazarignacio.pos.arca.Fiscal;
import com.salazarignacio.pos.dao.ClienteDAO;
import com.salazarignacio.pos.dao.TurnoDAO;
import com.salazarignacio.pos.model.Accion;
import com.salazarignacio.pos.model.Anulacion;
import com.salazarignacio.pos.model.Cliente;
import com.salazarignacio.pos.model.MedioPago;
import com.salazarignacio.pos.model.Turno;
import com.salazarignacio.pos.dao.VentaDAO;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.model.VentaItem;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class VentaService {

    // La hora de la venta es la de Argentina aunque el servidor esté en otra zona
    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    private final VentaDAO ventaDAO;
    private final ClienteDAO clienteDAO;
    private final TurnoDAO turnoDAO;
    private final PermisoService permisos;

    // Como mucho se guardan estas anulaciones por venta (protege la base de un pedido malicioso)
    private static final int MAX_ANULACIONES = 200;
    // Tope de cantidad por renglón (unidades o kilos), para frenar un número cargado de más por error
    private static final double MAX_CANTIDAD = 100_000;

    public VentaService(VentaDAO ventaDAO, ClienteDAO clienteDAO, TurnoDAO turnoDAO,
            PermisoService permisos) {
        this.ventaDAO = ventaDAO;
        this.clienteDAO = clienteDAO;
        this.turnoDAO = turnoDAO;
        this.permisos = permisos;
    }

    /**
     * Valida la venta, recalcula los importes en el servidor y la registra en la caja abierta
     * del usuario. Sin caja abierta no se puede vender (CajaCerradaException).
     *
     * Control contra robos: cobrar algo por debajo del precio de lista, aplicar un descuento, vender algo
     * que no está en el catálogo o fiar por encima del límite depende de los permisos del rol: puede estar
     * permitido, pedir autorización (AutorizacionRequeridaException) o no estar permitido (SinPermisoException).
     * Cada renglón guarda el precio de lista, y la venta, quién autorizó.
     *
     * Productos por peso: la cantidad va en kilos (hasta 3 decimales) y el precio es por kilo. El cajero solo
     * carga el peso; el importe se calcula acá y el precio por kilo pasa por el mismo control que cualquier otro.
     * Los demás productos se venden por unidad entera.
     */
    public Venta registrar(Venta venta, String rol) {
        if (venta == null || venta.getItems() == null || venta.getItems().isEmpty()) {
            throw new IllegalArgumentException("La venta no tiene productos");
        }

        Set<Long> porPeso = productosPorPeso(venta);
        Map<Long, Double> ivas = alicuotasIva(venta);
        double subtotal = 0;
        int articulos = 0;
        for (VentaItem item : venta.getItems()) {
            if (item.getArticulo() == null || item.getArticulo().isBlank()) {
                throw new IllegalArgumentException("Hay un producto sin nombre en la venta");
            }
            if (item.getCantidad() == null || item.getCantidad() <= 0 || item.getCantidad() > MAX_CANTIDAD) {
                throw new IllegalArgumentException("Cantidad inválida para " + item.getArticulo());
            }
            boolean pesado = item.getProductoId() != null && porPeso.contains(item.getProductoId());
            item.setPorPeso(pesado);
            // IVA del catálogo (lo que no está en el catálogo va al 21 %)
            item.setIva(item.getProductoId() == null ? null : ivas.get(item.getProductoId()));
            if (item.getIva() == null) {
                item.setIva(Fiscal.IVA_POR_DEFECTO);
            }
            if (pesado) {
                // Hasta el gramo
                item.setCantidad(Math.round(item.getCantidad() * 1000.0) / 1000.0);
                if (item.getCantidad() <= 0) {
                    throw new IllegalArgumentException("Peso inválido para " + item.getArticulo());
                }
            } else if (item.getCantidad() != Math.rint(item.getCantidad())) {
                throw new IllegalArgumentException("La cantidad de " + item.getArticulo()
                        + " tiene que ser un número entero (no se vende por peso)");
            }
            if (item.getPrecioUnitario() == null || item.getPrecioUnitario() < 0) {
                throw new IllegalArgumentException("Precio inválido para " + item.getArticulo());
            }
            double sub = redondear(item.getPrecioUnitario() * item.getCantidad());
            item.setSubtotal(sub);
            subtotal += sub;
            // Un producto pesado cuenta como un artículo, pese lo que pese
            articulos += pesado ? 1 : item.getCantidad().intValue();
        }

        double descuento = venta.getDescuento() == null ? 0 : Math.max(0, venta.getDescuento());
        descuento = Math.min(descuento, subtotal);

        venta.setFecha(LocalDateTime.now(ZONA).withNano(0));
        venta.setSubtotal(redondear(subtotal));
        venta.setDescuento(redondear(descuento));
        venta.setTotal(redondear(subtotal - descuento));
        venta.setCantidadArticulos(articulos);
        // La caja se mira antes que los permisos: una autorización sirve una sola vez y no tiene que
        // gastarse en una venta que igual no se iba a poder registrar
        try {
            if (venta.getUsuario() == null || turnoDAO.abiertoDe(venta.getUsuario()) == null) {
                throw new CajaCerradaException();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer la caja: " + e.getMessage(), e);
        }
        controlarPrecios(venta, rol, motivoLimite(venta));
        venta.setAnulaciones(limpiarAnulaciones(venta));

        // Una venta fiada no se cobra en el momento: su medio es siempre FIADO
        venta.setMedioPago(venta.getClienteId() != null ? MedioPago.FIADO : MedioPago.validarAlCobrar(venta.getMedioPago()));
        // El número de operación solo tiene sentido en los pagos que pasan por un banco o billetera
        venta.setOperacion(MedioPago.EFECTIVO.equals(venta.getMedioPago()) || MedioPago.FIADO.equals(venta.getMedioPago())
                ? null : limpiarOperacion(venta.getOperacion()));

        try {
            Turno turno = venta.getUsuario() == null ? null : turnoDAO.abiertoDe(venta.getUsuario());
            if (turno == null) {
                throw new CajaCerradaException();
            }
            venta.setTurnoId(turno.getId());
            for (Anulacion a : venta.getAnulaciones()) {
                a.setTurnoId(turno.getId());
            }
            if (venta.getClienteId() != null && clienteDAO.leer(venta.getClienteId()) == null) {
                throw new IllegalArgumentException("El cliente de la venta fiada no existe");
            }
            ventaDAO.crear(venta);
            return venta;
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar la venta: " + e.getMessage(), e);
        }
    }

    /** Alícuota de IVA de cada producto de la venta, según el catálogo. */
    private Map<Long, Double> alicuotasIva(Venta venta) {
        try {
            return ventaDAO.alicuotasIva(venta.getItems().stream()
                    .filter(Objects::nonNull)
                    .map(VentaItem::getProductoId).filter(Objects::nonNull).distinct().toList());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los productos: " + e.getMessage(), e);
        }
    }

    /** De los productos de la venta, los que se venden por kilo (según el catálogo, no lo que mande la app). */
    private Set<Long> productosPorPeso(Venta venta) {
        try {
            return ventaDAO.productosPorPeso(venta.getItems().stream()
                    .filter(Objects::nonNull)
                    .map(VentaItem::getProductoId).filter(Objects::nonNull).distinct().toList());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los productos: " + e.getMessage(), e);
        }
    }

    /**
     * Venta fiada: si con esta compra el cliente pasa su límite de crédito, devuelve el motivo para pedir
     * autorización. Null si no hay límite o no lo pasa.
     */
    private String motivoLimite(Venta venta) {
        if (venta.getClienteId() == null) {
            return null;
        }
        Cliente cliente;
        try {
            cliente = clienteDAO.leer(venta.getClienteId());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el cliente: " + e.getMessage(), e);
        }
        if (cliente == null) {
            throw new IllegalArgumentException("El cliente de la venta fiada no existe");
        }
        if (cliente.getLimite() == null) {
            return null;
        }
        double deuda = redondear((cliente.getSaldo() == null ? 0 : cliente.getSaldo()) + venta.getTotal());
        if (deuda <= cliente.getLimite() + 0.005) {
            return null;
        }
        return cliente.getNombre() + " quedaría debiendo $" + formato(deuda) + " (límite $" + formato(cliente.getLimite()) + ")";
    }

    /**
     * Completa el precio de lista de cada renglón y controla los permisos del que vende (ver PermisoService):
     * cobrar de menos o descontar (con el porcentaje total como valor para el tope), vender algo fuera del
     * catálogo y fiar por encima del límite del cliente.
     */
    private void controlarPrecios(Venta venta, String rol, String motivoLimite) {
        Map<Long, Double> lista;
        try {
            lista = ventaDAO.preciosDeLista(venta.getItems().stream()
                    .map(VentaItem::getProductoId).filter(Objects::nonNull).distinct().toList());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los precios: " + e.getMessage(), e);
        }

        List<String> rebajas = new ArrayList<>();
        List<String> fuera = new ArrayList<>();
        double mayorRebaja = 0;
        for (VentaItem item : venta.getItems()) {
            Double precioLista = item.getProductoId() == null ? null : lista.get(item.getProductoId());
            item.setPrecioLista(precioLista);
            if (precioLista == null) {
                // Con precio y cantidad: quien autoriza decide sobre el importe, no solo sobre el nombre
                fuera.add(item.getArticulo() + " a $" + formato(item.getPrecioUnitario())
                        + (item.getCantidad() == 1 ? "" : " (" + formato(item.getCantidad()) + " u.)"));
            } else if (item.getPrecioUnitario() < precioLista - 0.005) {
                rebajas.add(item.getArticulo() + " a $" + formato(item.getPrecioUnitario())
                        + " (lista $" + formato(precioLista) + ")");
                mayorRebaja = Math.max(mayorRebaja, 1 - item.getPrecioUnitario() / precioLista);
            }
        }
        double descuento = venta.getSubtotal() > 0 ? venta.getDescuento() / venta.getSubtotal() : 0;
        if (venta.getDescuento() > 0) {
            rebajas.add("descuento de $" + formato(venta.getDescuento()));
        }

        List<PermisoService.Requisito> requisitos = new ArrayList<>();
        if (!rebajas.isEmpty()) {
            // Un renglón rebajado más un descuento general se acumulan: 10 % y 10 % es 19 %
            double porcentaje = Math.round((1 - (1 - mayorRebaja) * (1 - descuento)) * 10000.0) / 100.0;
            requisitos.add(new PermisoService.Requisito(Accion.VENTA_DESCUENTO, porcentaje,
                    String.join("; ", rebajas) + " (" + formato(porcentaje) + " % menos)"));
        }
        if (!fuera.isEmpty()) {
            requisitos.add(PermisoService.Requisito.de(Accion.VENTA_FUERA_CATALOGO,
                    String.join(", ", fuera) + (fuera.size() == 1 ? " no está" : " no están") + " en el catálogo"));
        }
        if (motivoLimite != null) {
            requisitos.add(PermisoService.Requisito.de(Accion.FIADO_SOBRE_LIMITE, motivoLimite));
        }

        venta.setAutorizadoPor(requisitos.isEmpty() ? null : permisos.exigir(rol, venta.getAutorizacion(), requisitos));
    }

    static String limpiarOperacion(String operacion) {
        if (operacion == null || operacion.isBlank()) {
            return null;
        }
        String o = operacion.trim().replaceAll("\\s+", " ");
        return o.length() > 40 ? o.substring(0, 40) : o;
    }

    /** Las anulaciones las manda la app: se validan y se completan acá (usuario, fecha, monto). */
    private List<Anulacion> limpiarAnulaciones(Venta venta) {
        List<Anulacion> limpias = new ArrayList<>();
        if (venta.getAnulaciones() == null) {
            return limpias;
        }
        for (Anulacion a : venta.getAnulaciones()) {
            if (limpias.size() >= MAX_ANULACIONES) {
                break;
            }
            Anulacion limpia = Anulacion.desdeCarrito(a, Anulacion.QUITADO, venta.getUsuario(), venta.getFecha());
            if (limpia != null) {
                limpias.add(limpia);
            }
        }
        return limpias;
    }

    private static String formato(double valor) {
        return valor == Math.rint(valor) ? String.valueOf((long) valor) : String.format("%.2f", valor);
    }

    /** Ventas entre dos días, ambos incluidos. */
    public List<Venta> listar(LocalDate desde, LocalDate hasta) {
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' es posterior a 'hasta'");
        }
        try {
            return ventaDAO.leerEntre(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer las ventas: " + e.getMessage(), e);
        }
    }

    public LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }

    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
