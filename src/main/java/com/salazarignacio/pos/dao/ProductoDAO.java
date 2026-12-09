package com.salazarignacio.pos.dao;

import com.salazarignacio.pos.arca.Fiscal;
import com.salazarignacio.pos.model.ImportacionProductos;
import com.salazarignacio.pos.model.Producto;
import com.salazarignacio.pos.model.StockMovimiento;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

@Repository
public class ProductoDAO implements GenericDAO<Producto> {

    @Autowired
    private DataSource dataSource;

    /** Una fila de producto (con el nombre del proveedor del LEFT JOIN). */
    private static Producto mapear(ResultSet rs) throws SQLException {
        Producto prod = new Producto(
                rs.getString("articulo"),
                rs.getString("categoria"),
                rs.getDouble("precio"),
                rs.getDouble("stock"),
                rs.getString("codigo")
        );
        prod.setId(rs.getLong("id"));
        prod.setPorPeso(rs.getBoolean("por_peso"));
        prod.setIva(rs.getDouble("iva"));
        long provId = rs.getLong("proveedor_id");
        if (!rs.wasNull()) {
            prod.setProveedorId(provId);
            prod.setProveedorNombre(rs.getString("proveedor_nombre"));
        }
        return prod;
    }

    @Override
    public void crear(Producto entity) throws Exception {
        if (entity == null) {
            throw new IllegalArgumentException("El producto no puede ser null");
        }
        String sql = "INSERT INTO producto (articulo, categoria, precio, stock, codigo, proveedor_id, por_peso, iva) VALUES (?,?,?,?,?,?,?,?)";

        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, entity.getArticulo());
            stmt.setString(2, entity.getCategoria());
            
            if (entity.getPrecio() != null) {
                stmt.setDouble(3, entity.getPrecio());
            } else {
                stmt.setDouble(3, 0.0);
            }
            
            stmt.setDouble(4, entity.getStock() != null ? entity.getStock() : 0.0);
            
            stmt.setString(5, entity.getCodigo());

            if (entity.getProveedorId() != null) {
                stmt.setLong(6, entity.getProveedorId());
            } else {
                stmt.setNull(6, java.sql.Types.BIGINT);
            }
            stmt.setBoolean(7, entity.esPorPeso());
            stmt.setDouble(8, entity.getIva() != null ? entity.getIva() : com.salazarignacio.pos.arca.Fiscal.IVA_POR_DEFECTO);

            int filasAfectadas = stmt.executeUpdate();

            if (filasAfectadas < 1) {
                throw new SQLException("No se pudo crear el producto");
            }

            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    Long idGenerado = rs.getLong(1);
                    entity.setId(idGenerado);
                } else {
                    throw new SQLException("El producto fue creado pero no se pudo obtener el ID generado");
                }
            }
        } catch (SQLException e) {
            throw new SQLException("Error al crear el producto en la base de datos", e);
        }
    }

    @Override
    public Producto leer(Integer id) throws Exception {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("ID inválido para leer producto");
        }
        String sql = "SELECT p.*, prov.nombre AS proveedor_nombre FROM producto p LEFT JOIN proveedor prov ON p.proveedor_id = prov.id WHERE p.id = ?";

        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, id);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    Producto prod = mapear(rs);
                    
                    return prod;
                } else {
                    throw new SQLException("No se encontró producto con id " + id);
                }
            }
        }
    }

    /** Los últimos 20 productos cargados (la vista inicial de Edición). */
    @Override
    public ArrayList<Producto> leerTodos() throws Exception {
        return leer(true);
    }

    /** Todo el catálogo: para conteos de stock, comparar listas de precios y el asistente. */
    public ArrayList<Producto> leerCatalogo() throws Exception {
        return leer(false);
    }

    private ArrayList<Producto> leer(boolean soloUltimos) throws Exception {
        ArrayList<Producto> productos = new ArrayList<>();
        String sql = "SELECT p.*, prov.nombre AS proveedor_nombre FROM producto p LEFT JOIN proveedor prov ON p.proveedor_id = prov.id ORDER BY p.id DESC"
                + (soloUltimos ? " LIMIT 20" : "");
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql); ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                Producto prod = mapear(rs);
                
                productos.add(prod);
            }
        } catch (SQLException e) {
            throw new SQLException("Error al leer la lista de productos: " + e.getMessage(), e);
        }
        return productos;
    }

    @Override
    public void actualizar(Integer id, Producto entity) throws Exception {

        if (id == null || id <= 0) {
            throw new IllegalArgumentException("ID inválido para actualizar producto");
        }

        if (entity == null) {
            throw new IllegalArgumentException("El producto a actualizar no puede ser null");
        }

        // Si hay un porcentaje, calculamos el nuevo precio y lo redondeamos en Java
        // para asegurar que el valor sea limpio (múltiplo de 50) y sin decimales.
        if (entity.getPorcentaje() != null) {
            Producto productoActual = leer(id);
            if (productoActual.getPrecio() != null) {
                double nuevoPrecio = productoActual.getPrecio() * (1 + entity.getPorcentaje() / 100.0);
                // Redondeo al múltiplo de 50 más cercano y eliminamos decimales
                double precioRedondeado = Math.round(nuevoPrecio / 50.0) * 50.0;
                entity.setPrecio((double) (int) precioRedondeado);
                entity.setPorcentaje(null); // Limpiamos para usar el SQL estándar de precio fijo
            }
        }

        String sql = "UPDATE producto SET articulo = ?, categoria = ?, "
                + "precio = ?, stock = ?, codigo = ?, proveedor_id = ?, por_peso = COALESCE(?, por_peso), "
                + "iva = COALESCE(?, iva) WHERE id = ?";

        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, entity.getArticulo());
            stmt.setString(2, entity.getCategoria());

            if (entity.getPrecio() != null) {
                stmt.setDouble(3, entity.getPrecio());
            } else {
                stmt.setNull(3, java.sql.Types.DOUBLE);
            }

            if (entity.getStock() != null) {
                stmt.setDouble(4, entity.getStock());
            } else {
                stmt.setNull(4, java.sql.Types.DECIMAL);
            }
            
            stmt.setString(5, entity.getCodigo());
            
            if (entity.getProveedorId() != null) {
                stmt.setLong(6, entity.getProveedorId());
            } else {
                stmt.setNull(6, java.sql.Types.BIGINT);
            }
            
            if (entity.getPorPeso() != null) {
                stmt.setBoolean(7, entity.getPorPeso());
            } else {
                stmt.setNull(7, java.sql.Types.BOOLEAN);
            }
            if (entity.getIva() != null) {
                stmt.setDouble(8, entity.getIva());
            } else {
                stmt.setNull(8, java.sql.Types.DECIMAL);
            }
            stmt.setLong(9, id);

            int filasAfectadas = stmt.executeUpdate();

            if (filasAfectadas == 0) {
                throw new SQLException("ID no encontrado " + id);
            }

        } catch (SQLException e) {
            throw new SQLException("Error al actualizar el producto con id " + id, e);
        }
    }

    @Override
    public void eliminar(Integer id) throws Exception {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("ID inválido para eliminar producto");
        }
        String sql = "DELETE FROM producto WHERE ID = ?";
        try (Connection conn = dataSource.getConnection(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, id);
            int filasAfectadas = stmt.executeUpdate();
            if (filasAfectadas == 0) {
                throw new SQLException("ID no encontrado " + id);
            }
        } catch (SQLException e) {
            throw new SQLException("Error al eliminar el producto con id " + id, e);
        }
    }

    public List<Producto> leerCodigo(String codigo) throws Exception {
        if (codigo == null || codigo.trim().isEmpty()) {
            throw new IllegalArgumentException("Codigo inválido para leer producto");
        }
        
        String busqueda = "%" + codigo.trim() + "%";
        String sql = """
            SELECT p.*, prov.nombre AS proveedor_nombre 
            FROM producto p 
            LEFT JOIN proveedor prov ON p.proveedor_id = prov.id
            WHERE p.codigo LIKE ? 
               OR p.articulo LIKE ? 
               OR p.categoria LIKE ?
            ORDER BY LENGTH(p.codigo) ASC, p.articulo ASC
            LIMIT 100
        """;

        List<Producto> productos = new ArrayList<>();

        try (Connection conn = dataSource.getConnection(); 
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            
            stmt.setString(1, busqueda);
            stmt.setString(2, busqueda);
            stmt.setString(3, busqueda);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Producto prod = mapear(rs);
                    
                    productos.add(prod);
                }
            }
            return productos;
        } catch (SQLException e) {
            throw new SQLException("Error al buscar productos por código: " + codigo, e);
        }
    }

    public List<Producto> filtrar(String articulo, String categoria, String codigo, Long proveedorId) throws Exception {
        StringBuilder sql = new StringBuilder("SELECT p.*, prov.nombre AS proveedor_nombre FROM producto p LEFT JOIN proveedor prov ON p.proveedor_id = prov.id WHERE 1=1");
        List<Object> params = new ArrayList<>();
        
        if (articulo != null && !articulo.trim().isEmpty()) {
            sql.append(" AND p.articulo LIKE ?");
            params.add("%" + articulo.trim() + "%");
        }
        if (categoria != null && !categoria.trim().isEmpty()) {
            sql.append(" AND p.categoria LIKE ?");
            params.add("%" + categoria.trim() + "%");
        }
        if (codigo != null && !codigo.trim().isEmpty()) {
            sql.append(" AND p.codigo LIKE ?");
            params.add("%" + codigo.trim() + "%");
        }
        if (proveedorId != null) {
            sql.append(" AND p.proveedor_id = ?");
            params.add(proveedorId);
        }
        
        sql.append(" ORDER BY p.id DESC LIMIT 100");
        
        List<Producto> productos = new ArrayList<>();
        try (Connection conn = dataSource.getConnection(); 
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            
            for (int i = 0; i < params.size(); i++) {
                Object val = params.get(i);
                if (val instanceof String) {
                    stmt.setString(i + 1, (String) val);
                } else if (val instanceof Long) {
                    stmt.setLong(i + 1, (Long) val);
                } else {
                    stmt.setObject(i + 1, val);
                }
            }
            
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Producto prod = mapear(rs);
                    
                    productos.add(prod);
                }
            }
            return productos;
        } catch (SQLException e) {
            throw new SQLException("Error al filtrar productos: " + e.getMessage(), e);
        }
    }


    // ----- Importar la lista de un proveedor -----

    private record Existente(long id, String articulo, double precio, double stock) {
    }

    /**
     * Carga los productos de una lista en una sola transacción (todo o nada). Por código: los que no existen
     * se crean con stock 0 y el proveedor elegido; a los que existen solo se les cambia el precio. Cada alta
     * y cada cambio de precio queda en el registro de movimientos de stock, como una edición a mano.
     */
    public ImportacionProductos.Resultado importar(List<ImportacionProductos.Renglon> renglones, Long proveedorId,
            String usuario, LocalDateTime fecha) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (proveedorId != null && !existeProveedor(conn, proveedorId)) {
                    throw new IllegalArgumentException("El proveedor elegido no existe");
                }
                Map<String, Existente> existentes = existentes(conn, renglones);
                int creados = 0;
                int actualizados = 0;
                int iguales = 0;
                String alta = "INSERT INTO producto (articulo, categoria, precio, stock, codigo, proveedor_id, por_peso, iva)"
                        + " VALUES (?, ?, ?, 0, ?, ?, FALSE, ?)";
                try (PreparedStatement insertar = conn.prepareStatement(alta, Statement.RETURN_GENERATED_KEYS);
                        PreparedStatement cambiarPrecio = conn.prepareStatement("UPDATE producto SET precio = ? WHERE id = ?")) {
                    for (ImportacionProductos.Renglon r : renglones) {
                        Existente e = existentes.get(r.getCodigo().toLowerCase(Locale.ROOT));
                        if (e == null) {
                            insertar.setString(1, r.getArticulo());
                            insertar.setString(2, r.getCategoria());
                            insertar.setDouble(3, r.getPrecio());
                            insertar.setString(4, r.getCodigo());
                            if (proveedorId != null) {
                                insertar.setLong(5, proveedorId);
                            } else {
                                insertar.setNull(5, java.sql.Types.BIGINT);
                            }
                            insertar.setDouble(6, Fiscal.IVA_POR_DEFECTO);
                            insertar.executeUpdate();
                            long id;
                            try (ResultSet keys = insertar.getGeneratedKeys()) {
                                keys.next();
                                id = keys.getLong(1);
                            }
                            StockMovimiento m = movimiento(fecha, id, r.getCodigo(), r.getArticulo(), StockMovimiento.ALTA, usuario);
                            m.setStockAntes(0.0);
                            m.setStockDespues(0.0);
                            m.setPrecioDespues(r.getPrecio());
                            StockDAO.insertar(conn, m);
                            creados++;
                        } else if (Math.abs(e.precio() - r.getPrecio()) < 0.005) {
                            iguales++;
                        } else {
                            cambiarPrecio.setDouble(1, r.getPrecio());
                            cambiarPrecio.setLong(2, e.id());
                            cambiarPrecio.executeUpdate();
                            StockMovimiento m = movimiento(fecha, e.id(), r.getCodigo(), e.articulo(), StockMovimiento.EDICION, usuario);
                            m.setStockAntes(e.stock());
                            m.setStockDespues(e.stock());
                            m.setPrecioAntes(e.precio());
                            m.setPrecioDespues(r.getPrecio());
                            StockDAO.insertar(conn, m);
                            actualizados++;
                        }
                    }
                }
                conn.commit();
                return new ImportacionProductos.Resultado(creados, actualizados, iguales);
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            }
        }
    }

    private static StockMovimiento movimiento(LocalDateTime fecha, long productoId, String codigo, String articulo,
            String tipo, String usuario) {
        StockMovimiento m = new StockMovimiento();
        m.setFecha(fecha);
        m.setProductoId(productoId);
        m.setCodigo(codigo);
        m.setArticulo(articulo);
        m.setTipo(tipo);
        m.setCantidad(0.0);
        m.setUsuario(usuario);
        m.setNota("Lista de proveedor");
        return m;
    }

    private static boolean existeProveedor(Connection conn, long id) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("SELECT 1 FROM proveedor WHERE id = ?")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Los productos que ya existen con esos códigos (de a 500 por consulta), bloqueados hasta terminar. */
    private static Map<String, Existente> existentes(Connection conn, List<ImportacionProductos.Renglon> renglones)
            throws SQLException {
        Map<String, Existente> mapa = new HashMap<>();
        for (int desde = 0; desde < renglones.size(); desde += 500) {
            List<ImportacionProductos.Renglon> parte = renglones.subList(desde, Math.min(desde + 500, renglones.size()));
            String sql = "SELECT id, codigo, articulo, precio, stock FROM producto WHERE codigo IN ("
                    + String.join(",", java.util.Collections.nCopies(parte.size(), "?")) + ") FOR UPDATE";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                for (int i = 0; i < parte.size(); i++) {
                    stmt.setString(i + 1, parte.get(i).getCodigo());
                }
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        mapa.put(rs.getString("codigo").toLowerCase(Locale.ROOT), new Existente(rs.getLong("id"),
                                rs.getString("articulo"), rs.getDouble("precio"), rs.getDouble("stock")));
                    }
                }
            }
        }
        return mapa;
    }

}

