# Instalación en el negocio

Cómo dejar el POS en la computadora de la caja de forma que **un empleado no pueda tocar los datos por afuera de
la app**: ni borrar ventas desde la base, ni leer contraseñas, ni apagar las copias de seguridad.

La idea en una línea: la cajera usa un usuario **común** de Windows; todo lo del POS vive en `C:\POS`, que solo
pueden abrir los administradores; MySQL y el backend corren solos, sin que nadie tenga que saber sus contraseñas.

## 0. Antes de empezar

* **Dos usuarios de Windows** (Configuración → Cuentas → Familia y otros usuarios):
  * el del **dueño**, administrador, con contraseña que solo sepa el dueño;
  * el de la **caja**, **usuario estándar** (no administrador). Es el que queda abierto todo el día.

  Sin esto, todo lo demás se puede saltear: un administrador de Windows puede leer cualquier archivo.
* **MySQL**: mejor MySQL Community Server que XAMPP. Si ya está XAMPP, sirve, pero el paso 1 ofrece borrar
  phpMyAdmin y no hay que prender Apache.
* **Java 17** (por ejemplo Eclipse Temurin 17 JRE).
* El jar del backend: `mvn package -DskipTests` deja `target\producto-api-1.0-SNAPSHOT.jar`.

Todos los pasos se hacen con el usuario del dueño, en **PowerShell abierto como administrador**
(clic derecho → Ejecutar como administrador), desde la carpeta `scripts` del backend.

## 1. Cerrar MySQL

```powershell
powershell -ExecutionPolicy Bypass -File instalacion\asegurar-mysql.ps1
```

* Pide la contraseña actual de root (Enter si no tiene, como en XAMPP) y una **nueva que elige el dueño**.
  Guardala en un lugar seguro: hace falta para restaurar una copia.
* Borra los usuarios sin contraseña (anónimos y el `pma` de XAMPP), el root remoto y la base `test`.
* Crea `pos_app` (para el backend: lee y escribe la base del POS, no puede borrar tablas ni ver otras bases)
  y `pos_backup` (solo lectura), con contraseñas al azar guardadas en `C:\POS`. Nadie necesita saberlas.
* Si la base es nueva, la crea con `init.sql` (las demás tablas las crea el backend al arrancar).
* Hace que MySQL atienda solo a esta computadora (`bind-address=127.0.0.1`): **reiniciá MySQL** después.

## 2. Copias de seguridad

```powershell
powershell -ExecutionPolicy Bypass -File backup\instalar.ps1 -CopiaExterna "C:\Users\<dueño>\OneDrive\POS"
```

Copia diaria a las 22:30 (`-Hora` para cambiarla) como tarea de Windows que corre como SYSTEM: la cajera no la
puede ver ni desactivar. La copia externa tiene que ser una carpeta común o un pendrive (OneDrive, o Google Drive
en modo "Duplicar archivos"). Detalles en el README, sección "Copias de seguridad".

## 3. Backend

```powershell
powershell -ExecutionPolicy Bypass -File instalacion\instalar-backend.ps1
```

* Pide la contraseña del usuario `admin` de la app (la del dueño).
* Deja el backend en `C:\POS\app` y su configuración en `C:\POS\app\config\application.properties`
  (credenciales de MySQL, clave de las sesiones, carpeta de backups). Solo la leen los administradores.
* Crea la tarea "POS - Backend": arranca con Windows antes de que alguien inicie sesión y se vuelve a levantar
  sola si se cae. Log en `C:\POS\app\logs\backend.log`.

Para **actualizar** el backend: compilar el jar nuevo y volver a correr este paso (conserva la configuración).

## Qué queda protegido

| Intento | Qué pasa |
| --- | --- |
| Entrar a MySQL como root sin contraseña, o con phpMyAdmin | Rechazado |
| Leer las contraseñas de la base o de la app | `C:\POS` no se puede abrir con el usuario de la caja |
| Conectarse a MySQL desde otra computadora de la red | MySQL solo atiende a esta computadora |
| Borrar copias o apagar la tarea de backups | No tiene permiso; y si dejan de hacerse, el admin ve un aviso en la app |
| Borrar tablas con la cuenta del backend | `pos_app` no tiene permiso para borrar tablas |

Lo que esto **no** cubre: alguien con la contraseña del dueño (de Windows o de root), o con la computadora
abierta con el usuario del dueño. Cerrá esa sesión siempre.

## Restaurar una copia

```powershell
powershell -ExecutionPolicy Bypass -File C:\POS\backup\restaurar.ps1
```

Como administrador. Pide la contraseña de root, detiene el backend, guarda el estado actual por las dudas,
restaura y lo vuelve a arrancar.
