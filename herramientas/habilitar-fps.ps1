# Le da a tu usuario de Windows el permiso para que la Mezcladora mida los FPS de los juegos.
# Te suma al grupo de Windows «Usuarios del registro de rendimiento» (el mismo permiso que usan
# los programas que muestran FPS). Se hace una sola vez por PC; pide permiso de administrador.
param([string]$Usuario)

$ErrorActionPreference = 'Stop'
$grupo = 'S-1-5-32-559'

function Terminar($texto, $color) {
    Write-Host ''
    Write-Host $texto -ForegroundColor $color
    # La ventana de administrador queda abierta para que se lea el resultado (salvo en las pruebas).
    if ($Usuario -and -not $env:CI) { Read-Host 'Tocá Enter para cerrar esta ventana' | Out-Null }
    exit 0
}

Write-Host ''
Write-Host '=== Mezcladora: permiso para medir los FPS ===' -ForegroundColor Green

if (-not $Usuario) {
    # Primera vuelta, sin permisos de administrador: se fija si ya está y si no, pide permiso.
    $yo = [Security.Principal.WindowsIdentity]::GetCurrent()
    if ($yo.Groups.Value -contains $grupo) {
        Terminar 'Tu usuario ya tiene el permiso. Si el celu sigue sin mostrar los FPS, reiniciá la PC.' Green
    }
    Write-Host ''
    Write-Host 'Windows te va a preguntar si dejás hacer cambios: tocá «Sí».' -ForegroundColor Cyan
    $argumentos = "-NoProfile -ExecutionPolicy Bypass -File `"$PSCommandPath`" -Usuario $($yo.User.Value)"
    try {
        Start-Process powershell -Verb RunAs -ArgumentList $argumentos -Wait
    } catch {
        Terminar 'No se dio el permiso de administrador, así que no cambié nada.' Yellow
    }
    Write-Host ''
    Write-Host 'Si la otra ventana dijo «Permiso dado», cerrá sesión en Windows (o reiniciá) una vez' -ForegroundColor Green
    Write-Host 'y los FPS aparecen en el celu.' -ForegroundColor Green
    exit 0
}

# Segunda vuelta, como administrador: suma el usuario (por su SID) al grupo.
try {
    try {
        Add-LocalGroupMember -SID $grupo -Member $Usuario
    } catch [System.Management.Automation.CommandNotFoundException] {
        $nombre = [Security.Principal.SecurityIdentifier]::new($grupo).Translate([Security.Principal.NTAccount]).Value -replace '^.*\\', ''
        ([ADSI]"WinNT://./$nombre,group").Add("WinNT://$Usuario")
    } catch {
        # Si ya estaba en el grupo no hay nada que hacer.
        if ($_.Exception.GetType().Name -ne 'MemberExistsException') { throw }
    }
    Terminar 'Permiso dado. Ya podés cerrar esta ventana.' Green
} catch {
    Write-Host ''
    Write-Host "No se pudo: $($_.Exception.Message)" -ForegroundColor Red
    if (-not $env:CI) { Read-Host 'Tocá Enter para cerrar esta ventana' | Out-Null }
    exit 1
}
