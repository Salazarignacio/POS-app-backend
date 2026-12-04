-- Inicialización de la base de datos para la API de productos
CREATE TABLE IF NOT EXISTS proveedor (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    nombre VARCHAR(100) NOT NULL
);

CREATE TABLE IF NOT EXISTS producto (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    articulo VARCHAR(100) NOT NULL,
    categoria VARCHAR(50),
    precio DOUBLE NOT NULL,
    -- Unidades, o kilos (con hasta 3 decimales) si el producto se vende por peso
    stock DECIMAL(12,3) NOT NULL DEFAULT 0,
    -- Se vende por kilo: el precio es por kilo y la caja pide el peso
    por_peso BOOLEAN NOT NULL DEFAULT FALSE,
    codigo VARCHAR(100) UNIQUE NOT NULL,
    proveedor_id BIGINT NULL,
    FOREIGN KEY (proveedor_id) REFERENCES proveedor(id)
);

CREATE TABLE IF NOT EXISTS venta (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    fecha DATETIME NOT NULL,
    subtotal DOUBLE NOT NULL,
    descuento DOUBLE NOT NULL DEFAULT 0,
    total DOUBLE NOT NULL,
    cantidad_articulos INT NOT NULL,
    cliente_id BIGINT NULL,
    usuario VARCHAR(100) NULL,
    medio_pago VARCHAR(20) NULL,
    turno_id BIGINT NULL,
    autorizado_por VARCHAR(100) NULL,
    INDEX idx_venta_fecha (fecha),
    INDEX idx_venta_cliente (cliente_id),
    INDEX idx_venta_turno (turno_id)
);

CREATE TABLE IF NOT EXISTS venta_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    venta_id BIGINT NOT NULL,
    producto_id BIGINT NULL,
    codigo VARCHAR(100),
    articulo VARCHAR(100) NOT NULL,
    precio_unitario DOUBLE NOT NULL,
    cantidad DECIMAL(12,3) NOT NULL,
    subtotal DOUBLE NOT NULL,
    precio_lista DOUBLE NULL,
    por_peso BOOLEAN NOT NULL DEFAULT FALSE,
    INDEX idx_venta_item_producto (producto_id),
    FOREIGN KEY (venta_id) REFERENCES venta(id) ON DELETE CASCADE
);

-- Fiado: clientes con cuenta corriente
CREATE TABLE IF NOT EXISTS cliente (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    nombre VARCHAR(100) NOT NULL,
    telefono VARCHAR(40),
    creado DATETIME NOT NULL,
    limite DOUBLE NULL,
    creado_por VARCHAR(100) NULL,
    autorizado_por VARCHAR(100) NULL
);

CREATE TABLE IF NOT EXISTS cuenta_movimiento (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    cliente_id BIGINT NOT NULL,
    fecha DATETIME NOT NULL,
    tipo VARCHAR(10) NOT NULL,
    monto DOUBLE NOT NULL,
    venta_id BIGINT NULL,
    nota VARCHAR(200),
    medio_pago VARCHAR(20) NULL,
    turno_id BIGINT NULL,
    usuario VARCHAR(100) NULL,
    INDEX idx_mov_cliente (cliente_id, fecha),
    FOREIGN KEY (cliente_id) REFERENCES cliente(id) ON DELETE CASCADE,
    FOREIGN KEY (venta_id) REFERENCES venta(id) ON DELETE SET NULL
);

-- Usuarios por cajero (el administrador principal se define con ADMIN_USER / ADMIN_PASSWORD)
CREATE TABLE IF NOT EXISTS usuario (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    nombre VARCHAR(50) NOT NULL UNIQUE,
    hash VARCHAR(100) NOT NULL,
    rol VARCHAR(10) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    creado DATETIME NOT NULL
);

-- Caja por turnos: cada usuario abre su caja, vende y la cierra contando el efectivo
CREATE TABLE IF NOT EXISTS turno (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    usuario VARCHAR(100) NOT NULL,
    apertura DATETIME NOT NULL,
    cierre DATETIME NULL,
    monto_inicial DOUBLE NOT NULL,
    monto_contado DOUBLE NULL,
    nota VARCHAR(200),
    cerrado_por VARCHAR(100),
    INDEX idx_turno_usuario (usuario, cierre),
    INDEX idx_turno_apertura (apertura)
);

-- Retiros e ingresos de efectivo durante un turno (pago a un proveedor, cambio, etc.)
CREATE TABLE IF NOT EXISTS caja_movimiento (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    turno_id BIGINT NOT NULL,
    fecha DATETIME NOT NULL,
    tipo VARCHAR(10) NOT NULL,
    monto DOUBLE NOT NULL,
    nota VARCHAR(200),
    usuario VARCHAR(100),
    autorizado_por VARCHAR(100) NULL,
    INDEX idx_caja_mov_turno (turno_id),
    FOREIGN KEY (turno_id) REFERENCES turno(id) ON DELETE CASCADE
);

-- Lo que estuvo en el carrito y no se cobró: productos sacados antes de cobrar o carritos cancelados

CREATE TABLE IF NOT EXISTS anulacion (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    fecha DATETIME NOT NULL,
    usuario VARCHAR(100),
    turno_id BIGINT NULL,
    venta_id BIGINT NULL,
    tipo VARCHAR(10) NOT NULL,
    producto_id BIGINT NULL,
    codigo VARCHAR(100),
    articulo VARCHAR(100) NOT NULL,
    cantidad DECIMAL(12,3) NOT NULL,
    precio_unitario DOUBLE NOT NULL,
    monto DOUBLE NOT NULL,
    INDEX idx_anulacion_turno (turno_id),
    INDEX idx_anulacion_fecha (fecha)
);

-- Control de stock: cada cambio de stock o precio (venta, entrada, conteo, edición, alta, baja)
CREATE TABLE IF NOT EXISTS stock_movimiento (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    fecha DATETIME NOT NULL,
    producto_id BIGINT NULL,
    codigo VARCHAR(100),
    articulo VARCHAR(100),
    tipo VARCHAR(10) NOT NULL,
    cantidad DECIMAL(12,3) NOT NULL DEFAULT 0,
    stock_antes DECIMAL(12,3) NULL,
    stock_despues DECIMAL(12,3) NULL,
    precio_antes DOUBLE NULL,
    precio_despues DOUBLE NULL,
    usuario VARCHAR(100),
    venta_id BIGINT NULL,
    conteo_id BIGINT NULL,
    nota VARCHAR(200),
    INDEX idx_stock_mov_fecha (fecha),
    INDEX idx_stock_mov_producto (producto_id),
    INDEX idx_stock_mov_conteo (conteo_id)
);

-- Conteos de inventario con sus faltantes y sobrantes (a precio de venta)
CREATE TABLE IF NOT EXISTS conteo (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    fecha DATETIME NOT NULL,
    usuario VARCHAR(100),
    nota VARCHAR(200),
    productos INT NOT NULL DEFAULT 0,
    unidades_faltantes DECIMAL(12,3) NOT NULL DEFAULT 0,
    monto_faltante DOUBLE NOT NULL DEFAULT 0,
    unidades_sobrantes DECIMAL(12,3) NOT NULL DEFAULT 0,
    monto_sobrante DOUBLE NOT NULL DEFAULT 0,
    INDEX idx_conteo_fecha (fecha)
);
