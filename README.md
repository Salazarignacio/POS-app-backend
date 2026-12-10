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
| `usuario` | Usuarios de la base (cajeros, encargados y administradores), con la contraseña cifrada | Automática al arrancar |
| `permiso` | Permisos de cajeros y encargados que cambió el administrador (lo que no está usa el valor por defecto) | Automática al arrancar |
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
* **Usuarios de la base**: los crea un administrador desde la app (botón de sesión → Usuarios). Pueden ser `CAJERO`, `ENCARGADO` o `ADMIN`.
* El **administrador** puede todo. Usuarios, permisos, datos del negocio y facturación son siempre solo suyos.
* Lo que pueden hacer **encargados y cajeros** lo elige el administrador (botón de sesión → Permisos; `GET/PUT/DELETE /api/permisos`). La lista de acciones está en `model/Accion.java`; cada una queda **Permitida**, **Con autorización** o **No**:

  | Acción | Cajero (por defecto) | Encargado (por defecto) |
  |---|---|---|
  | Descuentos o precio menor al de lista (con tope en %) | Con autorización | Permitido |
  | Vender algo fuera del catálogo | Con autorización | Permitido |
  | Anular o devolver una venta | Con autorización | Permitido |
  | Ver el historial de ventas | No | Permitido |
  | Retirar efectivo (con tope en $) | Con autorización | Permitido |
  | Ver el efectivo esperado de su caja (sin cierre ciego) | No | No |
  | Ver las cajas de todos / cerrar la de otro | No | Permitido |
  | Crear un cliente de fiado | Con autorización | Permitido |
  | Fiar por encima del límite | Con autorización | Con autorización |
  | Editar o borrar clientes y fijar su límite | No | No |
  | Crear y editar productos / borrarlos | No | Permitido / No |
  | Cargar mercadería, hacer conteos, ver movimientos de stock | No | Permitido |
  | Dar de alta proveedores / editarlos o borrarlos | Permitido / No | Permitido |

  "Con autorización" es solo para operaciones de mostrador; pantallas y tareas de oficina están permitidas o no. Una acción **Permitida con tope** pide autorización por encima del tope (vacío = sin límite).
* Vender a precio de lista, manejar la propia caja, ingresar efectivo y cobrar fiado lo pueden hacer todos.
* El rol y los permisos se leen en cada pedido: si se desactiva a un usuario o se le cambia el rol o un permiso, vale al instante aunque tenga la sesión abierta. `GET /api/permisos/mios` devuelve los del usuario de la sesión (también vienen en el login), para que la app muestre solo lo que corresponde.
* Los usuarios no se borran, se desactivan: las ventas guardan el nombre de quien las hizo.

### Medios de pago y caja por turnos

* Cada venta guarda su **medio de pago**: `EFECTIVO`, `DEBITO`, `CREDITO`, `TRANSFERENCIA` o `QR`. Las fiadas quedan como `FIADO`. Los pagos de fiado también guardan con qué se pagaron.
* **Para vender hay que tener la caja abierta** (`POST /api/turnos` con el efectivo inicial). Sin caja abierta, `POST /api/ventas` responde **409** con `{"codigo":"CAJA_CERRADA"}`.
* **Una sola caja abierta a la vez** (el negocio tiene un solo cajón): si otro usuario tiene la suya abierta, `POST /api/turnos` responde **409** con `{"codigo":"CAJA_OCUPADA", "error", "usuario"}`. Quien la tiene la cierra contando, o alguien con permiso la cierra desde Cajas. Por la misma razón, las devoluciones en efectivo salen de la caja abierta y los pagos de fiado se anotan en ella, sea de quien sea.
* Durante el turno se registran **retiros e ingresos** de efectivo (`POST /api/turnos/actual/movimientos`).
* Al cerrar (`POST /api/turnos/actual/cierre` con el efectivo contado) el sistema calcula el **efectivo esperado** = inicial + ventas en efectivo + cobros de fiado en efectivo + ingresos − retiros, y la **diferencia** con lo contado.
* Quien tiene el permiso ve todas las cajas (`GET /api/turnos?desde=&hasta=`) y puede cerrar la de otro usuario (`POST /api/turnos/{id}/cierre`).

### Controles contra robos en la caja

* **Fondo de caja** (`GET/PUT /api/turnos/fondo`, lo fija el administrador): el efectivo que queda en el cajón para el cambio. Con fondo, el efectivo esperado se calcula **desde el fondo y no desde lo que declara el cajero al abrir**: declarar menos de lo que hay para quedarse con la diferencia aparece como faltante al cerrar. Lo que contó al abrir se guarda (`montoDeclarado`) y, si no coincide, el administrador ve la **diferencia de apertura**. El cajero no ve el fondo. Sin fondo, el inicial es lo que declara el cajero.
* **Conciliación de tarjetas, QR y transferencias** (`GET /api/conciliacion?fecha=AAAA-MM-DD` con el permiso de ver ventas; `PUT /api/conciliacion` con `{ fecha, medio, montoReal }`, solo administrador): cobrar en efectivo y registrarlo como débito deja la caja justa, pero el sistema dice más de lo que muestra el posnet o la billetera. Por cada medio y día se ve lo registrado (ventas sin anular y pagos de fiado), lo que cargó el administrador y la diferencia, con el detalle de cada cobro: hora, cajero, monto y **número de operación** (opcional al cobrar, campo `operacion` de la venta). Las ventas sin número se marcan para revisar primero.
* **Cierre ciego**: salvo que tenga el permiso, cada uno ve su caja sin el efectivo esperado, los totales de venta ni la diferencia. Cuenta el cajón sin saber cuánto "debería" haber; la diferencia la ve el administrador.
* **Las ventas son privadas**: `GET /api/ventas` es solo para quien tiene el permiso (si no, un cajero sabría cuánto vendió en efectivo). `VENTAS_PUBLICAS=true` las deja abiertas, por ejemplo para una demo. Para anular sin ver el historial, la caja anula por **número de ticket**.
* **Autorización en la caja**: lo que está "Con autorización" (o pasa el tope) lo autoriza un administrador, o un encargado que tenga esa acción **Permitida** (y dentro de su tope). Sin ella la API responde **409** con `{"codigo":"AUTORIZACION_REQUERIDA", "error", "motivo"}`. Quien autoriza escribe su usuario y contraseña (`POST /api/auth/autorizar` con `{ usuario, contrasena, motivo }`, donde `motivo` es el del 409) y recibe una autorización que vence en 10 minutos y **sirve para una sola operación: la de ese motivo** (no se puede pedir para un retiro de $100 y usar para uno de $90.000). Se manda con la venta, el retiro, la anulación o el cliente nuevo; lo que no está permitido responde **403** con `{"codigo":"SIN_PERMISO"}`. La autorización no sirve como sesión y se controla al usarla, con los permisos de ese momento.
* Cada renglón de venta guarda el **precio de lista**, y la venta, el retiro, la anulación o el cliente, **quién autorizó**.
* **Anulaciones**: lo que estuvo en el carrito y no se cobró queda registrado a nombre del cajero: productos sacados o cantidades bajadas (se mandan con la venta) y carritos cancelados (`POST /api/anulaciones`). El resumen de cada caja muestra cuántas hubo y por cuánto.

### Control del fiado

* **Los clientes no son públicos**: `GET /api/clientes/**` necesita sesión.
* **Crear clientes, según permisos**: por defecto, `POST /api/clientes` de un cajero necesita autorización (si no, **409** `AUTORIZACION_REQUERIDA`). Cada cliente guarda quién lo creó y quién autorizó.
* **Límite de crédito** por cliente (`limite`, vacío = sin límite), que fija quien puede editar clientes. Pasar el límite con una venta fiada sigue los permisos (por defecto, con autorización).
* Cada compra fiada y cada pago guardan **quién lo registró**.

### Control de stock

Según permisos (`/api/stock/**`, por defecto administradores y encargados; nunca público): quien carga entradas o conteos podría tapar un faltante.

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

### Factura electrónica (ARCA)

La app pide el CAE **directo a ARCA** (web services WSAA y WSFEv1), sin intermediarios. Emite como **Responsable Inscripto** (Factura A o B) o **Monotributo** (Factura C), y la nota de crédito que corresponde al anular.

| Vende \ Compra | Responsable Inscripto | Monotributista | Consumidor final, exento, etc. |
|---|---|---|---|
| Responsable Inscripto | Factura A | Factura A (con la leyenda de la Ley 27.618) | Factura B |
| Monotributo | Factura C | Factura C | Factura C |

* Se activa en **Datos del negocio** (razón social, CUIT, condición frente al IVA, punto de venta, inicio de actividades). Con la facturación activa, **cada venta sale con factura a consumidor final** salvo que en el cobro se elija "Con CUIT" o "Sin factura" (el ticket dice "no válido como factura").
* A consumidor final se puede poner DNI; desde **$10.000.000** (`ARCA_UMBRAL_IDENTIFICACION`, RG 5866) es obligatorio. "Con CUIT" valida el dígito verificador y guarda al cliente para la próxima.
* Cada producto tiene su **alícuota de IVA** (21 % por defecto; 0, 2,5, 5, 10,5 o 27 %). Los precios son finales: el neto y el IVA se separan por alícuota, y el descuento se reparte entre ellas sin descuadrar el total.
* **Sin conexión no se frena la caja**: la venta se registra y la factura queda **pendiente**; se reintenta sola cada `ARCA_REINTENTO_MINUTOS` y a mano desde el Historial. Antes de pedir un número se guarda cuál se intentó, y al reintentar primero se consulta a ARCA: si la había autorizado (se perdió la respuesta), se toma ese CAE y **nunca se duplica** una factura.
* Si ARCA la **rechaza**, queda con el motivo para corregirlo y reintentar.
* **Anular una venta** (solo administradores, con motivo): el stock vuelve; en efectivo la plata sale de la caja abierta de quien anula; fiada, se descuenta de la cuenta del cliente; facturada, se emite la nota de crédito que referencia a la factura.

**Puesta en marcha**

1. Generar la clave y el pedido de certificado (CSR):
   ```bash
   openssl genrsa -out negocio.key 2048
   openssl req -new -key negocio.key -subj "/C=AR/O=Razon Social/CN=pos/serialNumber=CUIT 20123456789" -out negocio.csr
   ```
2. Pruebas (**homologación**): en ARCA, con clave fiscal, adherir "WSASS - Autogestión Certificados Homologación", crear el certificado con el CSR y autorizarlo para el servicio `wsfe`.
   Producción: "Administración de Certificados Digitales" → certificado; "Administrador de Relaciones de Clave Fiscal" → nueva relación con el servicio "Facturación Electrónica" (`wsfe`).
3. Dar de alta un **punto de venta** "Factura electrónica - Monotributo / Responsable Inscripto - **Web Services**" (en ARCA → "Administración de puntos de venta y domicilios").
4. Configurar el servidor (la clave **no** va al repositorio):

| Variable | Valor |
|---|---|
| `ARCA_CERTIFICADO` | Ruta del certificado (`.crt`/`.pem`) |
| `ARCA_CLAVE` | Ruta de la clave privada (`negocio.key`, PKCS#1 o PKCS#8) |
| `ARCA_PRODUCCION` | `true` para facturas reales; por defecto `false` (homologación) |
| `ARCA_REINTENTO_MINUTOS` | Cada cuánto se reintentan las pendientes (5) |
| `ARCA_UMBRAL_IDENTIFICACION` | Total desde el que se pide DNI/CUIT a consumidor final (10000000) |

5. En **Datos del negocio** cargar los datos fiscales y usar **Probar conexión con ARCA**.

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
* El login y la autorización en la caja admiten 5 intentos por minuto por IP, y 10 contraseñas equivocadas por minuto para un mismo usuario (aunque cambie la IP). El header `Fly-Client-IP` solo se tiene en cuenta corriendo en Fly.io (`FLY_APP_NAME` definido): en otro lado cualquiera podría inventarlo.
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

## 💾 Copias de seguridad (instalación local)

En el negocio, la base vive en la computadora de la caja: perder un día de ventas o las cuentas de fiado es lo peor
que puede pasar. Los scripts de `scripts/backup` (PowerShell, vienen con Windows) hacen una copia diaria automática.
La instalación completa, con los pasos para que un empleado no pueda tocar la base, está en
[INSTALACION.md](INSTALACION.md).

**Instalar** (PowerShell como administrador, después de `scripts\instalacion\asegurar-mysql.ps1`):

```powershell
cd scripts\backup
powershell -ExecutionPolicy Bypass -File instalar.ps1 -CopiaExterna "C:\Users\<dueño>\OneDrive\POS"
```

* Usa el usuario de MySQL de **solo lectura** `pos_backup` que creó `asegurar-mysql.ps1` (o, con
  `-PedirCredenciales`, el que se indique). Las credenciales quedan en `C:\POS\backup`, que solo pueden abrir
  los administradores de Windows.
* Crea la tarea programada **"POS - Copia de seguridad diaria"** como SYSTEM (por defecto 22:30, se cambia con
  `-Hora`): un usuario común no la puede ver ni desactivar. Si a esa hora la computadora estaba apagada, la copia
  se hace apenas se prende; si falla, reintenta 3 veces. La corre una vez al instalar para comprobar que anda.
* Las copias quedan comprimidas en `C:\POS\backup\copias` (`pos-AAAA-MM-DD_HHMM.zip`) durante 30 días (`-Dias`);
  las 7 más nuevas no se borran nunca.
* `-CopiaExterna`: una segunda copia fuera de la computadora. Como la tarea corre como SYSTEM, tiene que ser una
  carpeta común del disco o un pendrive: OneDrive, o Google Drive en modo "Duplicar archivos" (en modo
  "Transmitir" es una unidad virtual que SYSTEM no ve). Sin copia externa, si se rompe el disco o se roban la
  computadora, se pierde todo junto.

**Aviso si falla:** con `BACKUP_DIR` (lo configura `instalar-backend.ps1`), el administrador ve en la app un cartel
rojo si la última copia falló, si no se pudo hacer la copia externa o si tiene más de un día. El detalle queda en
`copias\backup.log`. Sin `BACKUP_DIR` (la demo en la nube) no se controla nada.

**Restaurar** (como administrador):

```powershell
powershell -ExecutionPolicy Bypass -File C:\POS\backup\restaurar.ps1
```

Muestra las últimas copias, se elige una y se confirma escribiendo `RESTAURAR`. Pide la contraseña de root de
MySQL (las credenciales guardadas son de solo lectura), detiene el backend si está instalado como tarea, guarda el
estado actual en `copias\antes-de-restaurar-*.sql`, restaura y lo vuelve a arrancar. Con
`-Archivo "E:\POS\pos-....zip"` se restaura una copia de otro lado (por ejemplo, del pendrive).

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
| GET | `/api/productos/all` | Los últimos 20 productos cargados; con `?completo=true`, todo el catálogo |
| GET | `/api/productos/{id}` | Un producto por ID |
| GET | `/api/productos/codigo/{code}` | Búsqueda parcial por código, nombre o categoría |
| GET | `/api/productos/filtrar?articulo=&categoria=&codigo=&proveedorId=` | Filtro combinado |
| POST | `/api/productos` | Crear un producto |
| POST | `/api/productos/importar` | Cargar la lista de un proveedor (`{ proveedorId, productos: [{ fila, codigo, articulo, categoria, precio }] }`, hasta 20.000): crea los que no existen (stock 0) y a los que existen por código les cambia **solo el precio**. Todo o nada: si una fila tiene un problema no se guarda ninguna y el error dice cuáles corregir. Responde `{ creados, actualizados, sinCambios }`. Mismo permiso que crear productos |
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
| POST | `/api/ventas/{id}/anular` | Anula (devuelve) una venta: `{ "motivo": "..." }`. Solo administradores |
| GET | `/api/facturacion/estado?probar=true` | Estado de la facturación y de los servidores de ARCA. Solo administradores |
| GET | `/api/facturacion/condiciones` | Condiciones frente al IVA del cliente |
| GET | `/api/facturacion/clientes?q=` | Clientes ya facturados (CUIT, DNI o nombre) |
| POST | `/api/facturacion/comprobantes/{id}/reintentar` | Vuelve a pedir el CAE de una factura pendiente o rechazada |

Con la facturación activa, la venta puede llevar `"factura": { "modo": "CONSUMIDOR_FINAL" | "CLIENTE" | "NINGUNA", "documento": "20123456786", "nombre": "...", "condicionIva": 6 }` (sin `factura`, consumidor final). La respuesta trae el `comprobante` con su estado, número, CAE y el link del QR.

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
