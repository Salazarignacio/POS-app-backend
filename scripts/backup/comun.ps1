# Funciones compartidas por backup.ps1, restaurar.ps1 e instalar.ps1. No se ejecuta solo.

function Read-BackupConfig([string]$Ruta) {
    if (-not (Test-Path $Ruta)) { throw "No existe $Ruta. Corré primero instalar.ps1." }
    return Get-Content $Ruta -Raw -Encoding UTF8 | ConvertFrom-Json
}

# Ejecuta un programa de MySQL y devuelve su salida de error; si termina mal, corta con ese error.
# StandardInput: archivo que se le pasa como entrada (para restaurar un .sql).
# -Salida: devuelve lo que el programa escribió en la salida normal (por ejemplo, el resultado de un SELECT).
function Invoke-MysqlTool([string]$Exe, [string[]]$Argumentos, [string]$StandardInput, [switch]$Salida) {
    if (-not (Test-Path $Exe)) { throw "No se encontró $Exe. Revisá 'mysqlBin' en config.json." }
    $errores = [IO.Path]::GetTempFileName()
    $archivoSalida = [IO.Path]::GetTempFileName()
    try {
        $citados = $Argumentos | ForEach-Object { if ($_ -match '\s') { '"' + $_ + '"' } else { $_ } }
        $opciones = @{
            FilePath = $Exe; ArgumentList = ($citados -join ' '); Wait = $true; PassThru = $true; NoNewWindow = $true
            RedirectStandardError = $errores; RedirectStandardOutput = $archivoSalida
        }
        if ($StandardInput) { $opciones.RedirectStandardInput = $StandardInput }
        $proceso = Start-Process @opciones
        $mensaje = (Get-Content $errores -Raw -ErrorAction SilentlyContinue)
        if ($mensaje) { $mensaje = $mensaje.Trim() }
        if ($proceso.ExitCode -ne 0) {
            if (-not $mensaje) { $mensaje = "terminó con código $($proceso.ExitCode)" }
            $programa = [IO.Path]::GetFileName($Exe)
            if (-not $mensaje.StartsWith($programa)) { $mensaje = "${programa}: $mensaje" }
            throw $mensaje
        }
        if ($Salida) { return [IO.File]::ReadAllText($archivoSalida) }
        return $mensaje
    } finally {
        Remove-Item $errores, $archivoSalida -ErrorAction SilentlyContinue
    }
}

# Copia completa de la base a un archivo .sql. Verifica que el volcado haya terminado entero.
function Export-PosDatabase($Config, [string]$Credenciales, [string]$Destino) {
    $mysqldump = Join-Path $Config.mysqlBin 'mysqldump.exe'
    # --defaults-extra-file tiene que ir primero. --single-transaction: copia consistente sin frenar las ventas.
    # --no-tablespaces: no pide el permiso PROCESS (un usuario solo para backups no lo necesita).
    $argumentos = @("--defaults-extra-file=$Credenciales", '--single-transaction', '--quick', '--triggers',
        '--no-tablespaces', '--default-character-set=utf8mb4', "--result-file=$Destino", $Config.base)
    Invoke-MysqlTool $mysqldump $argumentos | Out-Null
    $final = Get-Content $Destino -Tail 1 -ErrorAction SilentlyContinue
    if ($final -notmatch 'Dump completed') {
        throw "La copia quedó incompleta (el archivo no termina con 'Dump completed')."
    }
}

function Get-FechaIso { Get-Date -Format 'yyyy-MM-ddTHH:mm:sszzz' }

# JSON sin BOM (la API lo lee con Jackson) y escrito de una vez: nunca queda a medio escribir.
function Write-JsonFile([string]$Ruta, $Datos) {
    $temporal = "$Ruta.tmp"
    [IO.File]::WriteAllText($temporal, ($Datos | ConvertTo-Json), (New-Object Text.UTF8Encoding $false))
    Move-Item $temporal $Ruta -Force
}

# ----- Seguridad de la instalación -----

function Test-EsAdministrador {
    ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
        [Security.Principal.WindowsBuiltInRole]::Administrator)
}

# Deja una carpeta o archivo accesible solo para SYSTEM (el backend y los backups corren así), los administradores
# de Windows y quien está instalando (el dueño o el técnico). Una cajera con un usuario común no puede ni abrirla.
function Protect-PosPath([string]$Ruta) {
    # Solo los permisos de acceso: Get-Acl/Set-Acl también tocan la auditoría y eso pide privilegios de más
    $item = Get-Item $Ruta -Force
    $acl = $item.GetAccessControl('Access')
    $acl.SetAccessRuleProtection($true, $false)
    @($acl.Access) | ForEach-Object { $acl.RemoveAccessRule($_) | Out-Null }
    $herencia = if ($item.PSIsContainer) { 'ContainerInherit,ObjectInherit' } else { 'None' }
    # Por SID: los nombres de los grupos cambian con el idioma de Windows (Administradores / Administrators)
    $quienes = @(
        (New-Object Security.Principal.SecurityIdentifier 'S-1-5-18'),      # SYSTEM
        (New-Object Security.Principal.SecurityIdentifier 'S-1-5-32-544'),  # Administradores
        [Security.Principal.WindowsIdentity]::GetCurrent().User
    )
    foreach ($quien in $quienes) {
        $acl.AddAccessRule((New-Object Security.AccessControl.FileSystemAccessRule($quien, 'FullControl', $herencia, 'None', 'Allow')))
    }
    $item.SetAccessControl($acl)
}

# Contraseña al azar que nadie necesita saber (la usan solo el backend o los backups). Sin comillas ni barras.
function New-PosSecret([int]$Bytes = 24) {
    $azar = New-Object byte[] $Bytes
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($azar)
    [Convert]::ToBase64String($azar).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

# Archivo de credenciales para los programas de MySQL (--defaults-extra-file), protegido.
function Write-MysqlCnf([string]$Ruta, [string]$Usuario, [string]$Contrasena, [string]$Servidor, [int]$Puerto) {
    $escapada = $Contrasena.Replace('\', '\\').Replace('"', '\"')
    $cnf = "[client]`r`nuser=$Usuario`r`npassword=`"$escapada`"`r`nhost=$Servidor`r`nport=$Puerto`r`n"
    [IO.File]::WriteAllText($Ruta, $cnf, (New-Object Text.UTF8Encoding $false))
    Protect-PosPath $Ruta
}

# Pide una contraseña sin mostrarla. Si la entrada viene redirigida (instalación automatizada), la lee de ahí.
function Read-Contrasena([string]$Pregunta) {
    # Con Read-Host, igual que las otras preguntas: si se mezclan lectores, uno se queda con lo que le tocaba al otro
    if ([Console]::IsInputRedirected) { return [string](Read-Host $Pregunta) }
    $seguro = Read-Host $Pregunta -AsSecureString
    $puntero = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($seguro)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($puntero) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($puntero) }
}

# Busca la carpeta bin de MySQL (MySQL Server, MariaDB o XAMPP).
function Find-MysqlBin {
    $candidatos = @(Get-ChildItem 'C:\Program Files\MySQL\MySQL Server*\bin', 'C:\Program Files\MariaDB*\bin', 'C:\xampp\mysql\bin' `
            -ErrorAction SilentlyContinue | Where-Object { Test-Path (Join-Path $_.FullName 'mysqldump.exe') } |
        Sort-Object FullName -Descending)
    if (-not $candidatos) { throw 'No encontré MySQL. Indicá la carpeta bin con -MysqlBin "C:\...\bin".' }
    return $candidatos[0].FullName
}

# Agrega o cambia valores en el application.properties del backend instalado, conservando los demás, y lo protege.
# Las barras invertidas se escriben dobles: en un .properties la barra sola es un carácter de escape.
function Set-PosPropiedades([string]$Ruta, $Valores) {
    New-Item -ItemType Directory -Force (Split-Path $Ruta) | Out-Null
    $todos = [ordered]@{}
    if (Test-Path $Ruta) {
        Get-Content $Ruta -Encoding UTF8 | Where-Object { $_ -match '^\s*([^#!\s=:]+)\s*=(.*)$' } |
            ForEach-Object { $todos[$Matches[1]] = $Matches[2] }
    }
    foreach ($clave in $Valores.Keys) {
        # Spring Boot lee los .properties como Latin-1: lo que no es ASCII (una ñ en una contraseña) va como \uXXXX
        $todos[$clave] = -join ([string]$Valores[$clave]).Replace('\', '\\').ToCharArray().ForEach({
                if ([int]$_ -lt 128) { [string]$_ } else { '\u{0:x4}' -f [int]$_ } })
    }
    $lineas = @('# Configuracion del POS en este negocio. Solo la pueden leer los administradores de Windows.') +
        @($todos.Keys | ForEach-Object { "$_=$($todos[$_])" })
    [IO.File]::WriteAllLines($Ruta, [string[]]$lineas, (New-Object Text.UTF8Encoding $false))
    Protect-PosPath $Ruta
}
