//! Audio de mentira para probar el programa fuera de Windows.

use std::time::Instant;

use super::{Backend, CLAVE_SISTEMA, Cambio, Sesion};
use crate::protocolo::{Control, ID_GENERAL};

pub struct Prueba {
    general: Control,
    sesiones: Vec<Sesion>,
    inicio: Instant,
}

impl Prueba {
    pub fn new() -> Self {
        let s = |clave: &str, nombre: &str, volumen| Sesion {
            clave: clave.into(),
            nombre: nombre.into(),
            volumen,
            silencio: false,
        };
        Self {
            general: Control {
                volumen: 0.6,
                silencio: false,
            },
            sesiones: vec![
                s("discord.exe", "Discord", 1.0),
                s("chrome.exe", "Google Chrome", 0.8),
                s("chrome.exe", "Google Chrome", 0.5),
                s("spotify.exe", "Spotify", 0.7),
                s(CLAVE_SISTEMA, "Sonidos del sistema", 1.0),
            ],
            inicio: Instant::now(),
        }
    }
}

impl Backend for Prueba {
    fn leer(&mut self) -> (Option<Control>, Vec<Sesion>) {
        (Some(self.general), self.sesiones.clone())
    }

    fn niveles(&mut self) -> (f32, Vec<(String, f32)>) {
        let t = self.inicio.elapsed().as_secs_f32();
        let ondas: Vec<_> = self
            .sesiones
            .iter()
            .enumerate()
            .map(|(i, s)| {
                let nivel = if s.silencio {
                    0.0
                } else {
                    ((t * (1.0 + i as f32)).sin() * 0.5 + 0.5) * s.volumen
                };
                (s.clave.clone(), nivel)
            })
            .collect();
        let general = ondas.iter().map(|(_, n)| *n).fold(0.0, f32::max) * self.general.volumen;
        (general, ondas)
    }

    fn cambiar(&mut self, id: &str, cambio: &Cambio) {
        if id == ID_GENERAL {
            match *cambio {
                Cambio::Volumen(v) => self.general.volumen = v,
                Cambio::Silencio(s) => self.general.silencio = s,
            }
            return;
        }
        for s in self.sesiones.iter_mut().filter(|s| s.clave == id) {
            match *cambio {
                Cambio::Volumen(v) => s.volumen = v,
                Cambio::Silencio(silencio) => s.silencio = silencio,
            }
        }
    }

    fn icono(&mut self, _clave: &str) -> Option<Vec<u8>> {
        None
    }
}
