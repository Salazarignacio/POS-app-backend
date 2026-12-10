# Funciones compartidas por backup.ps1, restaurar.ps1 e instalar.ps1. No se ejecuta solo.

function Read-BackupConfig([string]$Ruta) {
    if (-not (Test-Path $Ruta)) { throw "No existe $Ruta. Corré primero instalar.ps1." }
    return Get-Content $Ruta -Raw -Encoding UTF8 | ConvertFrom-Json
}

# Ejecuta un programa de MySQL y devuelve su salida de error; si termina mal, corta con ese error.
# StandardInput: archivo que se le pasa como entrada (para restaurar un .sql).
function Invoke-MysqlTool([string]$Exe, [string[]]$Argumentos, [string]$StandardInput) {
    if (-not (Test-Path $Exe)) { throw "No se encontró $Exe. Revisá 'mysqlBin' en config.json." }
    $errores = [IO.Path]::GetTempFileName()
    $salida = [IO.Path]::GetTempFileName()
    try {
        $citados = $Argumentos | ForEach-Object { if ($_ -match '\s') { '"' + $_ + '"' } else { $_ } }
        $opciones = @{
            FilePath = $Exe; ArgumentList = ($citados -join ' '); Wait = $true; PassThru = $true; NoNewWindow = $true
            RedirectStandardError = $errores; RedirectStandardOutput = $salida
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
        return $mensaje
    } finally {
        Remove-Item $errores, $salida -ErrorAction SilentlyContinue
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
