# Prepara la conexión de la Mezcladora con Discord.
# Te guía para crear la «aplicación» de Discord y guarda su ID y su clave SOLO en esta PC,
# en %APPDATA%\mezcladora\discord.json. No se sube a GitHub ni se le pasa a nadie.

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$redireccion = 'http://localhost'
$carpeta = Join-Path $env:APPDATA 'mezcladora'
$archivo = Join-Path $carpeta 'discord.json'

function Salir($texto) {
    Write-Host ''
    Write-Host $texto -ForegroundColor Red
    Write-Host 'Si no sabés qué hacer, pasale este mensaje a Claude (nunca la clave).'
    exit 1
}

function Paso($texto) { Write-Host $texto -ForegroundColor Cyan }

Write-Host ''
Write-Host '=== Mezcladora: conexión con Discord ===' -ForegroundColor Green
Write-Host ''
if (Test-Path $archivo) {
    $respuesta = Read-Host 'Ya hay una conexión guardada. ¿La reemplazo por una nueva? (s/n)'
    if ($respuesta -notmatch '^[sS]') { Write-Host 'No cambié nada.'; exit 0 }
}

Paso 'Se abre el portal de desarrolladores de Discord (entrá con tu cuenta si te lo pide).'
Write-Host ''
Write-Host '  1. Arriba a la derecha tocá  New Application.'
Write-Host '  2. Nombre: Mezcladora. Marcá la casilla de los términos y tocá  Create.'
Write-Host '  3. En el menú de la izquierda entrá a  OAuth2.'
Write-Host "  4. En  Redirects  tocá  Add Redirect, escribí  $redireccion  y tocá  Save Changes  (abajo)."
Write-Host ''
Start-Process 'https://discord.com/developers/applications'
Read-Host 'Cuando hayas hecho esos 4 pasos, apretá Enter'

Write-Host ''
Paso 'Ahora, en esa misma página de OAuth2, arriba de todo:'
Write-Host '  5. En  Client ID  tocá  Copy  y pegalo acá.'
$id = (Read-Host 'Client ID').Trim()
if ($id -notmatch '^\d{15,22}$') { Salir 'Eso no parece un Client ID (son solo números, unos 18 o 19). Volvé a abrir el .cmd.' }

Write-Host ''
Write-Host '  6. En  Client Secret  tocá  Reset Secret, confirmá y tocá  Copy. Pegalo acá.'
Write-Host '     (no se ve mientras lo pegás; Discord lo muestra una sola vez)'
$segura = Read-Host 'Client Secret' -AsSecureString
$clave = ([System.Net.NetworkCredential]::new('', $segura).Password).Trim()
if (-not $clave) { Salir 'No pegaste nada. Volvé a abrir el .cmd.' }

# Comprobar que el ID y la clave andan, pidiéndole a Discord un permiso de prueba.
Paso 'Comprobando con Discord...'
$basico = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${id}:${clave}"))
try {
    $token = Invoke-RestMethod -Method Post -Uri 'https://discord.com/api/v10/oauth2/token' `
        -Headers @{ Authorization = "Basic $basico" } -ContentType 'application/x-www-form-urlencoded' `
        -Body 'grant_type=client_credentials&scope=identify'
} catch {
    $codigo = $null
    if ($_.Exception.Response) { $codigo = [int]$_.Exception.Response.StatusCode }
    if ($codigo -eq 401 -or $codigo -eq 400) {
        Salir 'Discord no aceptó ese ID o esa clave. Fijate de copiarlos de la misma app (Reset Secret da una clave nueva cada vez).'
    }
    Salir "No pude comprobar con Discord (respuesta: $codigo, $($_.Exception.Message))."
}

# El nombre de la app es solo para mostrarlo: si no se puede leer, no importa.
$nombre = 'Mezcladora'
try {
    $info = Invoke-RestMethod -Uri 'https://discord.com/api/v10/oauth2/@me' `
        -Headers @{ Authorization = "Bearer $($token.access_token)" }
    if ($info.application.name) { $nombre = $info.application.name }
} catch { }

# Guardar solo en esta PC (UTF-8 sin BOM, que es lo que lee el programa).
New-Item -ItemType Directory -Force $carpeta | Out-Null
$datos = [ordered]@{ client_id = $id; client_secret = $clave; redirect_uri = $redireccion } | ConvertTo-Json
[IO.File]::WriteAllText($archivo, $datos)

Write-Host ''
Write-Host "Listo: la app de Discord «$nombre» quedó guardada en esta PC." -ForegroundColor Green
Write-Host "  $archivo"
Write-Host ''
Write-Host 'Lo que falta lo hace la próxima versión de la Mezcladora:'
Write-Host '  - Tené abierto Discord de escritorio (el del navegador no sirve).'
Write-Host '  - La primera vez, Discord te va a mostrar un cartel para autorizar a la Mezcladora: aceptalo.'
Write-Host '  - Si Discord dice que no tenés acceso, en el portal entrá a  App Testers  y agregá tu usuario.'
Write-Host ''
Write-Host 'Avisale a Claude «listo». No le pases la clave.'
