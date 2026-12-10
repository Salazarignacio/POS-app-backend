# Último paso de la instalación en el negocio: deja el backend arrancando solo con Windows. Se corre en una ventana
# de PowerShell abierta "como administrador", después de asegurar-mysql.ps1 y backup\instalar.ps1.
#
#   powershell -ExecutionPolicy Bypass -File instalar-backend.ps1 -Jar C:\ruta\producto-api-1.0-SNAPSHOT.jar
#
# Qué hace (se puede correr de nuevo para actualizar el jar: conserva la configuración):
#   - Copia el jar a C:\POS\app\pos-backend.jar.
#   - Completa C:\POS\app\config\application.properties (Spring Boot lo lee solo): contraseña del administrador
#     principal, clave para firmar las sesiones, carpeta de backups (para el aviso en la app), CORS y log.
#     Junto con las credenciales de MySQL que dejó asegurar-mysql.ps1, ese archivo solo lo pueden leer los
#     administradores de Windows: la cajera no puede ver ninguna contraseña.
#   - Crea la tarea programada "POS - Backend": arranca con Windows como SYSTEM (antes de que alguien inicie
#     sesión) y, si el backend se cae, lo vuelve a levantar a los 2 minutos.

param(
    [string]$Jar = '',
    [string]$Raiz = 'C:\POS',
    [int]$Puerto = 8080,
    # Desde dónde se abre la app (el frontend). Por defecto, cualquier puerto de esta misma computadora.
    [string]$CorsOrigins = 'http://localhost:*,http://127.0.0.1:*',
    # java.exe (17 o más nuevo). Vacío = JAVA_HOME o el que esté en el PATH.
    [string]$Java = '',
    [switch]$CambiarContrasenaAdmin
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '..\backup\comun.ps1')

$TAREA = 'POS - Backend'
if (-not (Test-EsAdministrador)) { throw 'Abrí PowerShell como administrador (clic derecho > Ejecutar como administrador).' }

$app = Join-Path $Raiz 'app'
$propiedades = Join-Path $app 'config\application.properties'
if (-not (Test-Path $propiedades) -or -not (Select-String -Path $propiedades -Pattern '^DB_PASSWORD=' -Quiet)) {
    throw "Falta $propiedades con las credenciales de MySQL: corré primero asegurar-mysql.ps1."
}

# Java
if (-not $Java) {
    $Java = @($(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' }), (Get-Command java.exe -ErrorAction SilentlyContinue).Source) |
        Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
    if (-not $Java) { throw 'No encontré Java. Instalá Java 17 (por ejemplo Eclipse Temurin 17 JRE) o indicá -Java "C:\...\java.exe".' }
}
Write-Host "Java: $Java"

# Jar: el indicado o el último compilado en target\
if (-not $Jar) {
    $Jar = Get-ChildItem (Join-Path $PSScriptRoot '..\..\target') -Filter 'producto-api-*.jar' -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1 -ExpandProperty FullName
    if (-not $Jar) { throw 'No encontré el jar. Compilalo con "mvn package -DskipTests" o indicá -Jar "C:\...\producto-api.jar".' }
}
$destino = Join-Path $app 'pos-backend.jar'

# Si ya está corriendo (actualización), se frena para poder reemplazar el jar
if (Get-ScheduledTask -TaskName $TAREA -ErrorAction SilentlyContinue) {
    Stop-ScheduledTask -TaskName $TAREA
    Start-Sleep -Seconds 3
}
Copy-Item $Jar $destino -Force
Write-Host "Backend: $destino"

# Configuración. La contraseña del administrador principal se pide la primera vez (o con -CambiarContrasenaAdmin).
$actuales = Get-Content $propiedades -Encoding UTF8
$valores = [ordered]@{
    'server.port'       = $Puerto
    'CORS_ORIGINS'      = $CorsOrigins
    'logging.file.name' = (Join-Path $app 'logs\backend.log')
}
if ($CambiarContrasenaAdmin -or -not ($actuales -match '^ADMIN_PASSWORD=')) {
    do {
        $admin = Read-Contrasena "Contraseña del usuario 'admin' de la app (mínimo 10 caracteres; es la del dueño)"
        $repetida = Read-Contrasena 'Repetila'
        if ($admin.Length -lt 10) { Write-Host 'Tiene que tener al menos 10 caracteres.' -ForegroundColor Yellow }
        elseif ($admin -ne $repetida) { Write-Host 'No coinciden.' -ForegroundColor Yellow }
    } while ($admin.Length -lt 10 -or $admin -ne $repetida)
    $valores['ADMIN_PASSWORD'] = $admin
}
# Clave para firmar las sesiones: al azar y fija (si cambiara, todos tendrían que volver a iniciar sesión)
if (-not ($actuales -match '^JWT_SECRET=')) { $valores['JWT_SECRET'] = New-PosSecret 48 }
$copias = Join-Path $Raiz 'backup\copias'
if (Test-Path $copias) { $valores['BACKUP_DIR'] = $copias }
else { Write-Host 'No están instaladas las copias de seguridad (backup\instalar.ps1): la app no va a avisar si faltan.' -ForegroundColor Yellow }
Set-PosPropiedades $propiedades $valores
New-Item -ItemType Directory -Force (Join-Path $app 'logs') | Out-Null
Protect-PosPath $app

# Tarea: arranca con Windows como SYSTEM, sin límite de tiempo, y se reinicia sola si el backend se cae
$accion = New-ScheduledTaskAction -Execute $Java -Argument "-XX:+UseSerialGC -XX:MaxRAMPercentage=50 -jar `"$destino`"" `
    -WorkingDirectory $app
$disparador = New-ScheduledTaskTrigger -AtStartup
$ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -ExecutionTimeLimit ([TimeSpan]::Zero) -RestartCount 999 -RestartInterval (New-TimeSpan -Minutes 2) -MultipleInstances IgnoreNew
$principal = New-ScheduledTaskPrincipal -UserId 'S-1-5-18' -LogonType ServiceAccount -RunLevel Highest
Register-ScheduledTask -TaskName $TAREA -Action $accion -Trigger $disparador -Settings $ajustes -Principal $principal `
    -Description "Backend del POS (puerto $Puerto). Log: $(Join-Path $app 'logs\backend.log')" -Force | Out-Null
Start-ScheduledTask -TaskName $TAREA
Write-Host "Tarea '$TAREA' creada: arranca con Windows. Esperando que el backend responda..."

$limite = (Get-Date).AddMinutes(3)
$anda = $false
do {
    Start-Sleep -Seconds 5
    try { $anda = (Invoke-WebRequest "http://localhost:$Puerto/api/negocio" -UseBasicParsing -TimeoutSec 5).StatusCode -eq 200 } catch { }
} until ($anda -or (Get-Date) -gt $limite)

if ($anda) {
    Write-Host "Backend funcionando en http://localhost:$Puerto" -ForegroundColor Green
} else {
    Write-Host "El backend no respondió en 3 minutos. Últimas líneas del log:" -ForegroundColor Red
    Get-Content (Join-Path $app 'logs\backend.log') -Tail 25 -ErrorAction SilentlyContinue
    exit 1
}
