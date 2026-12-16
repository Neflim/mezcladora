//! El audio de la PC: qué apps suenan y a qué volumen.
//!
//! Lo que depende del sistema (en Windows, WASAPI) está detrás de [`Backend`];
//! acá queda lo común: juntar las sesiones por app y el hilo que lee y aplica cambios.

use std::collections::{BTreeMap, HashMap};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::mpsc::{Receiver, RecvTimeoutError};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use tokio::sync::watch;

use crate::protocolo::{App, Control, Estado, Niveles, SalidaAudio, redondear};

#[cfg(not(any(windows, chequeo_windows)))]
pub mod prueba;
#[cfg(any(windows, chequeo_windows))]
pub mod wasapi;

/// Clave de los sonidos de Windows (avisos, errores).
pub const CLAVE_SISTEMA: &str = "sistema";

/// Una sesión de audio tal como la da el sistema. Una app puede tener varias.
#[derive(Debug, Clone, PartialEq)]
pub struct Sesion {
    /// Qué app es: el nombre del .exe en minúsculas, como `discord.exe`.
    pub clave: String,
    pub nombre: String,
    pub volumen: f32,
    pub silencio: bool,
    /// `true` si la sesión está reproduciendo audio ahora (`AudioSessionStateActive`).
    pub activa: bool,
    /// `true` si pertenece a la salida predeterminada actual (`eMultimedia`).
    pub en_principal: bool,
}

pub enum Cambio {
    Volumen(f32),
    Silencio(bool),
}

/// Lo que pide el celu (o el servidor) al hilo de audio.
pub enum Comando {
    Cambiar {
        id: String,
        cambio: Cambio,
    },
    /// Usar esta salida (parlantes, auriculares) como la predeterminada.
    ElegirSalida {
        id: String,
    },
    /// Usar este micrófono como el predeterminado.
    ElegirEntrada {
        id: String,
    },
    /// Se conectó un celu: volver a leer enseguida y arrancar el medidor.
    Despertar,
}

/// Todo lo que se lee del audio una vez por segundo.
#[derive(Debug, Clone, Default)]
pub struct Lectura {
    pub general: Option<Control>,
    pub microfono: Option<Control>,
    pub salidas: Vec<SalidaAudio>,
    pub entradas: Vec<SalidaAudio>,
    pub sesiones: Vec<Sesion>,
}

/// Cuánto suena cada cosa, tal como lo da el sistema.
pub struct NivelesCrudos {
    pub general: f32,
    pub microfono: f32,
    pub sesiones: Vec<(String, f32)>,
}

pub trait Backend {
    /// Vuelve a leer los dispositivos y las sesiones. Se llama una vez por segundo.
    fn leer(&mut self) -> Lectura;
    /// Cuánto suenan el general, el micrófono y cada sesión leída en el último [`Backend::leer`].
    fn niveles(&mut self) -> NivelesCrudos;
    /// `id` es una clave de app, [`crate::protocolo::ID_GENERAL`] o [`crate::protocolo::ID_MICROFONO`].
    fn cambiar(&mut self, id: &str, cambio: &Cambio);
    fn elegir_salida(&mut self, id: &str);
    fn elegir_entrada(&mut self, id: &str);
    /// El ícono de la app como PNG, si se puede sacar.
    fn icono(&mut self, clave: &str) -> Option<Vec<u8>>;
}

fn rango_sesion(s: &Sesion) -> u8 {
    match (s.activa, s.en_principal) {
        (true, true) => 3,
        (true, false) => 2,
        (false, true) => 1,
        (false, false) => 0,
    }
}

/// Junta las sesiones de una misma app con prioridad de 4 niveles:
/// 1) activa en la salida principal, 2) activa en otra salida (Chat, Sonar, enrutada),
/// 3) inactiva en la salida principal, 4) inactiva en otra salida.
/// Así una sesión vieja e inactiva en otro dispositivo nunca pisa el volumen real de la app.
pub fn agrupar(sesiones: &[Sesion]) -> Vec<App> {
    struct Acumulado {
        app: App,
        rango: u8,
    }
    let mut acumulados: Vec<Acumulado> = Vec::new();
    for s in sesiones {
        let r = rango_sesion(s);
        match acumulados.iter_mut().find(|a| a.app.id == s.clave) {
            Some(ac) => {
                if r > ac.rango {
                    ac.app.volumen = s.volumen;
                    ac.app.silencio = s.silencio;
                    ac.rango = r;
                } else if r == ac.rango {
                    ac.app.volumen = ac.app.volumen.max(s.volumen);
                    ac.app.silencio &= s.silencio;
                }
            }
            None => acumulados.push(Acumulado {
                app: App {
                    id: s.clave.clone(),
                    nombre: s.nombre.clone(),
                    volumen: s.volumen,
                    silencio: s.silencio,
                },
                rango: r,
            }),
        }
    }
    let mut apps: Vec<App> = acumulados.into_iter().map(|a| a.app).collect();
    for a in &mut apps {
        a.volumen = redondear(a.volumen);
    }
    apps.sort_by_key(|a| (a.id == CLAVE_SISTEMA, a.nombre.to_lowercase()));
    apps
}

/// Lo que el hilo de audio comparte con el servidor.
pub struct Salidas {
    pub estado: watch::Sender<Arc<Estado>>,
    pub niveles: watch::Sender<Arc<Niveles>>,
    /// Íconos ya convertidos a base64, por clave de app.
    pub iconos: Arc<Mutex<HashMap<String, Arc<str>>>>,
    /// Celus conectados. Sin ninguno no se miden los niveles.
    pub clientes: Arc<AtomicUsize>,
}

const CADA_NIVEL: Duration = Duration::from_millis(100);
/// Aun en silencio se manda un paquete cada tanto, así el celu sabe que la PC sigue viva.
const CADA_LATIDO: Duration = Duration::from_secs(2);
const CADA_LECTURA: Duration = Duration::from_millis(1000);
/// Sin celus conectados no hace falta consultar Windows cada segundo.
const CADA_LECTURA_INACTIVA: Duration = Duration::from_secs(5);
/// Después de un cambio pedido desde el celu se relee enseguida, para que los demás celus lo vean.
const LUEGO_DE_CAMBIO: Duration = Duration::from_millis(150);
const INTENTOS_ICONO: u8 = 3;

/// El bucle del hilo de audio. Termina cuando se cierran todos los que mandan comandos.
pub fn correr(mut backend: Box<dyn Backend>, comandos: Receiver<Comando>, salidas: Salidas) {
    let mut proxima_lectura = Instant::now();
    let mut proximo_nivel = Instant::now();
    let mut ultimo_envio_niveles: Option<Instant> = None;
    let mut intentos_icono: HashMap<String, u8> = HashMap::new();

    loop {
        let ahora = Instant::now();
        let hay_clientes = salidas.clientes.load(Ordering::Relaxed) > 0;
        if ahora >= proxima_lectura {
            let lectura = backend.leer();
            let estado = Estado {
                general: lectura.general,
                microfono: lectura.microfono,
                salidas: lectura.salidas,
                entradas: lectura.entradas,
                apps: agrupar(&lectura.sesiones),
            };
            buscar_iconos(backend.as_mut(), &estado, &salidas, &mut intentos_icono);
            if **salidas.estado.borrow() != estado {
                salidas.estado.send_replace(Arc::new(estado));
            }
            proxima_lectura = ahora
                + if hay_clientes {
                    CADA_LECTURA
                } else {
                    CADA_LECTURA_INACTIVA
                };
        }
        if hay_clientes && ahora >= proximo_nivel {
            let crudos = backend.niveles();
            let mut apps = BTreeMap::new();
            for (clave, nivel) in crudos.sesiones {
                let actual = apps.entry(clave).or_insert(0.0f32);
                *actual = actual.max(nivel);
            }
            for nivel in apps.values_mut() {
                *nivel = redondear(*nivel);
            }
            let nuevos = Niveles {
                general: redondear(crudos.general),
                microfono: redondear(crudos.microfono),
                apps,
            };
            let toca_latido =
                ultimo_envio_niveles.is_none_or(|t| ahora.duration_since(t) >= CADA_LATIDO);
            if **salidas.niveles.borrow() != nuevos || toca_latido {
                salidas.niveles.send_replace(Arc::new(nuevos));
                ultimo_envio_niveles = Some(ahora);
            }
            proximo_nivel = ahora + CADA_NIVEL;
        }

        let proximo = if hay_clientes {
            proxima_lectura.min(proximo_nivel)
        } else {
            proxima_lectura
        };
        let espera = proximo.saturating_duration_since(Instant::now());
        match comandos.recv_timeout(espera) {
            Ok(comando) => {
                let mut desperto = matches!(comando, Comando::Despertar);
                let mut hubo_cambio = !desperto;
                aplicar(backend.as_mut(), comando);
                // Llegan muchos seguidos mientras se arrastra un deslizador: se aplican todos.
                while let Ok(comando) = comandos.try_recv() {
                    if matches!(comando, Comando::Despertar) {
                        desperto = true;
                    } else {
                        hubo_cambio = true;
                        aplicar(backend.as_mut(), comando);
                    }
                }
                let ya = Instant::now();
                if desperto {
                    proxima_lectura = ya;
                    proximo_nivel = ya;
                    ultimo_envio_niveles = None;
                } else if hubo_cambio {
                    proxima_lectura = proxima_lectura.min(ya + LUEGO_DE_CAMBIO);
                }
            }
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return,
        }
    }
}

fn aplicar(backend: &mut dyn Backend, comando: Comando) {
    match comando {
        Comando::Cambiar { id, cambio } => backend.cambiar(&id, &cambio),
        Comando::ElegirSalida { id } => backend.elegir_salida(&id),
        Comando::ElegirEntrada { id } => backend.elegir_entrada(&id),
        Comando::Despertar => {}
    }
}

/// Saca el ícono de cada app nueva (reintenta unas pocas veces si falló al arrancar).
fn buscar_iconos(
    backend: &mut dyn Backend,
    estado: &Estado,
    salidas: &Salidas,
    intentos_icono: &mut HashMap<String, u8>,
) {
    if intentos_icono.len() > 200 {
        intentos_icono.clear();
    }
    for app in &estado.apps {
        let ya_esta = salidas
            .iconos
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .contains_key(&app.id);
        if ya_esta || intentos_icono.get(&app.id).copied().unwrap_or(0) >= INTENTOS_ICONO {
            continue;
        }
        match backend.icono(&app.id) {
            Some(png) => {
                intentos_icono.remove(&app.id);
                salidas
                    .iconos
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .insert(app.id.clone(), base64(&png).into());
            }
            None => {
                *intentos_icono.entry(app.id.clone()).or_insert(0) += 1;
            }
        }
    }
}

pub fn base64(datos: &[u8]) -> String {
    const LETRAS: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut salida = String::with_capacity(datos.len().div_ceil(3) * 4);
    for grupo in datos.chunks(3) {
        let n = (grupo[0] as u32) << 16
            | (*grupo.get(1).unwrap_or(&0) as u32) << 8
            | *grupo.get(2).unwrap_or(&0) as u32;
        for i in 0..4 {
            if i <= grupo.len() {
                salida.push(LETRAS[(n >> (18 - 6 * i) & 63) as usize] as char);
            } else {
                salida.push('=');
            }
        }
    }
    salida
}

#[cfg(test)]
mod pruebas {
    use super::*;

    fn sesion(clave: &str, nombre: &str, volumen: f32, silencio: bool) -> Sesion {
        Sesion {
            clave: clave.into(),
            nombre: nombre.into(),
            volumen,
            silencio,
            activa: true,
            en_principal: true,
        }
    }

    #[test]
    fn prioriza_sesion_activa_y_salida_principal_sobre_inactiva_vieja() {
        // Sesión activa (0.3) pisa a inactiva vieja (1.0).
        let apps = agrupar(&[
            Sesion {
                clave: "chrome.exe".into(),
                nombre: "Google Chrome".into(),
                volumen: 1.0,
                silencio: false,
                activa: false,
                en_principal: true,
            },
            Sesion {
                clave: "chrome.exe".into(),
                nombre: "Google Chrome".into(),
                volumen: 0.3,
                silencio: false,
                activa: true,
                en_principal: true,
            },
        ]);
        assert_eq!(apps[0].volumen, 0.3);

        // Si ambas están inactivas, la de la salida principal (0.4) pisa a la de otra salida (0.95).
        let steam = agrupar(&[
            Sesion {
                clave: "steamwebhelper.exe".into(),
                nombre: "Steam".into(),
                volumen: 0.95,
                silencio: false,
                activa: false,
                en_principal: false,
            },
            Sesion {
                clave: "steamwebhelper.exe".into(),
                nombre: "Steam".into(),
                volumen: 0.4,
                silencio: false,
                activa: false,
                en_principal: true,
            },
        ]);
        assert_eq!(steam[0].volumen, 0.4);
    }

    #[test]
    fn junta_las_sesiones_de_la_misma_app() {
        let apps = agrupar(&[
            sesion(CLAVE_SISTEMA, "Sonidos del sistema", 1.0, false),
            sesion("chrome.exe", "Google Chrome", 0.4, true),
            sesion("discord.exe", "Discord", 0.8, false),
            sesion("chrome.exe", "Google Chrome", 0.6, false),
        ]);
        let nombres: Vec<_> = apps.iter().map(|a| a.nombre.as_str()).collect();
        assert_eq!(nombres, ["Discord", "Google Chrome", "Sonidos del sistema"]);
        let chrome = &apps[1];
        assert_eq!(chrome.volumen, 0.6);
        assert!(
            !chrome.silencio,
            "una sesión de Chrome suena, así que no está en silencio"
        );
    }

    #[test]
    fn silencio_solo_si_todas_estan_calladas() {
        let apps = agrupar(&[
            sesion("a.exe", "A", 0.5, true),
            sesion("a.exe", "A", 0.5, true),
        ]);
        assert!(apps[0].silencio);
    }

    #[test]
    fn base64_como_el_estandar() {
        assert_eq!(base64(b""), "");
        assert_eq!(base64(b"f"), "Zg==");
        assert_eq!(base64(b"fo"), "Zm8=");
        assert_eq!(base64(b"foo"), "Zm9v");
        assert_eq!(base64(b"foobar"), "Zm9vYmFy");
        assert_eq!(base64(&[0xff, 0xfe, 0x00]), "//4A");
    }
}
