# Instala las copias de seguridad diarias en la computadora del negocio. Se corre una vez, en una ventana de
# PowerShell abierta "como administrador" (y de nuevo para cambiar algo: reemplaza la configuración y la tarea).
#
# Ejemplo:
#   powershell -ExecutionPolicy Bypass -File instalar.ps1 -CopiaExterna "C:\Users\Rosa\OneDrive\POS"
#
# Qué hace:
#   - Copia backup.ps1, restaurar.ps1 y comun.ps1 a la carpeta de instalación (C:\POS\backup), protegida: la
#     cajera, con un usuario común de Windows, no puede leer las credenciales, ni borrar copias, ni tocar la tarea.
#   - Usa las credenciales de solo lectura que dejó instalacion\asegurar-mysql.ps1 (usuario pos_backup). Si no
#     están (o con -PedirCredenciales), pide usuario y contraseña de MySQL.
#   - Prueba la conexión, crea la tarea programada diaria y la corre una vez para comprobar que anda.
#
# La tarea corre como SYSTEM: no depende de que haya alguien con la sesión iniciada ni de su contraseña.
# Por eso la copia externa tiene que ser una carpeta común del disco o un pendrive: sirve la carpeta de OneDrive, o
# la de Google Drive en modo "Duplicar archivos" (en modo "Transmitir" es una unidad G: que SYSTEM no ve).

param(
    [string]$Instalacion = 'C:\POS\backup',
    # A qué hora se hace la copia. Si a esa hora la computadora está apagada, se hace apenas se prende.
    [string]$Hora = '22:30',
    # Segunda copia fuera de la computadora: pendrive o carpeta de OneDrive o Google Drive. Vacío = sin copia externa.
    [string]$CopiaExterna = '',
    [string]$Base = 'db_user',
    [string]$Servidor = 'localhost',
    [int]$Puerto = 3306,
    # Carpeta bin de MySQL. Vacía = se busca sola (MySQL Server, MariaDB o XAMPP).
    [string]$MysqlBin = '',
    [int]$Dias = 30,
    [switch]$PedirCredenciales
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'comun.ps1')

$TAREA = 'POS - Copia de seguridad diaria'

if (-not (Test-EsAdministrador)) { throw 'Abrí PowerShell como administrador (clic derecho > Ejecutar como administrador).' }
if (-not $MysqlBin) { $MysqlBin = Find-MysqlBin }
Write-Host "MySQL: $MysqlBin"

# 1. Scripts y carpeta de copias, protegidas
$copias = Join-Path $Instalacion 'copias'
New-Item -ItemType Directory -Force $copias | Out-Null
Protect-PosPath $Instalacion
'backup.ps1', 'restaurar.ps1', 'comun.ps1' | ForEach-Object {
    $origen = Join-Path $PSScriptRoot $_
    $destino = Join-Path $Instalacion $_
    if ((Resolve-Path $origen).Path -ne [IO.Path]::GetFullPath($destino)) { Copy-Item $origen $destino -Force }
}

# 2. Credenciales: las de solo lectura de asegurar-mysql.ps1 o, si no hay, las que se escriban ahora
$credenciales = Join-Path $Instalacion 'credenciales.cnf'
if ($PedirCredenciales -or -not (Test-Path $credenciales)) {
    Write-Host 'Conviene un usuario de MySQL de solo lectura (instalacion\asegurar-mysql.ps1 crea pos_backup).' -ForegroundColor Yellow
    $usuario = Read-Host 'Usuario de MySQL para las copias'
    Write-MysqlCnf $credenciales $usuario (Read-Contrasena "Contraseña de '$usuario' (Enter si no tiene)") $Servidor $Puerto
} else {
    Write-Host "Credenciales: $credenciales"
}

# 3. Que la conexión ande antes de programar nada
Invoke-MysqlTool (Join-Path $MysqlBin 'mysql.exe') @("--defaults-extra-file=$credenciales", '-e', 'SELECT 1', $Base) | Out-Null
Write-Host "Conexión a la base '$Base': OK"

# 4. Configuración
Write-JsonFile (Join-Path $Instalacion 'config.json') ([ordered]@{
        mysqlBin     = $MysqlBin
        base         = $Base
        carpeta      = $copias
        copiaExterna = $(if ($CopiaExterna) { $CopiaExterna } else { $null })
        dias         = $Dias
    })

# 5. Tarea programada como SYSTEM. Si a la hora indicada la computadora estaba apagada, la copia se hace apenas
#    se prende (StartWhenAvailable). Si falla, reintenta 3 veces. Un usuario común no la puede ver ni desactivar.
$accion = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$(Join-Path $Instalacion 'backup.ps1')`""
$disparador = New-ScheduledTaskTrigger -Daily -At $Hora
$ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -ExecutionTimeLimit (New-TimeSpan -Hours 1) -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 10)
$principal = New-ScheduledTaskPrincipal -UserId 'S-1-5-18' -LogonType ServiceAccount -RunLevel Highest
Register-ScheduledTask -TaskName $TAREA -Action $accion -Trigger $disparador -Settings $ajustes -Principal $principal `
    -Description "Copia de seguridad de la base del POS. Ver $(Join-Path $copias 'backup.log')" -Force | Out-Null
Write-Host "Tarea programada '$TAREA': todos los días a las $Hora"

# 6. Primera copia hecha por la tarea misma (como SYSTEM), para comprobar que todo anda como va a andar de noche
$estadoJson = Join-Path $copias 'estado.json'
$antes = if (Test-Path $estadoJson) { (Get-Item $estadoJson).LastWriteTime } else { [datetime]::MinValue }
Start-ScheduledTask -TaskName $TAREA
Write-Host 'Haciendo la primera copia...'
$limite = (Get-Date).AddMinutes(10)
do {
    Start-Sleep -Seconds 3
    $listo = (Test-Path $estadoJson) -and (Get-Item $estadoJson).LastWriteTime -gt $antes -and
        (Get-ScheduledTask -TaskName $TAREA).State -ne 'Running'
} until ($listo -or (Get-Date) -gt $limite)
if (-not $listo) { throw "La primera copia no terminó en 10 minutos. Mirá $(Join-Path $copias 'backup.log')." }
$estado = Get-Content $estadoJson -Raw -Encoding UTF8 | ConvertFrom-Json
if ($estado.error -or $estado.copiaExterna -eq $false) {
    Write-Host "La primera copia FALLÓ: $($estado.error)$($estado.errorExterna)" -ForegroundColor Red
    exit 1
}
Write-Host "Primera copia OK: $($estado.archivo)" -ForegroundColor Green
Write-Host ''
Write-Host 'Siguiente paso: instalacion\instalar-backend.ps1 (configura BACKUP_DIR para el aviso en la app).'
