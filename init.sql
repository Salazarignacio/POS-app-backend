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
    stock INT NOT NULL,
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
    INDEX idx_venta_fecha (fecha),
    INDEX idx_venta_cliente (cliente_id)
);

CREATE TABLE IF NOT EXISTS venta_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    venta_id BIGINT NOT NULL,
    producto_id BIGINT NULL,
    codigo VARCHAR(100),
    articulo VARCHAR(100) NOT NULL,
    precio_unitario DOUBLE NOT NULL,
    cantidad INT NOT NULL,
    subtotal DOUBLE NOT NULL,
    INDEX idx_venta_item_producto (producto_id),
    FOREIGN KEY (venta_id) REFERENCES venta(id) ON DELETE CASCADE
);

-- Fiado: clientes con cuenta corriente
CREATE TABLE IF NOT EXISTS cliente (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    nombre VARCHAR(100) NOT NULL,
    telefono VARCHAR(40),
    creado DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS cuenta_movimiento (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    cliente_id BIGINT NOT NULL,
    fecha DATETIME NOT NULL,
    tipo VARCHAR(10) NOT NULL,
    monto DOUBLE NOT NULL,
    venta_id BIGINT NULL,
    nota VARCHAR(200),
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
