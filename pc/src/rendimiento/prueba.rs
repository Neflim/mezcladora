//! Rendimiento de mentira para probar fuera de Windows.

use std::time::Instant;

use super::{EstadoFps, Fps, Fuente, Gpu, Proceso, Rendimiento};

pub struct Prueba {
    inicio: Instant,
}

impl Prueba {
    pub fn new() -> Self {
        Self {
            inicio: Instant::now(),
        }
    }
}

impl Fuente for Prueba {
    fn leer(&mut self) -> Rendimiento {
        let t = self.inicio.elapsed().as_secs_f32();
        let onda = |velocidad: f32| (t * velocidad).sin() * 0.5 + 0.5;
        Rendimiento {
            cpu: (20.0 + onda(0.7) * 40.0).round(),
            cpu_nombre: Some("AMD Ryzen 5 5600X (de prueba)".into()),
            ram_usada: 9_800,
            ram_total: 16_000,
            gpu: Some(Gpu {
                nombre: "NVIDIA GeForce RTX 5060 (de prueba)".into(),
                uso: (60.0 + onda(0.5) * 35.0) as u32,
                temperatura: Some((58.0 + onda(0.2) * 10.0) as u32),
                vram_usada: 5_200,
                vram_total: 8_192,
                potencia: Some(120),
                ventilador: Some(45),
            }),
            fps: Some(Fps {
                app: "Juego de prueba".into(),
                valor: (130.0 + onda(1.3) * 20.0).round(),
            }),
            fps_estado: EstadoFps::Midiendo,
            procesos: vec![
                Proceso {
                    nombre: "Juego de prueba".into(),
                    cpu: (25.0 + onda(0.8) * 15.0).round(),
                    ram: 3_400,
                },
                Proceso {
                    nombre: "Google Chrome".into(),
                    cpu: (6.0 + onda(0.4) * 5.0).round(),
                    ram: 2_150,
                },
                Proceso {
                    nombre: "Discord".into(),
                    cpu: 3.5,
                    ram: 620,
                },
                Proceso {
                    nombre: "Spotify".into(),
                    cpu: 1.5,
                    ram: 410,
                },
                Proceso {
                    nombre: "Steam".into(),
                    cpu: 0.8,
                    ram: 320,
                },
            ],
        }
    }
}
