//! Medios de mentira para probar fuera de Windows: una lista de canciones que avanza.

use super::{AccionMedios, Fuente, FuenteMedios, InfoMedios};

pub struct Prueba {
    cancion: usize,
    reproduciendo: bool,
    activa: usize,
}

impl Prueba {
    pub fn new() -> Self {
        Self {
            cancion: 1,
            reproduciendo: true,
            activa: 0,
        }
    }
}

impl Fuente for Prueba {
    fn leer(&mut self) -> Option<InfoMedios> {
        let titulo_spotify = format!("Canción de prueba {}", self.cancion);
        let fuentes = vec![
            FuenteMedios {
                id: "spotify.exe".into(),
                app: "Spotify".into(),
                titulo: titulo_spotify.clone(),
                activa: self.activa == 0,
            },
            FuenteMedios {
                id: "chrome.exe".into(),
                app: "Chrome".into(),
                titulo: "Video de prueba".into(),
                activa: self.activa == 1,
            },
        ];
        if self.activa == 1 {
            Some(InfoMedios {
                titulo: "Video de prueba".into(),
                artista: "YouTube".into(),
                app: "Chrome".into(),
                reproduciendo: self.reproduciendo,
                tapa: None,
                posicion: Some(120),
                duracion: Some(600),
                fuentes,
            })
        } else {
            Some(InfoMedios {
                titulo: titulo_spotify,
                artista: "La Banda de Mentira".into(),
                app: "Spotify".into(),
                reproduciendo: self.reproduciendo,
                tapa: None,
                posicion: Some(64),
                duracion: Some(215),
                fuentes,
            })
        }
    }

    fn hacer(&mut self, accion: AccionMedios) {
        match accion {
            AccionMedios::PlayPausa => self.reproduciendo = !self.reproduciendo,
            AccionMedios::Siguiente => self.cancion += 1,
            AccionMedios::Anterior => self.cancion = self.cancion.saturating_sub(1).max(1),
            AccionMedios::ElegirFuente(id) => {
                self.activa = if id == "chrome.exe" { 1 } else { 0 };
            }
            AccionMedios::Despertar => {}
        }
    }
}
