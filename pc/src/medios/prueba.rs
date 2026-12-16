//! Medios de mentira para probar fuera de Windows: una lista de canciones que avanza.

use super::{AccionMedios, Fuente, InfoMedios};

pub struct Prueba {
    cancion: usize,
    reproduciendo: bool,
}

impl Prueba {
    pub fn new() -> Self {
        Self {
            cancion: 1,
            reproduciendo: true,
        }
    }
}

impl Fuente for Prueba {
    fn leer(&mut self) -> Option<InfoMedios> {
        Some(InfoMedios {
            titulo: format!("Canción de prueba {}", self.cancion),
            artista: "La Banda de Mentira".into(),
            app: "Spotify".into(),
            reproduciendo: self.reproduciendo,
            tapa: None,
            posicion: Some(64),
            duracion: Some(215),
        })
    }

    fn hacer(&mut self, accion: AccionMedios) {
        match accion {
            AccionMedios::PlayPausa => self.reproduciendo = !self.reproduciendo,
            AccionMedios::Siguiente => self.cancion += 1,
            AccionMedios::Anterior => self.cancion = self.cancion.saturating_sub(1).max(1),
            AccionMedios::Despertar => {}
        }
    }
}
