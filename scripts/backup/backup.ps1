# Copia de seguridad diaria de la base del POS. La corre la tarea programada que crea instalar.ps1.
#
# 1. Copia completa de la base (mysqldump) comprimida en .zip: copias\pos-AAAA-MM-DD_HHMM.zip
# 2. Borra las copias de más de N días (config.json: "dias"), pero nunca las 7 más nuevas.
# 3. Si hay "copiaExterna" (pendrive, OneDrive, Google Drive...), deja otra copia ahí.
# 4. Escribe copias\estado.json: la API lo lee y le avisa al administrador si algo falló.
# Todo queda anotado en copias\backup.log. Si falla, termina con código 1 (la tarea programada lo muestra).

param([string]$Config = (Join-Path $PSScriptRoot 'config.json'))

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'comun.ps1')

$MINIMO_A_GUARDAR = 7

$cfg = Read-BackupConfig $Config
$credenciales = Join-Path $PSScriptRoot 'credenciales.cnf'
$carpeta = $cfg.carpeta
New-Item -ItemType Directory -Force $carpeta | Out-Null
$rutaEstado = Join-Path $carpeta 'estado.json'
$log = Join-Path $carpeta 'backup.log'

function Write-BackupLog([string]$Texto) {
    Add-Content -Path $log -Value "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')  $Texto" -Encoding UTF8
}

function Remove-CopiasViejas([string]$Donde) {
    $limite = (Get-Date).AddDays(-[int]$cfg.dias)
    Get-ChildItem $Donde -Filter 'pos-*.zip' | Sort-Object LastWriteTime -Descending |
        Select-Object -Skip $MINIMO_A_GUARDAR | Where-Object { $_.LastWriteTime -lt $limite } |
        ForEach-Object { Remove-Item $_.FullName; Write-BackupLog "Borrada por vieja: $($_.FullName)" }
}

# Se parte del estado anterior: si esta copia falla, la última buena sigue registrada
$anterior = $null
if (Test-Path $rutaEstado) {
    try { $anterior = Get-Content $rutaEstado -Raw -Encoding UTF8 | ConvertFrom-Json } catch { }
}
$estado = [ordered]@{
    ultimaOk      = $(if ($anterior) { $anterior.ultimaOk } else { $null })
    archivo       = $(if ($anterior) { $anterior.archivo } else { $null })
    bytes         = $(if ($anterior) { $anterior.bytes } else { $null })
    copiaExterna  = $null
    errorExterna  = $null
    ultimoIntento = Get-FechaIso
    error         = $null
}

$sql = $null
try {
    $nombre = "pos-$(Get-Date -Format 'yyyy-MM-dd_HHmm')"
    $sql = Join-Path $carpeta "$nombre.sql"
    $zip = Join-Path $carpeta "$nombre.zip"

    Export-PosDatabase $cfg $credenciales $sql
    Compress-Archive -Path $sql -DestinationPath $zip -Force
    Remove-Item $sql
    $sql = $null

    $estado.ultimaOk = Get-FechaIso
    $estado.archivo = $zip
    $estado.bytes = (Get-Item $zip).Length
    Write-BackupLog "OK: $zip ($([math]::Round($estado.bytes / 1KB)) KB)"
    Remove-CopiasViejas $carpeta

    if ($cfg.copiaExterna) {
        try {
            New-Item -ItemType Directory -Force $cfg.copiaExterna | Out-Null
            Copy-Item $zip $cfg.copiaExterna -Force
            Remove-CopiasViejas $cfg.copiaExterna
            $estado.copiaExterna = $true
            Write-BackupLog "Copiada a $($cfg.copiaExterna)"
        } catch {
            $estado.copiaExterna = $false
            $estado.errorExterna = $_.Exception.Message
            Write-BackupLog "ERROR al copiar a $($cfg.copiaExterna): $($_.Exception.Message)"
        }
    }
} catch {
    $estado.error = $_.Exception.Message
    Write-BackupLog "ERROR: $($_.Exception.Message)"
    if ($sql) { Remove-Item $sql -ErrorAction SilentlyContinue }
}

Write-JsonFile $rutaEstado $estado
if ($estado.error -or $estado.copiaExterna -eq $false) { exit 1 }
exit 0
