# POS API – Backend

## 📌 Descripción del proyecto

Backend en **Java + Spring Boot** del punto de venta (POS) para pequeños comercios. Expone una API REST para:

* **Productos** y **proveedores** (CRUD completo y filtros).
* **Ventas**: registro de cada venta con su detalle y descuento de stock en una sola transacción.
* **Fiado**: clientes con cuenta corriente, compras fiadas y pagos parciales o totales.

Sigue una **arquitectura en capas (Controller – Service – DAO)** y usa **JDBC** para la persistencia.

El frontend que la consume es [POS-app-frontend](https://github.com/Salazarignacio/POS-app-frontend).

---

## 🛠️ Tecnologías utilizadas

* Java 17+
* Spring Boot 3.2
* Spring Security con JWT
* JDBC (sin ORM) con pool HikariCP
* Maven
* MySQL / MariaDB

---

## 🧱 Arquitectura

* **Controller**: expone los endpoints REST y arma las respuestas HTTP.
* **Service**: lógica de negocio y validaciones (por ejemplo, los importes de una venta se recalculan en el servidor).
* **DAO**: acceso a datos con JDBC y SQL. Las operaciones de varias tablas usan transacciones.
* **Model**: entidades del dominio (`Producto`, `Proveedor`, `Venta`, `VentaItem`, `Cliente`, `Movimiento`).

---

## 🗄️ Base de datos

| Tabla | Para qué sirve | Cómo se crea |
|-------|----------------|--------------|
| `proveedor` | Proveedores | `init.sql` |
| `producto` | Productos (código, artículo, categoría, precio, stock, proveedor) | `init.sql` |
| `venta` | Cada venta: fecha, subtotal, descuento, total, artículos, cliente si fue fiada y usuario que la registró (tomado de la sesión) | Automática al arrancar |
| `venta_item` | Renglones de cada venta, con nombre, código y precio **del momento de la venta** | Automática al arrancar |
| `cliente` | Clientes con cuenta corriente (fiado) | Automática al arrancar |
| `cuenta_movimiento` | Compras fiadas y pagos de cada cliente | Automática al arrancar |
| `usuario` | Usuarios de la base (cajeros y administradores), con la contraseña cifrada | Automática al arrancar |
| `turno` | Cajas por turno: quién la abrió, efectivo inicial, cierre y efectivo contado | Automática al arrancar |
| `caja_movimiento` | Retiros e ingresos de efectivo durante un turno | Automática al arrancar |

Las tablas de ventas y fiado se crean solas si no existen (`CREATE TABLE IF NOT EXISTS` al iniciar la aplicación), así que una base existente se actualiza sin correr SQL a mano. `init.sql` contiene el esquema completo para una base nueva.

### Reglas importantes

* **El stock nunca bloquea una venta**: al vender, baja hasta 0 como mínimo. Muchos comercios no llevan el stock al día.
* **Las ventas guardan una copia** del nombre, código y precio de cada producto, así el historial no cambia si después se edita el producto.
* **Un cliente con deuda no se puede borrar**: primero hay que registrar el pago.
* **La hora de las ventas es la de Argentina** (`America/Argentina/Buenos_Aires`), aunque el servidor esté en otra zona.

---

## 🔌 Configuración

La conexión se lee de **variables de entorno**, con valores por defecto para desarrollo:

| Variable | Descripción | Valor por defecto |
|----------|-------------|-------------------|
| `DB_URL` | URL de conexión JDBC | `jdbc:mysql://localhost:3306/db_user?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true` |
| `DB_USERNAME` | Usuario de la base de datos | `javauser` |
| `DB_PASSWORD` | Contraseña del usuario | `admin` |
| `DB_DRIVER` | Driver JDBC | `com.mysql.cj.jdbc.Driver` |

Se definen en `src/main/resources/application.properties` con la sintaxis `${VARIABLE:valor_por_defecto}`. También se puede usar un archivo `.env` en la raíz (lo lee `spring-dotenv`), que está en `.gitignore`.

> ⚠️ Nunca subas credenciales reales al repositorio. Usá variables de entorno o un `.env` local.

### Usuarios y roles

* **Administrador principal**: el de `ADMIN_USER` / `ADMIN_PASSWORD`. Siempre existe y no se puede desactivar desde la app.
* **Usuarios de la base**: los crea un administrador desde la app (botón de sesión → Usuarios). Pueden ser `CAJERO` o `ADMIN`.
* Un **cajero** puede vender, fiar, registrar pagos de fiado y dar de alta proveedores. Todo lo demás (productos, editar o borrar proveedores, editar o borrar clientes, usuarios) es solo para administradores.
* El rol se lee de la base en cada pedido: si se desactiva a un usuario o se le cambia el rol, vale al instante aunque tenga la sesión abierta.
* Los usuarios no se borran, se desactivan: las ventas guardan el nombre de quien las hizo.

### Medios de pago y caja por turnos

* Cada venta guarda su **medio de pago**: `EFECTIVO`, `DEBITO`, `CREDITO`, `TRANSFERENCIA` o `QR`. Las fiadas quedan como `FIADO`. Los pagos de fiado también guardan con qué se pagaron.
* **Para vender hay que tener la caja abierta** (`POST /api/turnos` con el efectivo inicial). Sin caja abierta, `POST /api/ventas` responde **409** con `{"codigo":"CAJA_CERRADA"}`.
* Durante el turno se registran **retiros e ingresos** de efectivo (`POST /api/turnos/actual/movimientos`).
* Al cerrar (`POST /api/turnos/actual/cierre` con el efectivo contado) el sistema calcula el **efectivo esperado** = inicial + ventas en efectivo + cobros de fiado en efectivo + ingresos − retiros, y la **diferencia** con lo contado.
* Un administrador ve todas las cajas (`GET /api/turnos?desde=&hasta=`) y puede cerrar la de otro usuario (`POST /api/turnos/{id}/cierre`).

### Controles contra robos en la caja

* **Cierre ciego**: un cajero ve su caja sin el efectivo esperado, los totales de venta ni la diferencia. Cuenta el cajón sin saber cuánto "debería" haber; la diferencia la ve el administrador.
* **Las ventas son privadas**: `GET /api/ventas` es solo para administradores (si no, un cajero sabría cuánto vendió en efectivo). `VENTAS_PUBLICAS=true` las deja abiertas, por ejemplo para una demo.
* **Autorización de un administrador** para que un cajero cobre por debajo del precio de lista, aplique un descuento, venda algo que no está en el catálogo o retire efectivo. El administrador escribe su usuario y contraseña en la caja (`POST /api/auth/autorizar`) y recibe una autorización que vence en 10 minutos, que se manda con la venta o el retiro. Sin ella la API responde **409** con `{"codigo":"AUTORIZACION_REQUERIDA"}`. La autorización no sirve como sesión.
* Cada renglón de venta guarda el **precio de lista**, y la venta o el retiro, **quién autorizó**.
* **Anulaciones**: lo que estuvo en el carrito y no se cobró queda registrado a nombre del cajero: productos sacados o cantidades bajadas (se mandan con la venta) y carritos cancelados (`POST /api/anulaciones`). El resumen de cada caja muestra cuántas hubo y por cuánto.

### Control del fiado

* **Los clientes no son públicos**: `GET /api/clientes/**` necesita sesión (administrador o cajero).
* **Un cajero no crea clientes solo**: `POST /api/clientes` de un cajero necesita la autorización de un administrador (si no, **409** `AUTORIZACION_REQUERIDA`). Cada cliente guarda quién lo creó y quién autorizó.
* **Límite de crédito** por cliente (`limite`, vacío = sin límite), que fija solo un administrador. Si con una venta fiada el cliente pasa su límite, un cajero necesita autorización.
* Cada compra fiada y cada pago guardan **quién lo registró**.

### Control de stock

Solo administradores (`/api/stock/**`): quien carga entradas o conteos podría tapar un faltante.

* **Registro de movimientos** (`GET /api/stock/movimientos?desde=&hasta=&productoId=&tipo=`): cada cambio de stock o precio queda con fecha, usuario, stock antes y después y el motivo: `VENTA`, `ENTRADA`, `CONTEO`, `EDICION` (un administrador editó stock o precio), `ALTA` o `BAJA`.
* **Entradas de mercadería** (`POST /api/stock/entradas` con `{ nota, items: [{ productoId, cantidad }] }`): suman al stock.
* **Conteos de inventario** (`POST /api/stock/conteos`, mismo formato con lo contado): el stock de cada producto contado pasa a ser lo contado y el conteo guarda los **faltantes y sobrantes** en unidades y en pesos (a precio de venta). `GET /api/stock/conteos` y `GET /api/stock/conteos/{id}` los muestran.
* **El stock puede quedar negativo**: una venta nunca se rechaza por stock, y el negativo muestra el faltante en vez de taparlo con 0.

### Productos por peso

Para quesos, fiambres y todo lo que se vende por kilo, sin que el cajero tenga que editar el producto ni pedir autorización.

* Un administrador marca el producto como **por peso** (`porPeso: true`): su `precio` pasa a ser **por kilo** y el `stock` se lleva en kilos.
* En la caja, el cajero solo carga el **peso** (por ejemplo `0.350`). El renglón de la venta va con `cantidad` en kilos y `precioUnitario` = precio por kilo; el servidor calcula el importe (0,350 × $10.000 = $3.500).
* **Lo decide el catálogo, no la app**: el servidor marca el renglón como pesado (`porPeso`) según el producto. Un producto que no es por peso solo acepta cantidades enteras.
* **El precio por kilo pasa por el mismo control** que cualquier otro: cobrarlo por debajo del de lista sigue pidiendo autorización de un administrador. Lo único que carga el cajero es el peso.
* El peso se redondea al gramo (3 decimales). Cantidades y stock admiten decimales en ventas, entradas, conteos (faltantes y sobrantes en kilos) y anulaciones. Las columnas enteras de una base existente se pasan a `DECIMAL(12,3)` solas al arrancar.
* Un producto pesado cuenta como **un artículo** en `cantidadArticulos`, pese lo que pese.

### Seguridad e IA

| Variable | Descripción | Valor por defecto |
|----------|-------------|-------------------|
| `ADMIN_USER` | Usuario que puede hacer cambios | `admin` |
| `ADMIN_PASSWORD` | Su contraseña | *(vacía: se genera una al azar y se muestra una vez en el log)* |
| `JWT_SECRET` | Clave para firmar los tokens (mínimo 32 caracteres) | *(vacía: se genera al arrancar y los tokens vencen al reiniciar)* |
| `TOKEN_HOURS` | Duración de la sesión, en horas | `12` |
| `VENTAS_PUBLICAS` | `true` deja ver las ventas sin sesión (demo) | `false` |
| `CORS_ORIGINS` | Orígenes que pueden llamar a la API (separados por coma, admite `*`) | `http://localhost:*,https://*.vercel.app` |
| `GROQ_API_KEY` | Key de Groq para el asistente y la carga con IA | *(vacía: la IA responde 503)* |
| `GEMINI_API_KEY` | Key de Gemini, solo para leer PDF | *(vacía: leer PDF responde 503)* |
| `IA_ANON_PER_IP` / `IA_ANON_TOTAL` | Pedidos de IA por minuto sin sesión (por IP / en total) | `10` / `30` |

En Render se cargan en el servicio, en **Environment** → **Environment Variables**.

---

## 🔐 Seguridad

La API funciona como **demo pública de solo lectura**:

* **Sin sesión**: se puede consultar todo (`GET`) y usar la IA, con un límite de pedidos por minuto para que nadie gaste la cuota.
* **Con sesión**: crear, editar, borrar, vender y registrar pagos. Se inicia sesión con `POST /api/auth/login` y el token JWT se manda en el header `Authorization: Bearer <token>`.
* **Las API keys de IA quedan en el servidor**: el frontend llama a `/api/ia/groq` y `/api/ia/gemini`, y el backend agrega la key. Solo se aceptan los modelos configurados.
* El login admite 5 intentos por minuto por IP.
* Sin cookies ni sesión en el servidor (stateless), así que no hace falta protección CSRF.

Implementado con **Spring Security** y su soporte de JWT (`oauth2-resource-server`), con usuario y contraseña (BCrypt) definidos por variables de entorno.

---

## ▶️ Ejecución

### Opción A: MySQL de XAMPP (desarrollo en Windows)

1. Prender **MySQL** desde el panel de XAMPP. No hacen falta Apache ni Tomcat: además, **Tomcat ocupa el puerto 8080** que usa esta API.
2. Crear la base y correr `init.sql`.
3. Definir `DB_URL`, `DB_USERNAME` y `DB_PASSWORD` (o usar los valores por defecto).
4. Ejecutar desde NetBeans (**Run**) o con `mvn spring-boot:run`.

### Opción B: MySQL con Docker

```bash
docker-compose up -d     # levanta MySQL y corre init.sql
mvn spring-boot:run
```

### Opción C: Jar compilado (consume poca memoria)

```bash
mvn package -DskipTests
java -Xmx256m -jar target/producto-api-1.0-SNAPSHOT.jar
```

La API queda en `http://localhost:8080`.

---

## 🌐 Endpoints

### Sesión e IA – `/api/auth`, `/api/ia`

| Método | Endpoint | Descripción |
|--------|----------|-------------|
| POST | `/api/auth/login` | `{ "usuario", "contrasena" }` → `{ "token", "usuario", "vence" }` |
| POST | `/api/ia/groq` | Mismo cuerpo que la API de chat de Groq; el servidor agrega la key |
| POST | `/api/ia/gemini` | `{ "model", "contents" }` como `generateContent` de Gemini (para leer PDF) |

> Los endpoints que modifican datos (`POST`, `PUT`, `DELETE` de abajo) piden el token.

### Productos – `/api/productos`

| Método | Endpoint | Descripción |
|--------|----------|-------------|
| GET | `/api/productos/all` | Todos los productos |
| GET | `/api/productos/{id}` | Un producto por ID |
| GET | `/api/productos/codigo/{code}` | Búsqueda parcial por código, nombre o categoría |
| GET | `/api/productos/filtrar?articulo=&categoria=&codigo=&proveedorId=` | Filtro combinado |
| POST | `/api/productos` | Crear un producto |
| PUT | `/api/productos/{id}` | Actualizar un producto (si se envía `porcentaje`, aplica ese aumento al precio y redondea a múltiplos de $50) |
| DELETE | `/api/productos/{id}` | Eliminar un producto |

### Proveedores – `/api/proveedores`

| Método | Endpoint | Descripción |
|--------|----------|-------------|
| GET | `/api/proveedores/all` | Todos los proveedores |
| GET | `/api/proveedores/{id}` | Un proveedor |
| POST | `/api/proveedores` | Crear |
| PUT | `/api/proveedores/{id}` | Renombrar |
| DELETE | `/api/proveedores/{id}` | Eliminar (sus productos quedan sin proveedor) |

### Ventas – `/api/ventas`

| Método | Endpoint | Descripción |
|--------|----------|-------------|
| POST | `/api/ventas` | Registra una venta y descuenta el stock. Con `clienteId`, la anota como fiada en la cuenta del cliente |
| GET | `/api/ventas?desde=AAAA-MM-DD&hasta=AAAA-MM-DD` | Ventas del período con su detalle (sin parámetros: últimos 30 días) |

```json
{
  "descuento": 200,
  "clienteId": null,
  "items": [
    { "productoId": 382, "codigo": "31", "articulo": "Bonaqua Pet c/g 1500cc", "precioUnitario": 2600, "cantidad": 2 }
  ]
}
```

### Clientes (fiado) – `/api/clientes`

| Método | Endpoint | Descripción |
|--------|----------|-------------|
| GET | `/api/clientes` | Clientes con su saldo, primero los que más deben |
| GET | `/api/clientes/{id}` | Un cliente con su saldo |
| POST | `/api/clientes` | Crear (`nombre`, `telefono` opcional) |
| PUT | `/api/clientes/{id}` | Editar nombre o teléfono |
| DELETE | `/api/clientes/{id}` | Borrar (solo si no debe nada) |
| GET | `/api/clientes/{id}/movimientos` | Compras fiadas (con detalle) y pagos |
| POST | `/api/clientes/{id}/pagos` | Registrar un pago: `{ "monto": 5000, "nota": "a cuenta" }` |

---

## 💡 Optimización de conexiones

Pensado para bases con pocas conexiones disponibles (como Clever Cloud):

* Pool limitado a 2 conexiones.
* Timeouts ajustados para evitar bloqueos.
* Recursos cerrados automáticamente con try-with-resources.

---

## 🧪 Tests

```bash
mvn test
```

* **`VentaServiceTest`** (JUnit 5 + Mockito): los importes se recalculan en el servidor, límites del descuento, validaciones, ventas fiadas y hora de Argentina.
* **`SeguridadTest`** (`@WebMvcTest` + MockMvc): consultar es público, cambiar datos pide token, login, límite de intentos, CORS y errores que no se confunden con 401.
* **`IaServiceTest`** y **`LimiteDeUsoTest`**: modelos permitidos y límites de uso de la IA.

No necesitan base de datos ni conexión a internet.

---

## 👤 Autor

Ignacio Salazar
