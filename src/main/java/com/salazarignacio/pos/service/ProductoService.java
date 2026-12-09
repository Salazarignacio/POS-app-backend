package com.salazarignacio.pos.service;

import com.salazarignacio.pos.arca.Fiscal;

import com.salazarignacio.pos.dao.ProductoDAO;
import com.salazarignacio.pos.dao.StockDAO;
import com.salazarignacio.pos.model.Producto;
import com.salazarignacio.pos.model.StockMovimiento;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class ProductoService implements GenericService<Producto> {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

    private final ProductoDAO prodDAO;
    private final StockDAO stockDAO;

    public ProductoService(ProductoDAO prodDAO, StockDAO stockDAO) {
        this.prodDAO = prodDAO;
        this.stockDAO = stockDAO;
    }

    // ----- Con registro de quién lo hizo (control de stock y precios) -----

    /** Crea el producto y registra el alta con su stock y precio iniciales. */
    public void save(Producto entity, String usuario) throws Exception {
        save(entity);
        StockMovimiento m = movimiento(entity, StockMovimiento.ALTA, usuario);
        m.setCantidad(entity.getStock());
        m.setStockAntes(0.0);
        m.setStockDespues(entity.getStock());
        m.setPrecioDespues(entity.getPrecio());
        registrar(m);
    }

    /** Actualiza el producto y, si cambió el stock o el precio, registra de cuánto a cuánto. */
    public void update(int id, Producto entity, String usuario) throws Exception {
        Producto antes = findById(id);
        update(id, entity);
        Producto despues = findById(id);
        boolean cambioStock = !Objects.equals(antes.getStock(), despues.getStock());
        boolean cambioPrecio = !Objects.equals(antes.getPrecio(), despues.getPrecio());
        if (!cambioStock && !cambioPrecio) {
            return;
        }
        StockMovimiento m = movimiento(despues, StockMovimiento.EDICION, usuario);
        double stockAntes = antes.getStock() == null ? 0 : antes.getStock();
        double stockDespues = despues.getStock() == null ? 0 : despues.getStock();
        m.setCantidad(Math.round((stockDespues - stockAntes) * 1000.0) / 1000.0);
        m.setStockAntes(stockAntes);
        m.setStockDespues(stockDespues);
        if (cambioPrecio) {
            m.setPrecioAntes(antes.getPrecio());
            m.setPrecioDespues(despues.getPrecio());
        }
        registrar(m);
    }

    /** Borra el producto y registra con cuánto stock estaba. */
    public void delete(int id, String usuario) throws Exception {
        Producto antes = findById(id);
        delete(id);
        StockMovimiento m = movimiento(antes, StockMovimiento.BAJA, usuario);
        double stock = antes.getStock() == null ? 0 : antes.getStock();
        m.setCantidad(-stock);
        m.setStockAntes(stock);
        m.setStockDespues(0.0);
        m.setPrecioAntes(antes.getPrecio());
        registrar(m);
    }

    private static StockMovimiento movimiento(Producto p, String tipo, String usuario) {
        StockMovimiento m = new StockMovimiento();
        m.setFecha(LocalDateTime.now(ZONA).withNano(0));
        m.setProductoId(p.getId());
        m.setCodigo(p.getCodigo());
        m.setArticulo(p.getArticulo());
        m.setTipo(tipo);
        m.setUsuario(usuario);
        return m;
    }

    /** El cambio ya se hizo: si el registro falla, se avisa en el log pero no se deshace. */
    private void registrar(StockMovimiento m) {
        try {
            stockDAO.registrar(m);
        } catch (SQLException e) {
            System.err.println("No se pudo registrar el movimiento de stock: " + e.getMessage());
        }
    }

    @Override
    public void save(Producto entity) throws Exception {
        if (entity == null) {
            throw new IllegalArgumentException("El producto no puede ser null");
        }

        // Validaciones obligatorias
        if (entity.getCodigo() == null || entity.getCodigo().trim().isEmpty()) {
            throw new IllegalArgumentException("El código del producto es obligatorio");
        }
        if (entity.getArticulo() == null || entity.getArticulo().trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre (artículo) del producto es obligatorio");
        }

        // Valores por defecto para campos opcionales
        if (entity.getCategoria() == null) {
            entity.setCategoria("");
        }
        if (entity.getPrecio() == null) {
            entity.setPrecio(0.0);
        }
        if (entity.getStock() == null) {
            entity.setStock(0.0);
        }

        System.out.println("Intentando guardar producto: " + entity);

        if (entity.getPrecio() < 0) {
            throw new IllegalArgumentException("El precio no puede ser negativo");
        }
        if (entity.getIva() == null) {
            entity.setIva(Fiscal.IVA_POR_DEFECTO);
        }
        validarIva(entity);
        redondearStock(entity);

        try {
            prodDAO.crear(entity);
        } catch (SQLException e) {
            System.err.println("Error SQL al crear producto: " + e.getMessage());
            throw new RuntimeException("No se pudo crear el producto", e);
        }
    }

    /** La alícuota tiene que ser una de las de ARCA (0, 2,5, 5, 10,5, 21 o 27 %). Null en una edición = no cambia. */
    private static void validarIva(Producto entity) {
        if (entity.getIva() != null && !Fiscal.alicuotaValida(entity.getIva())) {
            throw new IllegalArgumentException("El IVA tiene que ser 0, 2,5, 5, 10,5, 21 o 27 %");
        }
    }

    /** El stock admite kilos con hasta 3 decimales (productos por peso): se redondea al gramo. */
    private static void redondearStock(Producto entity) {
        if (entity.getStock() != null) {
            entity.setStock(Math.round(entity.getStock() * 1000.0) / 1000.0);
        }
    }

    @Override
    public Producto findById(int id) throws Exception {
        if (id <= 0) {
            throw new IllegalArgumentException("ID inválido");
        }

        try {
            return prodDAO.leer(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar el producto con id " + id, e);
        }
    }

    @Override
    public List<Producto> findAll() throws Exception {
        return findAll(false);
    }

    public List<Producto> findAll(boolean completo) throws Exception {
        try {
            return completo ? prodDAO.leerCatalogo() : prodDAO.leerTodos();
        } catch (SQLException e) {
            throw new RuntimeException("Error al obtener la lista de productos", e);
        }
    }

    @Override
    public void update(int id, Producto entity) throws Exception {
        if (entity == null) {
            throw new IllegalArgumentException("El producto no puede ser null");
        }
        validarIva(entity);
        redondearStock(entity);

        try {
            prodDAO.actualizar(id, entity);
        } catch (SQLException e) {
            throw new RuntimeException("Error al actualizar el producto con id " + id, e);
        }
    }

    @Override
    public void delete(int id) throws Exception {
        if (id <= 0) {
            throw new IllegalArgumentException("ID inválido");
        }

        try {
            prodDAO.eliminar(id);
        } catch (SQLException e) {
            throw new RuntimeException("Error al eliminar el producto con id " + id, e);
        }
    }

    public List<Producto> findByCode(String code) throws Exception {
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("Código de producto inválido");
        }

        try {
            return prodDAO.leerCodigo(code.trim());
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar el producto con código " + code, e);
        }
    }

    public List<Producto> filter(String articulo, String categoria, String codigo, Long proveedorId) throws Exception {
        try {
            return prodDAO.filtrar(articulo, categoria, codigo, proveedorId);
        } catch (SQLException e) {
            throw new RuntimeException("Error al filtrar productos en el servicio", e);
        }
    }
}

