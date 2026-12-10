# Vuelve la base del POS al estado de una copia de seguridad.
#
#   powershell -ExecutionPolicy Bypass -File C:\POS\backup\restaurar.ps1
#   powershell -ExecutionPolicy Bypass -File C:\POS\backup\restaurar.ps1 -Archivo "E:\POS\pos-2026-12-09_2230.zip"
#
# Sin -Archivo muestra las últimas copias para elegir. Antes de pisar nada guarda el estado actual de la base
# en copias\antes-de-restaurar-*.sql, por si se eligió la copia equivocada.
# Se corre como administrador y pide la contraseña de root de MySQL: las credenciales guardadas para las copias son
# de solo lectura. Que nadie esté vendiendo mientras tanto: si el backend está instalado como tarea
# ("POS - Backend", ver instalacion\instalar-backend.ps1), se detiene y se vuelve a arrancar solo.

param(
    [string]$Archivo = '',
    [string]$Config = (Join-Path $PSScriptRoot 'config.json')
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'comun.ps1')

$cfg = Read-BackupConfig $Config
$credenciales = Join-Path $PSScriptRoot 'credenciales.cnf'
$TAREA_BACKEND = 'POS - Backend'

if (-not $Archivo) {
    $copias = @(Get-ChildItem $cfg.carpeta -Filter 'pos-*.zip' | Sort-Object LastWriteTime -Descending | Select-Object -First 15)
    if (-not $copias) { throw "No hay copias en $($cfg.carpeta)." }
    Write-Host 'Copias disponibles (la 1 es la más nueva):'
    for ($i = 0; $i -lt $copias.Count; $i++) {
        Write-Host ("  {0,2}. {1:dd/MM/yyyy HH:mm}  {2}" -f ($i + 1), $copias[$i].LastWriteTime, $copias[$i].Name)
    }
    $eleccion = Read-Host 'Número de la copia a restaurar'
    if (-not ($eleccion -match '^\d+$') -or [int]$eleccion -lt 1 -or [int]$eleccion -gt $copias.Count) {
        throw 'Número inválido: no se cambió nada.'
    }
    $Archivo = $copias[[int]$eleccion - 1].FullName
}
if (-not (Test-Path $Archivo)) { throw "No existe $Archivo" }

Write-Host ''
Write-Host "Se va a REEMPLAZAR todo el contenido de la base '$($cfg.base)' por la copia:" -ForegroundColor Yellow
Write-Host "  $Archivo" -ForegroundColor Yellow
Write-Host 'Las ventas y cambios hechos después de esa copia se pierden (quedan en el resguardo previo).' -ForegroundColor Yellow
if ((Read-Host 'Escribí RESTAURAR para confirmar') -cne 'RESTAURAR') {
    Write-Host 'Cancelado: no se cambió nada.'
    exit 1
}

# Contraseña de root (la que eligió el dueño en asegurar-mysql.ps1): se usa solo durante la restauración
$cnfRoot = Join-Path $PSScriptRoot "root-$(Get-Random).cnf"
$credencialesGuardadas = Get-Content $credenciales -Raw
$servidor = if ($credencialesGuardadas -match '(?m)^host=(.+)$') { $Matches[1].Trim() } else { 'localhost' }
$puerto = if ($credencialesGuardadas -match '(?m)^port=(\d+)') { [int]$Matches[1] } else { 3306 }
Write-MysqlCnf $cnfRoot 'root' (Read-Contrasena 'Contraseña de root de MySQL') $servidor $puerto

$backend = Get-ScheduledTask -TaskName $TAREA_BACKEND -ErrorAction SilentlyContinue
$temporal = Join-Path $cfg.carpeta "restaurando-$(Get-Random)"
try {
    Invoke-MysqlTool (Join-Path $cfg.mysqlBin 'mysql.exe') @("--defaults-extra-file=$cnfRoot", '-e', 'SELECT 1') | Out-Null
    if ($backend) { Stop-ScheduledTask -TaskName $TAREA_BACKEND; Write-Host 'Backend detenido.' }

    # Resguardo del estado actual. Si la base está tan rota que no se puede copiar, se avisa y se sigue.
    $resguardo = Join-Path $cfg.carpeta "antes-de-restaurar-$(Get-Date -Format 'yyyy-MM-dd_HHmm').sql"
    try {
        Export-PosDatabase $cfg $credenciales $resguardo
        Write-Host "Estado anterior guardado en $resguardo"
    } catch {
        Write-Host "No se pudo guardar el estado anterior: $($_.Exception.Message)" -ForegroundColor Red
        if ((Read-Host '¿Seguir igual? (s/n)') -ne 's') { throw 'Cancelado: no se cambió nada.' }
    }

    $sql = $Archivo
    if ($Archivo -like '*.zip') {
        Expand-Archive $Archivo -DestinationPath $temporal
        $sql = (Get-ChildItem $temporal -Filter '*.sql' | Select-Object -First 1).FullName
        if (-not $sql) { throw "El zip no tiene ningún .sql adentro." }
    }
    Invoke-MysqlTool (Join-Path $cfg.mysqlBin 'mysql.exe') `
        @("--defaults-extra-file=$cnfRoot", '--default-character-set=utf8mb4', $cfg.base) $sql | Out-Null
    Write-Host "Listo: la base '$($cfg.base)' quedó como en la copia." -ForegroundColor Green
} finally {
    Remove-Item $cnfRoot -ErrorAction SilentlyContinue
    Remove-Item $temporal -Recurse -Force -ErrorAction SilentlyContinue
    if ($backend) { Start-ScheduledTask -TaskName $TAREA_BACKEND; Write-Host 'Backend arrancado de nuevo.' }
}
