# Vuelve la base del POS al estado de una copia de seguridad.
#
#   powershell -ExecutionPolicy Bypass -File C:\POS\backup\restaurar.ps1
#   powershell -ExecutionPolicy Bypass -File C:\POS\backup\restaurar.ps1 -Archivo "E:\POS\pos-2026-12-09_2230.zip"
#
# Sin -Archivo muestra las últimas copias para elegir. Antes de pisar nada guarda el estado actual de la base
# en copias\antes-de-restaurar-*.sql, por si se eligió la copia equivocada.
# IMPORTANTE: que nadie esté vendiendo mientras tanto. Si el backend corre como servicio de Windows, pasá su
# nombre con -Servicio y se detiene y se vuelve a arrancar solo.

param(
    [string]$Archivo = '',
    [string]$Servicio = '',
    [string]$Config = (Join-Path $PSScriptRoot 'config.json')
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'comun.ps1')

$cfg = Read-BackupConfig $Config
$credenciales = Join-Path $PSScriptRoot 'credenciales.cnf'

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

$temporal = Join-Path ([IO.Path]::GetTempPath()) "pos-restaurar-$(Get-Random)"
try {
    if ($Servicio) { Stop-Service $Servicio; Write-Host "Servicio $Servicio detenido." }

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
        @("--defaults-extra-file=$credenciales", '--default-character-set=utf8mb4', $cfg.base) $sql | Out-Null
    Write-Host "Listo: la base '$($cfg.base)' quedó como en la copia." -ForegroundColor Green
} finally {
    Remove-Item $temporal -Recurse -Force -ErrorAction SilentlyContinue
    if ($Servicio) { Start-Service $Servicio; Write-Host "Servicio $Servicio arrancado." }
}
