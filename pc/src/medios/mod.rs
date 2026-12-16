//! Lo que está sonando (Spotify, YouTube, el reproductor de Windows…) y sus controles:
//! los mismos que aparecen en Windows al tocar las teclas multimedia.

#[cfg(not(any(windows, chequeo_windows)))]
mod prueba;
#[cfg(any(windows, chequeo_windows))]
mod windows;

use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::mpsc::{Receiver, RecvTimeoutError};
use std::time::{Duration, Instant};

use serde::Serialize;
use tokio::sync::watch;

/// Un reproductor multimedia abierto en la PC (Spotify, YouTube en Chrome, YT Music…).
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct FuenteMedios {
    pub id: String,
    pub app: String,
    pub titulo: String,
    pub activa: bool,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct InfoMedios {
    pub titulo: String,
    pub artista: String,
    /// De qué app viene: «Spotify», «Chrome».
    pub app: String,
    pub reproduciendo: bool,
    /// La tapa del disco o la miniatura del video, en base64 (PNG o JPEG).
    pub tapa: Option<String>,
    /// Posición actual en segundos (si el reproductor informa duración).
    pub posicion: Option<u32>,
    /// Duración total en segundos.
    pub duracion: Option<u32>,
    /// Todos los reproductores abiertos en la PC, para poder elegir cuál controlar.
    pub fuentes: Vec<FuenteMedios>,
}

#[derive(Debug, Clone, PartialEq)]
pub enum AccionMedios {
    PlayPausa,
    Siguiente,
    Anterior,
    /// Elegir qué reproductor controlar cuando hay varios abiertos.
    ElegirFuente(String),
    /// Se conectó un celu: leer enseguida sin esperar al próximo segundo.
    Despertar,
}

impl AccionMedios {
    pub fn desde(texto: &str) -> Option<Self> {
        match texto {
            "play_pausa" => Some(Self::PlayPausa),
            "siguiente" => Some(Self::Siguiente),
            "anterior" => Some(Self::Anterior),
            _ => None,
        }
    }
}

pub trait Fuente {
    /// Lo que suena ahora, o `None` si no hay nada.
    fn leer(&mut self) -> Option<InfoMedios>;
    fn hacer(&mut self, accion: AccionMedios);
}

/// Un nombre presentable a partir del identificador que da Windows para la app.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn nombre_de_app(identificador: &str) -> String {
    let minusculas = identificador.to_lowercase();
    let conocidas = [
        ("spotify", "Spotify"),
        ("youtubemusic", "YouTube Music"),
        ("youtube music", "YouTube Music"),
        ("tidal", "TIDAL"),
        ("applemusic", "Apple Music"),
        ("chrome", "Chrome"),
        ("msedge", "Edge"),
        ("firefox", "Firefox"),
        ("308046b0af4a39cb", "Firefox"),
        ("opera", "Opera"),
        ("brave", "Brave"),
        ("zunemusic", "Reproductor multimedia"),
        ("vlc", "VLC"),
        ("discord", "Discord"),
    ];
    if let Some((_, nombre)) = conocidas
        .iter()
        .find(|(clave, _)| minusculas.contains(clave))
    {
        return nombre.to_string();
    }
    let base = identificador
        .split(['!', '_'])
        .next()
        .unwrap_or(identificador);
    let base = base.rsplit(['\\', '/']).next().unwrap_or(base);
    let base = base.trim_end_matches(".exe").trim_end_matches(".EXE");
    let mut letras = base.chars();
    match letras.next() {
        Some(primera) => primera.to_uppercase().chain(letras).collect(),
        None => "Una app".to_string(),
    }
}

/// El hilo de los medios: lee una vez por segundo (solo con celus conectados) y hace lo que piden.
pub fn correr(
    comandos: Receiver<AccionMedios>,
    salida: watch::Sender<Arc<Option<InfoMedios>>>,
    clientes: Arc<AtomicUsize>,
) {
    let mut fuente: Box<dyn Fuente> = match crear() {
        Some(f) => f,
        // Sin controles multimedia en este Windows: no hay nada que mostrar.
        None => {
            while comandos.recv().is_ok() {}
            return;
        }
    };
    loop {
        if clientes.load(Ordering::Relaxed) == 0 {
            // Sin celus conectados no hace falta despertar el hilo cada segundo.
            match comandos.recv() {
                Ok(AccionMedios::Despertar) => continue,
                Ok(accion) => fuente.hacer(accion),
                Err(_) => return,
            }
            continue;
        }
        let info = fuente.leer();
        if **salida.borrow() != info {
            salida.send_replace(Arc::new(info));
        }
        match comandos.recv_timeout(Duration::from_secs(1)) {
            Ok(AccionMedios::Despertar) => {}
            Ok(AccionMedios::ElegirFuente(id)) => {
                fuente.hacer(AccionMedios::ElegirFuente(id));
            }
            Ok(accion) => {
                fuente.hacer(accion);
                // La app tarda un ratito en cambiar de canción o estado; si llegan más toques seguidos, se atienden ya.
                let hasta = Instant::now() + Duration::from_millis(300);
                while let Some(falta) = hasta.checked_duration_since(Instant::now()) {
                    match comandos.recv_timeout(falta) {
                        Ok(AccionMedios::Despertar) => {}
                        Ok(otra) => fuente.hacer(otra),
                        Err(RecvTimeoutError::Timeout) => break,
                        Err(RecvTimeoutError::Disconnected) => return,
                    }
                }
            }
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return,
        }
    }
}

#[cfg(any(windows, chequeo_windows))]
fn crear() -> Option<Box<dyn Fuente>> {
    windows::Gsmtc::new()
        .ok()
        .map(|f| Box::new(f) as Box<dyn Fuente>)
}

#[cfg(not(any(windows, chequeo_windows)))]
fn crear() -> Option<Box<dyn Fuente>> {
    Some(Box::new(prueba::Prueba::new()))
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn nombres_de_apps() {
        assert_eq!(nombre_de_app("Spotify.exe"), "Spotify");
        assert_eq!(nombre_de_app("Chrome"), "Chrome");
        assert_eq!(nombre_de_app("308046B0AF4A39CB"), "Firefox");
        assert_eq!(
            nombre_de_app("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic"),
            "Reproductor multimedia"
        );
        assert_eq!(nombre_de_app("C:\\Juegos\\foobar2000.exe"), "Foobar2000");
        assert_eq!(nombre_de_app(""), "Una app");
    }

    #[test]
    fn acciones() {
        assert_eq!(
            AccionMedios::desde("play_pausa"),
            Some(AccionMedios::PlayPausa)
        );
        assert_eq!(AccionMedios::desde("otra"), None);
    }
}
