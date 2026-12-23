<p align="center">
  <img src="pc/assets/icon.png" alt="Mezcladora" width="120" height="120" />
</p>

<h1 align="center">Mezcladora</h1>

<p align="center">
  Controlá desde el celu el volumen de cada app de la PC.
  Funciona por el Wi-Fi de tu casa: no usa internet ni cuentas.
</p>

## Qué hace

- **Sonido:** una consola con una columna por cada cosa que suena. La columna entera es el
  deslizador: se arrastra desde cualquier parte, sin apuntar. Primero va «Toda la PC», después el
  juego que tengas abierto, tus favoritas y el resto. Cada una se silencia con su botón.
- Con la app abierta, **los botones de volumen del celu** manejan el de toda la PC.
- **Micrófono:** un botón grande, siempre a mano, para silenciarte.
- **Discord:** una columna por persona del canal de voz, de 0 a 200, con una raya en el volumen normal
  (100), su foto y un aro cuando habla. También **Silenciarme** y **Ensordecerme**.
- **Música:** lo que suena (Spotify, YouTube, YouTube Music…) con pausa y siguiente. Tocando el título
  se ven la tapa, el progreso, «Anterior» y qué reproductor se maneja si hay varios.
- **Modos:** guardás cómo está todo («Jugar», «Llamada») y lo volvés a poner de un toque. Guardan el
  volumen y el silencio de cada app, de toda la PC y del micrófono, y por dónde sale y entra el sonido.
  Las apps que no estén abiertas se saltean.
- **Más:** rendimiento (FPS del juego, placa de video, CPU, RAM y qué consume más), ordenar la lista
  (favoritas y ocultas), micrófonos y parlantes, pantalla siempre prendida, apariencia (como el celular,
  clara u oscura), cambiar de PC y actualizaciones.
- **Celu acostado o tablet:** cinco columnas y el micrófono enorme al costado.
- **Widget y barra rápida:** volumen, silencio, micrófono y play/pausa desde el escritorio de
  Android, más mosaicos rápidos (*Silenciar PC* y *Micrófono PC*) en los ajustes rápidos.

El rosa (bordó en la apariencia clara) quiere decir siempre «en silencio», y nada más lo usa.

Hay dos partes: un programa para la PC (Windows) y una app para el celu (Android).

## Instalar

Desde **[mezcladora.pages.dev](https://mezcladora.pages.dev)**, o desde **Releases** (el más nuevo).

**En la PC**

1. Bajá `mezcladora.exe`, guardalo donde quieras y abrilo.
2. Como el programa no está firmado, Windows puede mostrar «Windows protegió su PC»: tocá
   **Más información** y después **Ejecutar de todas formas**.
3. La primera vez, la Mezcladora avisa que Windows va a preguntar por la red. En ese cartel dejá
   marcadas las **redes privadas** y tocá **Permitir**. Sin esto el celu no encuentra la PC.

Después no abre ninguna ventana: queda como un ícono al lado del reloj y arranca sola con Windows.

**En el celu**

1. Desde el teléfono, bajá `mezcladora.apk` y abrilo. Android te va a pedir permiso para
   instalar apps desde el navegador: aceptalo.

## La primera vez

La app te lleva de a un paso:

1. **Empecemos por la PC:** de dónde bajar el programa. Si ya lo tenés abierto, tocá **Ya lo abrí en la PC**.
2. **¿Es esta tu PC?** Aparece sola si el celu está en el mismo Wi-Fi. Si no, **No aparece mi PC**
   explica qué revisar y deja escribir la IP a mano (se ve tocando el ícono de la Mezcladora en la PC).
3. **Ahora mirá la PC:** aparece un número grande. Escribilo en el celu.

Listo: las próximas veces entra directo.

## Discord

Para ver a cada persona del canal de voz hace falta configurarlo una sola vez:

1. Tocá el ícono de la Mezcladora al lado del reloj en la PC y elegí **Conectar con Discord…**.
   Se abre un asistente nativo que te guía para crear una «aplicación» de Discord (gratis) y guarda
   su ID y su clave **solo en tu PC**, en `%APPDATA%\mezcladora\discord.json`.
2. Tener abierto **Discord de escritorio** (el del navegador no sirve).
3. La primera vez, aceptar en Discord el cartel que pide permiso para la Mezcladora.

Después, en el celu cada persona aparece en **Discord**.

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
  abierta (el ícono al lado del reloj). Probá con **No aparece mi PC**, escribiendo la IP.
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
| `pc/src/ventanas.rs` | Las ventanas de la primera vez: el aviso del Firewall, el número y «Listo» |
| `pc/src/identidad.rs` | Nombres, carpeta y puerto, distintos en la versión de prueba |
| `android/app/src/test/.../PantallasTest.kt` | Usa la app entera sin emulador y saca una captura de cada pantalla |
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

**Versiones de prueba:** se instalan al lado de las de verdad, sin tocarles nada. En `android/`,
`./gradlew testDebugUnitTest assembleDebug` arma «Mezcladora prueba» y deja las capturas en
`app/build/capturas/`. En `pc/`, `cargo build --release --features prueba` arma un `.exe` con su propio
puerto (47810), su propia carpeta (`%APPDATA%\mezcladora-prueba`) y sin actualizarse solo.

Cada push a `main` corre las pruebas y publica un release con el `.exe` y el `.apk`
(`.github/workflows/release.yml`). La prueba en el emulador, con la app conectada al programa de la PC,
corre después de publicar (`emulador.yml`); si el mensaje del commit dice `[completa]`, corre antes y
frena la publicación si falla.

**Android 17:** la app apunta a Android 16 (`targetSdk = 36`). Cuando se suba a 37, Android va a
exigir pedir el permiso de red local (`ACCESS_LOCAL_NETWORK`) para hablar con la PC.

## Algún día

- Chrome: el volumen de cada pestaña que suena.

## Créditos

- Diseño basado en [Cuentas Claras](https://github.com/Neflim/cuentas-claras).
- Íconos de [Lucide](https://lucide.dev) (licencia ISC) y letra [Rubik](https://fonts.google.com/specimen/Rubik) (licencia OFL).
- Hecho con ayuda de Claude.
