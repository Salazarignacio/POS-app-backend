# Paso 1 de la instalación en el negocio: deja MySQL cerrado para que nadie pueda tocar la base por afuera de la app.
#
#   powershell -ExecutionPolicy Bypass -File asegurar-mysql.ps1
#
# Qué hace (se puede correr de nuevo: cambia las contraseñas y deja todo igual de cerrado):
#   - root: le pone la contraseña que elija el dueño (si no tenía, como en XAMPP) y borra el root remoto.
#   - Si la base es nueva (no tiene la tabla producto), la crea con init.sql.
#   - Borra los usuarios anónimos, el de phpMyAdmin y la base "test" que traen algunas instalaciones.
#   - Crea dos usuarios con contraseñas al azar que nadie necesita saber:
#       pos_app    para el backend: lee y escribe la base del POS, pero no puede borrar tablas ni ver otras bases.
#       pos_backup para las copias de seguridad: solo lectura.
#   - Guarda esas contraseñas en C:\POS\app\config\application.properties y C:\POS\backup\credenciales.cnf. Toda la carpeta C:\POS
#     queda accesible solo para Windows (SYSTEM), los administradores y quien instala: no para la cajera.
#   - Si encuentra el my.ini, hace que MySQL atienda solo a esta computadora (bind-address=127.0.0.1).
#   - Si encuentra phpMyAdmin (XAMPP), ofrece borrarlo: con él cualquiera edita la base desde el navegador.

param(
    [string]$Raiz = 'C:\POS',
    [string]$Base = 'db_user',
    [string]$Servidor = 'localhost',
    [int]$Puerto = 3306,
    [string]$MysqlBin = '',
    [string]$MyIni = '',
    # Esquema base (proveedor y producto, que el backend no crea solo). Se carga solo si la base no tiene productos.
    [string]$InitSql = (Join-Path $PSScriptRoot '..\..\init.sql')
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '..\backup\comun.ps1')

if ($Base -notmatch '^[A-Za-z0-9_]+$') { throw "Nombre de base inválido: $Base" }
if (-not $MysqlBin) { $MysqlBin = Find-MysqlBin }
$mysql = Join-Path $MysqlBin 'mysql.exe'
Write-Host "MySQL: $MysqlBin"

# Carpetas protegidas
$app = Join-Path $Raiz 'app'
$backup = Join-Path $Raiz 'backup'
New-Item -ItemType Directory -Force $app, $backup | Out-Null
Protect-PosPath $Raiz

# Contraseña de root: la actual (vacía en XAMPP) y la nueva, que queda solo en la cabeza del dueño
$actual = Read-Contrasena "Contraseña ACTUAL de root en MySQL (Enter si no tiene)"
do {
    $nueva = Read-Contrasena 'Contraseña NUEVA de root (mínimo 12 caracteres; guardala en un lugar seguro)'
    $repetida = Read-Contrasena 'Repetila'
    if ($nueva.Length -lt 12) { Write-Host 'Tiene que tener al menos 12 caracteres.' -ForegroundColor Yellow }
    elseif ($nueva -ne $repetida) { Write-Host 'No coinciden.' -ForegroundColor Yellow }
} while ($nueva.Length -lt 12 -or $nueva -ne $repetida)

$cnfRoot = Join-Path $Raiz "root-$(Get-Random).cnf"
$sqlTemporal = Join-Path $Raiz "asegurar-$(Get-Random).sql"
try {
    Write-MysqlCnf $cnfRoot 'root' $actual $Servidor $Puerto
    $comoRoot = @("--defaults-extra-file=$cnfRoot", '--batch', '--raw', '--skip-column-names')

    # Cuentas a cambiar o borrar, según lo que haya en esta instalación
    $cuentas = Invoke-MysqlTool $mysql ($comoRoot + @('-e', "SELECT CONCAT(user, CHAR(9), host) FROM mysql.user")) -Salida
    $roots = @(); $sobrantes = @()
    foreach ($linea in ($cuentas -split "`r?`n" | Where-Object { $_ })) {
        $usuario, $host_ = $linea -split "`t", 2
        $cuenta = "'$($usuario.Replace("'", "''"))'@'$($host_.Replace("'", "''"))'"
        if ($usuario -eq 'root' -and $host_ -in 'localhost', '127.0.0.1', '::1') { $roots += $cuenta }
        # anónimos, root remoto y pma (el usuario sin contraseña que XAMPP crea para phpMyAdmin)
        elseif ($usuario -in '', 'root', 'pma') { $sobrantes += $cuenta }
    }

    # Base nueva: el esquema de init.sql (las demás tablas las crea el backend al arrancar)
    Invoke-MysqlTool $mysql ($comoRoot + @('-e', "CREATE DATABASE IF NOT EXISTS ``$Base`` CHARACTER SET utf8mb4")) | Out-Null
    $tablas = Invoke-MysqlTool $mysql ($comoRoot + @('-e',
            "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = '$Base' AND TABLE_NAME = 'producto'")) -Salida
    if ([int]$tablas.Trim() -eq 0) {
        if (-not (Test-Path $InitSql)) { throw "La base '$Base' es nueva y no encontré init.sql ($InitSql). Indicalo con -InitSql." }
        Invoke-MysqlTool $mysql ($comoRoot + @('--default-character-set=utf8mb4', $Base)) (Resolve-Path $InitSql).Path | Out-Null
        Write-Host "Base '$Base' nueva: creada con init.sql."
    }

    $app_pass = New-PosSecret
    $backup_pass = New-PosSecret
    $nuevaSql = $nueva.Replace('\', '\\').Replace("'", "''")
    $sql = @()
    $sql += "CREATE DATABASE IF NOT EXISTS ``$Base`` CHARACTER SET utf8mb4;"
    $sql += $sobrantes | ForEach-Object { "DROP USER IF EXISTS $_;" }
    $sql += 'DROP DATABASE IF EXISTS test;'
    foreach ($u in @(@('pos_app', $app_pass), @('pos_backup', $backup_pass))) {
        $sql += "CREATE USER IF NOT EXISTS '$($u[0])'@'localhost' IDENTIFIED BY '$($u[1])';"
        $sql += "ALTER USER '$($u[0])'@'localhost' IDENTIFIED BY '$($u[1])';"
        $sql += "REVOKE ALL PRIVILEGES, GRANT OPTION FROM '$($u[0])'@'localhost';"
    }
    # La app crea y actualiza sus tablas al arrancar (CREATE, ALTER, INDEX, REFERENCES), pero no puede borrarlas
    $sql += "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON ``$Base``.* TO 'pos_app'@'localhost';"
    $sql += "GRANT SELECT, LOCK TABLES, SHOW VIEW, TRIGGER ON ``$Base``.* TO 'pos_backup'@'localhost';"
    # root, al final: si algo de arriba falla, root sigue con la contraseña de antes
    $sql += $roots | ForEach-Object { "ALTER USER $_ IDENTIFIED BY '$nuevaSql';" }
    $sql += 'FLUSH PRIVILEGES;'
    [IO.File]::WriteAllText($sqlTemporal, ($sql -join "`r`n"), (New-Object Text.UTF8Encoding $false))
    Protect-PosPath $sqlTemporal
    Invoke-MysqlTool $mysql $comoRoot $sqlTemporal | Out-Null
    Write-Host "MySQL: root con contraseña nueva, $($sobrantes.Count) cuenta(s) anónima(s) o remota(s) borrada(s), usuarios pos_app y pos_backup listos."
} finally {
    Remove-Item $cnfRoot, $sqlTemporal -ErrorAction SilentlyContinue
}

# Credenciales para el backend (Spring Boot lee solo config\application.properties al lado del jar; el resto de
# los valores que ya hubiera se conservan) y para los backups
$propiedades = Join-Path $app 'config\application.properties'
Set-PosPropiedades $propiedades ([ordered]@{
        DB_URL      = "jdbc:mysql://${Servidor}:$Puerto/${Base}?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true"
        DB_USERNAME = 'pos_app'
        DB_PASSWORD = $app_pass
    })
Write-MysqlCnf (Join-Path $backup 'credenciales.cnf') 'pos_backup' $backup_pass $Servidor $Puerto
Write-Host "Credenciales guardadas en $propiedades y $(Join-Path $backup 'credenciales.cnf') (solo administradores)."

# Que MySQL no atienda pedidos de otras computadoras de la red
if (-not $MyIni) {
    $MyIni = @((Join-Path $MysqlBin 'my.ini'), (Join-Path (Split-Path $MysqlBin) 'my.ini')) +
        @(Get-ChildItem 'C:\ProgramData\MySQL\MySQL Server*\my.ini' -ErrorAction SilentlyContinue | ForEach-Object FullName) |
        Where-Object { Test-Path $_ } | Select-Object -First 1
}
if ($MyIni -and (Test-Path $MyIni)) {
    $lineas = [Collections.Generic.List[string]](Get-Content $MyIni)
    $seccion = ''; $puesto = $false; $inicioMysqld = -1
    for ($i = 0; $i -lt $lineas.Count; $i++) {
        if ($lineas[$i] -match '^\s*\[(.+)\]') { $seccion = $Matches[1].Trim(); if ($seccion -eq 'mysqld') { $inicioMysqld = $i } }
        elseif ($seccion -eq 'mysqld' -and $lineas[$i] -match '^\s*#?\s*bind-address\s*=') { $lineas[$i] = 'bind-address=127.0.0.1'; $puesto = $true }
    }
    if (-not $puesto -and $inicioMysqld -ge 0) { $lineas.Insert($inicioMysqld + 1, 'bind-address=127.0.0.1'); $puesto = $true }
    if ($puesto) {
        Copy-Item $MyIni "$MyIni.antes-de-asegurar" -Force
        [IO.File]::WriteAllLines($MyIni, [string[]]$lineas, (New-Object Text.UTF8Encoding $false))
        Write-Host "$MyIni : MySQL atiende solo a esta computadora. Reinicialo para que tome el cambio." -ForegroundColor Yellow
    }
} else {
    Write-Host 'No encontré el my.ini: agregá bind-address=127.0.0.1 en la sección [mysqld] a mano.' -ForegroundColor Yellow
}

# phpMyAdmin deja editar la base desde el navegador con solo saber una contraseña
foreach ($pma in 'C:\xampp\phpMyAdmin', 'C:\xampp\phpmyadmin') {
    if (Test-Path $pma) {
        if ((Read-Host "Encontré phpMyAdmin en $pma. Para borrarlo escribí BORRAR (Enter lo deja)") -ceq 'BORRAR') {
            Remove-Item $pma -Recurse -Force
            Write-Host 'phpMyAdmin borrado.'
        } else {
            Write-Host 'phpMyAdmin quedó: no prendas Apache en el panel de XAMPP.' -ForegroundColor Yellow
        }
        break
    }
}
Write-Host ''
Write-Host 'Listo. Siguiente paso: backup\instalar.ps1 y después instalacion\instalar-backend.ps1 (como administrador).' -ForegroundColor Green
