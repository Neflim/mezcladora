# Cambios

Qué cambió en cada versión de la Mezcladora. Lo más nuevo va arriba.

## 0.6.0 (sin publicar)

Rediseño completo: la Mezcladora ahora es una consola.

- **Sonido**: una columna por cada cosa que suena, y la columna entera es el deslizador. Tocarla no pega saltos: el
  volumen cambia según cuánto se mueve el dedo. Correr la lista de costado y mover un volumen no se confunden. Primero va
  «Toda la PC», después el juego que tengas abierto (lo detecta por los FPS), las favoritas y el resto.
- **Micrófono** en un botón grande, fijo en Sonido y en Discord.
- **Discord** con una columna por persona, de 0 a 200, y una raya en 100.
- Las escenas ahora se llaman **Modos**. Las que ya estaban guardadas siguen ahí.
- **Más** junta rendimiento, ordenar la lista, micrófonos y parlantes, pantalla siempre prendida, apariencia, cambiar de PC
  y actualizaciones.
- **Apariencia** como el celular, clara u oscura. Si ya habías elegido una, se respeta.
- **Conectar, paso a paso**, con un teclado de números propio y ayuda para cuando la PC no aparece o no se ve el número.
- Girar el celu ya no corta la conexión con la PC.
- **En la PC**: aviso antes del cartel del Firewall (solo en PCs nuevas), el número en grande y «Listo». Si el celu que
  aparece no es tuyo, «No fui yo» lo deja afuera.
- El rosa quiere decir siempre «en silencio». Errores, borrar y temperatura alta ya no usan ese color.
- Funciona con la versión anterior del otro lado: el protocolo no cambió.
- Versiones de prueba de las dos partes, que se instalan al lado de las de verdad.
- La publicación ya no espera al emulador, salvo que el commit diga `[completa]`.

## 0.5.4 (16/12/2026)

Correcciones críticas de emparejamiento y audio en Windows 11.

- **Reconexión y reemparejamiento tras «Olvidar los celus emparejados» (`pc/src/servidor.rs`)**:
  - Corregido el bug por el cual el canal `revocar` (`tokio::sync::watch`) dejaba el evento pendiente para futuras conexiones, expulsando instantáneamente con *«Este celu fue olvidado desde la PC»* a cualquier celular recién emparejado hasta reiniciar `mezcladora.exe`. Ahora se marca como visto al iniciar cada sesión (cubierto con test asíncrono dedicado).
- **Sincronización PC → celular para apps con sesiones duplicadas en Windows 11 (`pc/src/audio/wasapi.rs`, `pc/src/audio/mod.rs`)**:
  - Seguimiento por instancia de sesión WASAPI (`GetSessionInstanceIdentifier`): cuando el usuario mueve uno de los deslizadores duplicados de Windows 11 (como Steam o ZapFast) desde la PC, se sincroniza con las sesiones hermanas y se actualiza al instante en el celular en vez de quedar tapado por el valor más alto.
  - Prioridad de 4 niveles al agrupar sesiones (activa en principal > activa en secundaria > inactiva en principal > inactiva en secundaria), evitando que una sesión inactiva vieja en otro dispositivo pise el volumen real.
  - Al cambiar de salida de audio se liberan primero todas las referencias COM a sesiones y gestores secundarios, y no se retienen gestores COM en salidas sin audio, reduciendo sesiones fantasma en Windows 11.
- **Código de emparejamiento sin avisos falsos de gestores de contraseñas (`Conectar.kt`)**:
  - El campo de 4 dígitos usa `KeyboardType.Number` en lugar de `NumberPassword` para que Bitwarden u otros gestores no pregunten si querés guardar el código como contraseña.

## 0.5.3 (15/12/2026)

Actualizaciones en 1 clic desde PC y Android.

- **Auto-actualización en 1 clic en Windows (`pc/src/actualizar.rs`, `bandeja.rs`, `main.rs`, `sistema.rs`)**:
  - Nueva opción **«Buscar actualizaciones…»** en el menú de la bandeja (cambia automáticamente a **«Actualizar a vX.Y.Z…»** si el chequeo silencioso al arrancar detecta una versión nueva), además de mostrar la versión actual en el título del menú.
  - Al confirmar, descarga el nuevo `mezcladora.exe` oficial desde GitHub Releases (validando origen, tamaño exacto y encabezado PE `MZ`), reemplaza el ejecutable de forma atómica con rollback ante error, se reinicia solo limpiando el `.viejo` y avisa al terminar.
- **Botón y aviso de actualización en Android (`Actualizador.kt`, `Piezas.kt`, `Mezcla.kt`, `Conectar.kt`)**:
  - Pie **«vX.Y.Z · Buscar actualizaciones»** en las pantallas de inicio y mezcladora, más chequeo silencioso al abrir la app que muestra una tarjeta con botón **Descargar** directo al `.apk` nuevo.
- **Metadatos enriquecidos en `versiones.json` (`.github/scripts/preparar_pagina.py`)**:
  - Incluye `tag`, `tamano_original` y `url_directa` del release para que el auto-actualizador de PC y Android verifique y baje la versión oficial sin consumir cuota de la API de GitHub.

## 0.5.2 (15/12/2026)

Correcciones reales reportadas en uso diario y mejoras de rendimiento y apariencia.

- **Modo claro / oscuro real y botón de pantalla fija separado (`Tema.kt`, `Mezcla.kt`, `Conectar.kt`, `MainActivity.kt`)**:
  - Se implementó una paleta clara completa (con barras de estado y navegación adaptativas) que se alterna con el botón **Sol / Luna** en la cabecera (tanto al buscar PC como en la mezcladora) y se guarda entre reinicios.
  - Se cambió el ícono de **mantener la pantalla encendida** (que antes usaba un sol y confundía) por un ícono de celular y, cuando está activo, ahora muestra «Pantalla fija» junto al estado de conexión.
- **Nombre del procesador en Rendimiento (`pc/src/rendimiento/windows.rs`, `Rendimiento.kt`)**:
  - La PC ahora informa el modelo exacto de la CPU (leído del registro de Windows con respaldo por CPUID, limpio de marcas `(R)`/`(TM)`) y se muestra en la tarjeta de CPU igual que la placa de video.
- **Procesos como tabla tipo Administrador de tareas (`Rendimiento.kt`, `pc/src/rendimiento/procesos.rs`)**:
  - Se reemplazaron las pestañas CPU/RAM por una tabla compacta con columnas alineadas **Aplicación | CPU | RAM** (con números tabulares y resaltado por consumo alto). Tocando el encabezado **CPU** o **RAM** se ordena al instante.
- **Conexión directa al tocar la PC encontrada por Wi-Fi (`pc/src/anuncio.rs`, `Buscador.kt`, `Conexion.kt`)**:
  - La PC ahora anuncia por mDNS únicamente su IPv4 real de la red local (más el atributo TXT `ip` y actualización automática si la IP cambia), evitando colar interfaces virtuales (WSL, Hyper-V, VirtualBox, VPN) o IPv6 donde el servidor no escucha.
  - Android usa `ServiceInfoCallback` en API 34+, prioriza la IPv4 en la misma subred `/24` del celular y prueba direcciones alternativas automáticamente si la primera no responde.
- **Volumen individual por app más confiable en Windows (`pc/src/audio/wasapi.rs`, `pc/src/audio/mod.rs`)**:
  - Ahora controla sesiones en todas las salidas activas de Windows (no solo `eMultimedia`, cubriendo también `eCommunications`, auriculares con canal Chat, salidas virtuales como Sonar/VoiceMeeter y apps enrutadas por Windows 11).
  - Respaldo por `GetSessionIdentifier` y `GetDisplayName` cuando `OpenProcess` es bloqueado (apps como Administrador, juegos con anti-cheat o Microsoft Store), agrupación por `GetGroupingParam`, medidor opcional para no descartar apps en drivers virtuales, puntero `GUID_NULL` válido para compatibilidad con APOs de terceros, reintento con recarga automática ante sesiones vencidas y prioridad de sesiones activas al calcular el volumen visible.

## 0.5.1 (15/12/2026)

Todo integrado dentro de `mezcladora.exe`: chau scripts `.cmd` y `.ps1`.

- **Permiso de FPS nativo en Windows (`pc/src/permisos.rs`)**:
  - Nueva opción **«Habilitar medición de FPS…»** directo en el menú del ícono de la bandeja (muestra tilde cuando ya está activo).
  - Eleva solo `mezcladora.exe --habilitar-fps <SID>` mediante UAC y agrega el usuario al grupo local `S-1-5-32-559` usando `NetLocalGroupAddMembers` de Windows, sin PowerShell ni ventanas negras.
  - Si abrís `mezcladora.exe` directamente «Como administrador», también otorga el permiso automáticamente en segundo plano.
- **Asistente gráfico nativo de Discord (`pc/src/discord_ui.rs`)**:
  - Nueva opción **«Conectar con Discord…»** en el menú de la bandeja: abre una ventana nativa de Windows con botón al portal, campos para Client ID y Client Secret (oculto), validación en vivo contra Discord por HTTPS, guardado atómico y opción para desconectar.
  - Reconecta Discord al instante tras guardar sin reiniciar la app.
- **Distribución más limpia**:
  - Se eliminó la carpeta `herramientas/` (`habilitar-fps.*` y `conectar-discord.*`); ahora `mezcladora-pc.zip` y los releases traen únicamente `mezcladora.exe` y `mezcladora.apk`.
  - Se actualizaron los avisos en Android, la página de descarga y el CI de Windows (que ahora prueba `mezcladora.exe --habilitar-fps` directamente).

## 0.5.0 (15/12/2026)

Soporte para placas AMD e Intel, selector de reproductores multimedia, mosaicos rápidos, Play/Pausa en el widget y modo horizontal en 2 columnas.

- **Placas de video AMD, Intel y cualquier GPU DirectX (`pc/src/rendimiento/gpu.rs`)**:
  - Cuando no hay placa NVIDIA/NVML, la PC detecta automáticamente la GPU principal vía DXGI (`dxgi.dll`), mide el uso real por motor y la VRAM usada en todo el sistema vía PDH (`pdh.dll`, igual que el Administrador de tareas) y, en placas AMD, intenta leer la temperatura vía `atiadlxx.dll` (OverdriveN).
  - La temperatura pasó a ser opcional en el protocolo (`temperatura: null` si el driver no la expone) para soportar cualquier GPU sin mostrar «0°C».
- **Selector de reproductores en Medios (`GetSessions()`)**:
  - Cuando hay varios reproductores abiertos en Windows (por ejemplo, Spotify, YouTube Music y un video en Chrome), aparecen chips para elegir cuál controlar desde el celu sin tocar la PC.
- **Mosaicos rápidos en Android (Quick Settings Tiles)**:
  - Nuevos mosaicos **«Silenciar PC»** y **«Micrófono PC»** para agregar a la barra de ajustes rápidos de Android y usarlos desde cualquier app.
- **Widget con Play/Pausa**:
  - Se sumó el botón de reproducir/pausar al widget de la pantalla de inicio, junto a subir/bajar volumen, silencio y micrófono.
- **Modo horizontal / tablet en 2 columnas («Stream Deck»)**:
  - En pantallas anchas (`>= 600 dp`, celular acostado o tablet), la Mezcladora, Rendimiento y Discord se acomodan automáticamente en 2 columnas independientes (controles a la izquierda, apps/procesos/personas a la derecha).

## 0.4.0 (15/12/2026)

Nuevas funciones para volver la Mezcladora mucho más completa en el día a día.

- **Qué consume más en la PC (Top procesos de CPU y RAM)**:
  - Nuevo lector en Windows vía `NtQuerySystemInformation` (en una sola llamada, incluyendo procesos protegidos y juegos con anti-cheat) que agrupa subprocesos por programa con nombre amigable y mide su CPU% y RAM privada (igual que el Administrador de tareas).
  - Nueva tarjeta «Qué consume más» en la pantalla de **Rendimiento** con selector instantáneo **CPU / RAM**, top 5 programas y barras de consumo.
- **Discord: silenciarme y ensordecerme**:
  - Botones directos de **Silenciarme** y **Ensordecerme** en la pantalla de Discord (`GET_VOICE_SETTINGS` / `SET_VOICE_SETTINGS` / `VOICE_SETTINGS_UPDATE`), con estado visible también desde la tarjeta principal.
- **Selector de micrófono de entrada (+ Escenas)**:
  - Elegí entre varios micrófonos conectados («Entra por») directo desde la tarjeta de Micrófono, y guardá también la entrada elegida dentro de cada Escena.
- **Barra de progreso y tiempo en Medios**:
  - Muestra el avance y duración (`1:04 / 3:35`) de la canción o video actual usando `GetTimelineProperties()` de Windows.
- **Múltiples PCs sin volver a emparejar**:
  - Tokens guardados por PC (con migración automática del emparejamiento previo) y sección «PCs guardadas» en la pantalla de conexión para cambiar de compu de un toque.
- **Modo escritorio (pantalla siempre encendida)**:
  - Nuevo botón en la cabecera para mantener la pantalla del celu encendida (`FLAG_KEEP_SCREEN_ON`) cuando lo dejás apoyado en el escritorio como panel de control.

## 0.3.1 (15/12/2026)

Auditoría completa, correcciones de bugs, seguridad y optimizaciones en PC, Android, scripts y CI/CD.

- **Programa de la PC (`pc/` — Rust / Windows)**:
  - **Revocación inmediata**: «Olvidar los celus emparejados» ahora desconecta al instante a los teléfonos conectados en vez de dejarlos activos.
  - **IP siempre al día y sin fugas en la bandeja**: la IP local se refresca al abrir el menú (y actualiza el tooltip con `NIM_MODIFY`), y el ícono `HICON` se carga una sola vez y se libera con `DestroyIcon`.
  - **Rendimiento y FPS sin trabajo en reposo**: el callback ETW descarta cuadros sin bloquear el mutex cuando no hay celus conectados, se cierra el handle con `CloseTrace`, se reinicia el baseline de CPU al reconectar (250 ms), se evita posible underflow en memoria y se llama a `nvmlShutdown` al fallar o cerrar.
  - **Discord más eficiente y resistente**: se eliminó el bucle fijo cada 15 ms (ahora usa `recv_timeout` adaptativo y solo publica cuando hay cambios), no se borra el `refresh_token` ante cortes de internet transitorios, y se agregó tope máximo de 2 MiB + `checked_add` en tramas IPC.
  - **Audio y Medios**: en reposo los hilos de Medios y Rendimiento no despiertan (0% CPU) y el de Audio pasa a leer cada 5 s; en silencio el medidor manda un latido cada 2 s en lugar de 10 paquetes/s (~95% menos tráfico Wi-Fi); al cambiar de salida de audio se refrescan de inmediato las sesiones (arreglando escenas que cambian salida + volúmenes); los toques rápidos de medios ya no se bloquean 300 ms y se libera la tapa en RAM al pausar/parar.
  - **Seguridad y estabilidad**: tope de 32 conexiones TCP simultáneas, comparación de tokens en tiempo constante, escritura atómica (`.tmp` + `rename`) en `config.json` y `discord-token.json`, recuperación segura de `Mutex`, envío inicial de `hablando` y `rendimiento` al conectar, y corrección de carrera al cerrar el cartel del código de emparejamiento.
- **App del celu (`android/` — Kotlin / Jetpack Compose)**:
  - **UI fluida y menor consumo de RAM**: decodificación de tapas (reescaladas a ~200 px), íconos y avatares de Discord fuera del hilo principal con un pool acotado de 2 hilos; eliminación de recomposiciones a 10 Hz y relayouts a 60 FPS en los medidores de volumen y rendimiento (`drawBehind` + `remember`).
  - **Foco en el campo de IP**: claves estables en el `LazyColumn` de conexión para no perder el foco al escribir la IP cuando mDNS encuentra una PC.
  - **Limpieza de sesión y escenas**: reseteo completo al cambiar de PC o al ser rechazado y protección contra carreras en `aplicarEscena()`.
  - **Widget mejorado**: cola secuencial para toques rápidos (`+` `+` `+`), confirmación real con `EstadoNuevo` en vez de espera fija, y actualización automática del nombre de la PC.
  - **Red, teclas y APK**: consumo de `onKeyUp` en botones de volumen físicos (sin HUD del sistema), redondeo de pasos, timeout de handshake inicial y cierre limpio en `Conexion`, captura de excepciones en `Buscador`, corrección de `NaN` en `enteroONulo`, y `isShrinkResources = true` (APK reducido de 1,62 MB a 1,21 MB).
- **Herramientas, página y CI/CD**:
  - Limpieza de textos y guardado atómico en `herramientas/conectar-discord.ps1`.
  - `conectar-discord.cmd` y `.ps1` incluidos ahora junto a `habilitar-fps.*` dentro de `mezcladora-pc.zip` y en los releases de GitHub.
  - Paginación (`--paginate --slurp`) y fallo explícito ante assets faltantes en `.github/scripts/preparar_pagina.py`, y `og:image` absoluto en `pagina/index.html`.

## 0.3.0 (13/12/2026)

- Controles multimedia (lo que suena en Spotify, YouTube, etc., con tapa, play/pausa, anterior y siguiente).
- Control de micrófono y cambio de salida de audio (parlantes / auriculares) desde el celu.
- Escenas guardadas («Modo juego», «Llamada») para aplicar de un toque.
- Pantalla de rendimiento: CPU, RAM, placa NVIDIA (NVML) y FPS por ETW (`habilitar-fps.cmd`).
- Widget para la pantalla de inicio de Android.
- Lista ordenable con apps favoritas y ocultas.

## 0.2.1 (12/12/2026)

- HTTPS con los certificados de Windows (SChannel) al autorizar Discord.

## 0.2.0 (12/12/2026)

- Control individual de volumen y silencio por persona en el canal de voz de Discord, con indicador de quién habla y avatares (`conectar-discord.cmd`).

## 0.1.0 (12/12/2026)

- Primera versión: programa de Windows en bandeja y app Android para controlar el volumen general y de cada app por Wi-Fi local, con descubrimiento mDNS y emparejamiento por código de 4 dígitos.
