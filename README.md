<p align="center">
  <img src="pc/assets/icon.png" alt="Mezcladora" width="120" height="120" />
</p>

<h1 align="center">Mezcladora</h1>

<p align="center">
  Controlá desde el celu el volumen de cada app de la PC.
  Funciona por el Wi-Fi de tu casa: no usa internet ni cuentas.
</p>

## Qué hace

- Ves en el celu todas las apps de la PC que usan el sonido, con una barrita que se mueve
  cuando suenan.
- Cada una tiene su volumen y su botón de silencio, igual que el mezclador de Windows.
- Arriba está el volumen general. Con la app abierta, **los botones de volumen del celu**
  manejan el de la PC.
- **Discord:** ves a cada persona del canal de voz en el que estás, con su volumen (0 a 200%),
  su botón de silencio y una marca cuando habla, además de botones para silenciarte o ensordecerte vos mismo.
- **Lo que está sonando:** la canción o el video (Spotify, YouTube, YouTube Music…), con tapa,
  barra de progreso, controles y selector si hay varios reproductores abiertos.
- **Micrófono y dispositivos:** volumen del micrófono, medidor al hablar, botón de silencio y chips
  para cambiar tanto salidas (parlantes/auriculares) como micrófonos de entrada.
- **Escenas:** guardás cómo está todo («Modo juego», «Llamada») y lo volvés a poner de un toque.
  Guardan el volumen y el silencio de cada app, del general y del micrófono, y la salida/entrada elegida.
  Las apps que no estén abiertas se saltean.
- **Rendimiento:** los FPS del juego que está adelante, la placa de video (NVIDIA, AMD o Intel),
  CPU, RAM y los programas que más consumen en ese momento.
- **Ordenar la lista y modo escritorio:** marcás apps favoritas, ocultás las que no te interesan,
  podés dejar la pantalla encendida y en horizontal/tablet se ordena en 2 columnas.
- **Widget y barra rápida:** volumen, silencio, micrófono y play/pausa desde el escritorio de
  Android, más mosaicos rápidos (*Silenciar PC* y *Micrófono PC*) en los ajustes rápidos.

Hay dos partes: un programa para la PC (Windows) y una app para el celu (Android).

## Instalar

Desde **[mezcladora.pages.dev](https://mezcladora.pages.dev)**, o desde **Releases** (el más nuevo).

**En la PC**

1. Bajá `mezcladora.exe`, guardalo donde quieras y abrilo.
2. Como el programa no está firmado, Windows puede mostrar «Windows protegió su PC»: tocá
   **Más información** y después **Ejecutar de todas formas**.
3. La primera vez, el Firewall de Windows pregunta si el programa puede usar la red. Dejá
   marcadas las **redes privadas** y tocá **Permitir**. Sin esto el celu no puede conectarse.

No abre ninguna ventana: queda como un ícono al lado del reloj y arranca solo con Windows.

**En el celu**

1. Desde el teléfono, bajá `mezcladora.apk` y abrilo. Android te va a pedir permiso para
   instalar apps desde el navegador: aceptalo.

## La primera vez

1. Abrí la app con el celu conectado al mismo Wi-Fi que la PC. La PC aparece sola en la lista.
   Si no aparece, tocá el ícono de la Mezcladora en la PC: en el menú está la IP para escribirla
   en el celu.
2. En la PC aparece un cartel con un código de 4 números. Escribilo en el celu.

Listo: las próximas veces entra directo.

## Discord

Para ver a cada persona del canal de voz hace falta configurarlo una sola vez:

1. Tocá el ícono de la Mezcladora al lado del reloj en la PC y elegí **Conectar con Discord…**.
   Se abre un asistente nativo que te guía para crear una «aplicación» de Discord (gratis) y guarda
   su ID y su clave **solo en tu PC**, en `%APPDATA%\mezcladora\discord.json`.
2. Tener abierto **Discord de escritorio** (el del navegador no sirve).
3. La primera vez, aceptar en Discord el cartel que pide permiso para la Mezcladora.

Después, en el celu aparece la tarjeta **Discord · cada persona**.

- Funciona cuando estás en un canal de voz.
- Cambia solo lo que escuchás vos, igual que el volumen de cada persona en Discord.
- Mientras la Mezcladora esté conectada, otra app que también maneje el audio de Discord
  (por ejemplo, un Stream Deck) no puede hacerlo al mismo tiempo.
- Una app de Discord sin aprobar solo funciona para quienes estén en su lista de **App Testers**
  (hasta 50). Si Discord no te deja conectar, agregate ahí.

## FPS de los juegos

Windows solo deja medir los FPS a los usuarios del grupo **Usuarios del registro de rendimiento**.
Se hace una sola vez por PC, directamente desde la Mezcladora (sin scripts `.cmd`):

1. Tocá el ícono de la Mezcladora al lado del reloj y elegí **Habilitar medición de FPS…**
   (o abrí `mezcladora.exe` una vez como administrador).
2. Aceptá el cartel de administrador de Windows.
3. Cerrá sesión en Windows (o reiniciá) una vez.

Mientras tanto, la pantalla de rendimiento avisa que falta el permiso. Los FPS son los de la
ventana que está adelante, contando los cuadros que dibuja (DirectX).

Los datos de la placa de video funcionan con **NVIDIA** (NVML: uso, temperatura, VRAM, potencia y
ventilador), **AMD** (DXGI + PDH + temperatura ADL2 si el driver la expone) e **Intel** (DXGI + PDH).

## El widget

Mantené apretado un lugar vacío de la pantalla de inicio → **Widgets** → **Mezcladora**. Usa la
misma PC y el mismo emparejamiento que la app; si la PC no está prendida o no está en el Wi-Fi,
lo dice en el widget. Tocando el nombre se abre la app.

## El ícono de la PC

Tocándolo aparece un menú con:

- la IP actual de la PC;
- **Iniciar con Windows** (viene activado);
- **Habilitar medición de FPS…** (muestra tilde cuando ya está habilitado);
- **Conectar con Discord…** (abre la ventana de configuración o desconexión);
- **Olvidar los celus emparejados**, para desconectarlos y pedir código de nuevo;
- **Salir**.

Los ajustes y los celus emparejados están en `%APPDATA%\mezcladora`.

## Si algo no anda

- **El celu no encuentra la PC:** fijate que estén en el mismo Wi-Fi y que la Mezcladora esté
  abierta (el ícono al lado del reloj). Probá escribiendo la IP.
- **Con la IP tampoco conecta:** seguramente el Firewall bloqueó el programa. En Windows, buscá
  «Permitir una aplicación a través de Firewall de Windows», buscá `mezcladora` y marcá
  **Privada**.
- **Una app no aparece:** aparece recién cuando usa el sonido por primera vez desde que se abrió.

## Actualizar la app del celu sin desinstalar

Android solo actualiza una app si la versión nueva está firmada con la misma clave que la
anterior. Sin una clave propia, cada release se firma con una temporal y para actualizar hay que
desinstalar (y volver a emparejar).

Podés usar la misma clave que Cuentas Claras. En GitHub: **Settings → Secrets and variables →
Actions → New repository secret**:

| Nombre | Valor |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | el mismo que en Cuentas Claras |
| `ANDROID_KEYSTORE_PASSWORD` | el mismo que en Cuentas Claras |
| `ANDROID_KEY_ALIAS` | `cuentasclaras` (si hiciste una clave nueva con otro alias, ese alias) |

Si todavía no tenés clave, los pasos para crearla están en el README de Android de Cuentas Claras.

## Página de descarga

En `pagina/` está la página para bajar las dos partes, igual que la de Cuentas Claras. Se publica
sola en Cloudflare Pages (`.github/workflows/pagina.yml`) cada vez que sale un release nuevo o
cambia la página, con la versión más nueva adentro.

Necesita dos secretos del repositorio (**Settings → Secrets and variables → Actions**):

| Nombre | Valor |
|---|---|
| `CLOUDFLARE_API_TOKEN` | un token con permiso **Cloudflare Pages: Edit** (sirve el mismo de Cuentas Claras) |
| `CLOUDFLARE_ACCOUNT_ID` | el ID de tu cuenta de Cloudflare |

Sin ellos no publica nada y lo avisa en Actions. La primera vez crea el proyecto `mezcladora` en
Cloudflare Pages.

## Código

| Carpeta | Qué hay |
|---|---|
| `pc/` | El programa de la PC, en Rust: lee y cambia el audio de Windows (WASAPI), atiende al celu y pone el ícono en la bandeja |
| `pc/src/discord/` | La conexión con Discord de escritorio (RPC por la tubería local `discord-ipc`) |
| `pc/pruebas/discord_falso.py` | Un Discord de mentira para las pruebas |
| `pc/src/medios/` | Lo que está sonando y sus controles (los controles multimedia de Windows) |
| `pc/src/rendimiento/` | CPU, RAM, top procesos (`NtQuerySystemInformation`), GPU (NVML / DXGI+PDH+ADL) y FPS (ETW) |
| `pc/src/permisos.rs` y `discord_ui.rs` | Permiso nativo de FPS (UAC + `NetLocalGroupAddMembers`) y asistente gráfico de Discord en la bandeja |
| `android/` | La app del celu, en Kotlin con Jetpack Compose |
| `android/pruebas/emulador.py` | Prueba la app en un emulador contra el programa de la PC |

El celu y la PC hablan por TCP (puerto 47800) con una línea de JSON por mensaje. El formato
está explicado en `pc/src/protocolo.rs` y copiado en
`android/app/src/main/java/.../nucleo/Protocolo.kt`: si se cambia uno, hay que cambiar el otro.
La PC se anuncia en el Wi-Fi por mDNS (`_mezcladora._tcp`).

**Probar sin Windows:** en Linux, `cargo run` dentro de `pc/` arranca el programa con audio de
mentira (Discord, Chrome y Spotify, una canción y un juego de prueba) y muestra el código de emparejamiento en la consola. Para
probar Discord, corré `pruebas/discord_falso.py` y poné un `discord.json` con
`"api": "http://127.0.0.1:47900"` (así lo hace `.github/workflows/release.yml`).

**Compilar:** `cargo build --release` en `pc/` (en Windows), y la carpeta `android` se abre con
Android Studio o con `./gradlew assembleDebug`.

Cada push a `main` corre las pruebas, prueba la app en un emulador conectada al programa de la PC
y publica un release con el `.exe` y el `.apk` (`.github/workflows/release.yml`).

**Android 17:** la app apunta a Android 16 (`targetSdk = 36`). Cuando se suba a 37, Android va a
exigir pedir el permiso de red local (`ACCESS_LOCAL_NETWORK`) para hablar con la PC.

## Algún día

- Chrome: el volumen de cada pestaña que suena.

## Créditos

- Diseño basado en [Cuentas Claras](https://github.com/Neflim/cuentas-claras).
- Íconos de [Lucide](https://lucide.dev) (licencia ISC).
- Hecho con ayuda de Claude.
