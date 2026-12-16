//! Audio de mentira para probar el programa fuera de Windows.

use std::time::Instant;

use super::{Backend, CLAVE_SISTEMA, Cambio, Lectura, NivelesCrudos, Sesion};
use crate::protocolo::{Control, ID_GENERAL, ID_MICROFONO, SalidaAudio};

pub struct Prueba {
    general: Control,
    microfono: Control,
    salidas: Vec<SalidaAudio>,
    entradas: Vec<SalidaAudio>,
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
            activa: true,
            en_principal: true,
        };
        let salida = |id: &str, nombre: &str, activa| SalidaAudio {
            id: id.into(),
            nombre: nombre.into(),
            activa,
        };
        Self {
            general: Control {
                volumen: 0.6,
                silencio: false,
            },
            microfono: Control {
                volumen: 0.8,
                silencio: false,
            },
            salidas: vec![
                salida("parlantes", "Parlantes (Realtek)", true),
                salida("auriculares", "Auriculares (USB)", false),
            ],
            entradas: vec![
                salida("mic-usb", "Micrófono USB", true),
                salida("mic-auriculares", "Auriculares (Mic)", false),
            ],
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
    fn leer(&mut self) -> Lectura {
        Lectura {
            general: Some(self.general),
            microfono: Some(self.microfono),
            salidas: self.salidas.clone(),
            entradas: self.entradas.clone(),
            sesiones: self.sesiones.clone(),
        }
    }

    fn niveles(&mut self) -> NivelesCrudos {
        let t = self.inicio.elapsed().as_secs_f32();
        let onda = |velocidad: f32| (t * velocidad).sin() * 0.5 + 0.5;
        let sesiones: Vec<_> = self
            .sesiones
            .iter()
            .enumerate()
            .map(|(i, s)| {
                let nivel = if s.silencio {
                    0.0
                } else {
                    onda(1.0 + i as f32) * s.volumen
                };
                (s.clave.clone(), nivel)
            })
            .collect();
        let general = sesiones.iter().map(|(_, n)| *n).fold(0.0, f32::max) * self.general.volumen;
        let microfono = if self.microfono.silencio {
            0.0
        } else {
            onda(3.0) * self.microfono.volumen
        };
        NivelesCrudos {
            general,
            microfono,
            sesiones,
        }
    }

    fn cambiar(&mut self, id: &str, cambio: &Cambio) {
        let control = match id {
            ID_GENERAL => Some(&mut self.general),
            ID_MICROFONO => Some(&mut self.microfono),
            _ => None,
        };
        if let Some(c) = control {
            match *cambio {
                Cambio::Volumen(v) => c.volumen = v,
                Cambio::Silencio(s) => c.silencio = s,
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

    fn elegir_salida(&mut self, id: &str) {
        if self.salidas.iter().any(|s| s.id == id) {
            for s in &mut self.salidas {
                s.activa = s.id == id;
            }
        }
    }

    fn elegir_entrada(&mut self, id: &str) {
        if self.entradas.iter().any(|e| e.id == id) {
            for e in &mut self.entradas {
                e.activa = e.id == id;
            }
        }
    }

    fn icono(&mut self, _clave: &str) -> Option<Vec<u8>> {
        None
    }
}
