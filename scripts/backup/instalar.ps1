# Instala las copias de seguridad diarias en la computadora del negocio. Se corre una sola vez (y de nuevo
# para cambiar algo: reemplaza la configuración y la tarea). No hace falta ser administrador de Windows.
#
# Ejemplo:
#   powershell -ExecutionPolicy Bypass -File instalar.ps1 -Usuario backup -CopiaExterna "C:\Users\Rosa\Google Drive\POS"
#
# Qué hace:
#   - Copia backup.ps1, restaurar.ps1 y comun.ps1 a la carpeta de instalación (C:\POS\backup).
#   - Pide la contraseña del usuario de MySQL y la guarda en credenciales.cnf, que solo puede leer
#     este usuario de Windows (y los administradores).
#   - Prueba la conexión, crea la tarea programada diaria y hace una primera copia para comprobar que anda.

param(
    [string]$Instalacion = 'C:\POS\backup',
    # A qué hora se hace la copia. Si a esa hora la computadora está apagada, se hace apenas se prende.
    [string]$Hora = '22:30',
    # Segunda copia fuera de la computadora: pendrive, carpeta de OneDrive o de Google Drive. Vacío = sin copia externa.
    [string]$CopiaExterna = '',
    [string]$Base = 'db_user',
    [string]$Usuario = 'root',
    [string]$Servidor = 'localhost',
    [int]$Puerto = 3306,
    # Carpeta bin de MySQL. Vacía = se busca sola (MySQL Server o XAMPP).
    [string]$MysqlBin = '',
    [int]$Dias = 30
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'comun.ps1')

$TAREA = 'POS - Copia de seguridad diaria'

if (-not $MysqlBin) {
    $candidatos = @(Get-ChildItem 'C:\Program Files\MySQL\MySQL Server*\bin', 'C:\Program Files\MariaDB*\bin', 'C:\xampp\mysql\bin' `
            -ErrorAction SilentlyContinue | Where-Object { Test-Path (Join-Path $_.FullName 'mysqldump.exe') } |
        Sort-Object FullName -Descending)
    if (-not $candidatos) { throw 'No encontré mysqldump.exe. Indicá la carpeta con -MysqlBin "C:\...\bin".' }
    $MysqlBin = $candidatos[0].FullName
}
Write-Host "MySQL: $MysqlBin"

# 1. Scripts y carpeta de copias
$copias = Join-Path $Instalacion 'copias'
New-Item -ItemType Directory -Force $copias | Out-Null
'backup.ps1', 'restaurar.ps1', 'comun.ps1' | ForEach-Object {
    $origen = Join-Path $PSScriptRoot $_
    $destino = Join-Path $Instalacion $_
    if ((Resolve-Path $origen).Path -ne [IO.Path]::GetFullPath($destino)) { Copy-Item $origen $destino -Force }
}

# 2. Credenciales de MySQL, legibles solo por este usuario de Windows y los administradores
$seguro = Read-Host "Contraseña de MySQL para '$Usuario' (Enter si no tiene)" -AsSecureString
$contrasena = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($seguro))
$escapada = $contrasena.Replace('\', '\\').Replace('"', '\"')
$credenciales = Join-Path $Instalacion 'credenciales.cnf'
$cnf = "[client]`r`nuser=$Usuario`r`npassword=`"$escapada`"`r`nhost=$Servidor`r`nport=$Puerto`r`n"
[IO.File]::WriteAllText($credenciales, $cnf, (New-Object Text.UTF8Encoding $false))
$acl = Get-Acl $credenciales
$acl.SetAccessRuleProtection($true, $false)
$acl.Access | ForEach-Object { $acl.RemoveAccessRule($_) | Out-Null }
foreach ($quien in "$env:USERDOMAIN\$env:USERNAME", 'NT AUTHORITY\SYSTEM', 'BUILTIN\Administrators') {
    $acl.AddAccessRule((New-Object Security.AccessControl.FileSystemAccessRule($quien, 'FullControl', 'Allow')))
}
Set-Acl $credenciales $acl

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

# 5. Tarea programada. Corre con este usuario de Windows (así llega a su OneDrive o Google Drive) y sin guardar
#    su contraseña: necesita que la sesión esté iniciada, como en una caja. Si a la hora indicada la computadora
#    estaba apagada, la copia se hace apenas se prende (StartWhenAvailable). Si falla, reintenta 3 veces.
$accion = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$(Join-Path $Instalacion 'backup.ps1')`""
$disparador = New-ScheduledTaskTrigger -Daily -At $Hora
$ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -ExecutionTimeLimit (New-TimeSpan -Hours 1) -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 10)
$principal = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive
Register-ScheduledTask -TaskName $TAREA -Action $accion -Trigger $disparador -Settings $ajustes -Principal $principal `
    -Description "Copia de seguridad de la base del POS. Ver $(Join-Path $copias 'backup.log')" -Force | Out-Null
Write-Host "Tarea programada '$TAREA': todos los días a las $Hora"

# 6. Primera copia, para comprobar que todo anda
& (Join-Path $Instalacion 'backup.ps1')
$estado = Get-Content (Join-Path $copias 'estado.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if ($estado.error -or $estado.copiaExterna -eq $false) {
    Write-Host "La primera copia FALLÓ: $($estado.error)$($estado.errorExterna)" -ForegroundColor Red
    exit 1
}
Write-Host "Primera copia OK: $($estado.archivo)" -ForegroundColor Green
Write-Host ''
Write-Host "Último paso: en la configuración del backend definir BACKUP_DIR=$copias y reiniciarlo,"
Write-Host 'para que el administrador vea en la app si las copias dejan de hacerse.'
