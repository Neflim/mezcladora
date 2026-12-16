//! Los mensajes entre el celu y la PC: una línea de JSON por mensaje, por TCP.
//!
//! El celu empieza con `hola`. Si no tiene un token válido, la PC muestra un
//! código de 4 números y el celu lo tiene que mandar (`codigo`). Después la PC
//! manda `estado` cada vez que algo cambia y `niveles` unas 10 veces por segundo.

use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

use crate::discord::EstadoDiscord;
use crate::medios::InfoMedios;
use crate::rendimiento::Rendimiento;

/// Puerto TCP donde escucha la PC.
pub const PUERTO: u16 = 47800;

/// El `id` que usa el celu para el volumen general de la PC.
pub const ID_GENERAL: &str = "general";

/// El `id` del micrófono predeterminado de la PC.
pub const ID_MICROFONO: &str = "microfono";

/// Volumen (0 a 1) y silencio de algo.
#[derive(Debug, Clone, Copy, PartialEq, Serialize)]
pub struct Control {
    pub volumen: f32,
    pub silencio: bool,
}

/// Una app que hace (o hizo) sonido. Si tiene varias sesiones de audio, como
/// Chrome, aparece una sola vez.
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct App {
    pub id: String,
    pub nombre: String,
    pub volumen: f32,
    pub silencio: bool,
}

/// Un dispositivo por donde sale el sonido (parlantes, auriculares).
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct SalidaAudio {
    pub id: String,
    pub nombre: String,
    /// La que Windows usa ahora.
    pub activa: bool,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize)]
pub struct Estado {
    /// `None` si la PC no tiene por dónde sacar sonido (por ejemplo, sin parlantes).
    pub general: Option<Control>,
    /// `None` si no hay micrófono.
    pub microfono: Option<Control>,
    pub salidas: Vec<SalidaAudio>,
    /// Micrófonos conectados (para elegir cuál usa Windows).
    pub entradas: Vec<SalidaAudio>,
    pub apps: Vec<App>,
}

/// Cuánto suena cada cosa ahora mismo, de 0 a 1.
#[derive(Debug, Clone, Default, PartialEq, Serialize)]
pub struct Niveles {
    pub general: f32,
    pub microfono: f32,
    pub apps: BTreeMap<String, f32>,
}

/// Lo que manda el celu.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(tag = "tipo", rename_all = "snake_case")]
pub enum DelCelu {
    Hola {
        /// Identificador fijo del celu, inventado por la app la primera vez.
        equipo: String,
        /// Para mostrar en la PC: «Pixel de Josué».
        #[serde(default)]
        nombre: String,
        #[serde(default)]
        token: Option<String>,
    },
    Codigo {
        codigo: String,
    },
    Volumen {
        id: String,
        valor: f32,
    },
    Silencio {
        id: String,
        valor: bool,
    },
    /// Volumen de una persona de Discord, de 0 a 200.
    DiscordVolumen {
        id: String,
        valor: f32,
    },
    DiscordSilencio {
        id: String,
        valor: bool,
    },
    /// Silenciarse o ensordecerse uno mismo en Discord.
    DiscordYo {
        #[serde(default)]
        silencio: Option<bool>,
        #[serde(default)]
        ensordecido: Option<bool>,
    },
    DiscordReintentar,
    /// Usar esta salida de audio como la predeterminada.
    Salida {
        id: String,
    },
    /// Usar este micrófono como el predeterminado.
    Entrada {
        id: String,
    },
    /// «play_pausa», «siguiente» o «anterior».
    Medios {
        accion: String,
    },
    /// Elegir qué reproductor controlar cuando hay varios abiertos.
    MediosFuente {
        id: String,
    },
}

/// Lo que manda la PC.
#[derive(Debug, Serialize)]
#[serde(tag = "tipo", rename_all = "snake_case")]
pub enum DeLaPc<'a> {
    PedirCodigo {
        pc: &'a str,
    },
    CodigoIncorrecto {
        quedan: u32,
    },
    Emparejado {
        token: &'a str,
    },
    Rechazado {
        motivo: &'a str,
    },
    Estado {
        pc: &'a str,
        #[serde(flatten)]
        estado: &'a Estado,
    },
    Niveles(&'a Niveles),
    Icono {
        id: &'a str,
        png: &'a str,
    },
    /// El canal de voz de Discord y quién está.
    Discord(&'a EstadoDiscord),
    /// Las personas de Discord que están hablando ahora.
    Hablando {
        ids: &'a [String],
    },
    /// Lo que está sonando (música o video); `null` si nada.
    Medios {
        info: Option<&'a InfoMedios>,
    },
    /// CPU, RAM, GPU y FPS.
    Rendimiento(&'a Rendimiento),
}

impl DeLaPc<'_> {
    pub fn linea(&self) -> String {
        let mut texto =
            serde_json::to_string(self).expect("los mensajes siempre se pueden convertir");
        texto.push('\n');
        texto
    }
}

/// Lee un mensaje del celu. Los volúmenes raros (NaN, fuera de 0 a 1) se corrigen.
pub fn leer(linea: &str) -> Option<DelCelu> {
    let mensaje: DelCelu = serde_json::from_str(linea.trim()).ok()?;
    Some(match mensaje {
        DelCelu::Volumen { valor, .. } if !valor.is_finite() => return None,
        DelCelu::Volumen { id, valor } => DelCelu::Volumen {
            id,
            valor: valor.clamp(0.0, 1.0),
        },
        DelCelu::DiscordVolumen { valor, .. } if !valor.is_finite() => return None,
        DelCelu::DiscordVolumen { id, valor } => DelCelu::DiscordVolumen {
            id,
            valor: valor.clamp(0.0, 200.0),
        },
        otro => otro,
    })
}

/// Redondea a 3 decimales para que los mensajes sean cortos.
pub fn redondear(valor: f32) -> f32 {
    (valor.clamp(0.0, 1.0) * 1000.0).round() / 1000.0
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn lee_los_mensajes_del_celu() {
        assert_eq!(
            leer(r#"{"tipo":"hola","equipo":"abc","nombre":"Pixel","token":null}"#),
            Some(DelCelu::Hola {
                equipo: "abc".into(),
                nombre: "Pixel".into(),
                token: None
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"codigo","codigo":"0042"}"#),
            Some(DelCelu::Codigo {
                codigo: "0042".into()
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"volumen","id":"discord.exe","valor":1.7}"#),
            Some(DelCelu::Volumen {
                id: "discord.exe".into(),
                valor: 1.0
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"silencio","id":"general","valor":true}"#),
            Some(DelCelu::Silencio {
                id: "general".into(),
                valor: true
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"discord_volumen","id":"42","valor":250}"#),
            Some(DelCelu::DiscordVolumen {
                id: "42".into(),
                valor: 200.0
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"discord_reintentar"}"#),
            Some(DelCelu::DiscordReintentar)
        );
        assert_eq!(
            leer(r#"{"tipo":"discord_yo","silencio":true}"#),
            Some(DelCelu::DiscordYo {
                silencio: Some(true),
                ensordecido: None,
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"salida","id":"{0.0.0}"}"#),
            Some(DelCelu::Salida {
                id: "{0.0.0}".into()
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"entrada","id":"{mic.1}"}"#),
            Some(DelCelu::Entrada {
                id: "{mic.1}".into()
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"medios","accion":"siguiente"}"#),
            Some(DelCelu::Medios {
                accion: "siguiente".into()
            })
        );
        assert_eq!(
            leer(r#"{"tipo":"medios_fuente","id":"Spotify.exe"}"#),
            Some(DelCelu::MediosFuente {
                id: "Spotify.exe".into()
            })
        );
        assert_eq!(leer(r#"{"tipo":"cualquiera"}"#), None);
        assert_eq!(leer("no es json"), None);
    }

    #[test]
    fn arma_los_mensajes_de_la_pc() {
        let estado = Estado {
            general: Some(Control {
                volumen: 0.5,
                silencio: false,
            }),
            microfono: None,
            salidas: vec![],
            entradas: vec![],
            apps: vec![App {
                id: "discord.exe".into(),
                nombre: "Discord".into(),
                volumen: 1.0,
                silencio: true,
            }],
        };
        let linea = DeLaPc::Estado {
            pc: "PC",
            estado: &estado,
        }
        .linea();
        assert!(linea.ends_with('\n'));
        let json: serde_json::Value = serde_json::from_str(&linea).unwrap();
        assert_eq!(json["tipo"], "estado");
        assert_eq!(json["pc"], "PC");
        assert_eq!(json["general"]["volumen"], 0.5);
        assert_eq!(json["apps"][0]["nombre"], "Discord");

        let mut niveles = Niveles {
            general: 0.25,
            ..Default::default()
        };
        niveles.apps.insert("chrome.exe".into(), 0.125);
        let json: serde_json::Value =
            serde_json::from_str(&DeLaPc::Niveles(&niveles).linea()).unwrap();
        assert_eq!(json["tipo"], "niveles");
        assert_eq!(json["apps"]["chrome.exe"], 0.125);

        let discord = EstadoDiscord::con(crate::discord::Situacion::SinCanal, "Entrá a un canal");
        let json: serde_json::Value =
            serde_json::from_str(&DeLaPc::Discord(&discord).linea()).unwrap();
        assert_eq!(json["tipo"], "discord");
        assert_eq!(json["situacion"], "sin_canal");
        let ids = vec!["7".to_string()];
        let json: serde_json::Value =
            serde_json::from_str(&DeLaPc::Hablando { ids: &ids }.linea()).unwrap();
        assert_eq!(json["ids"][0], "7");

        let json: serde_json::Value =
            serde_json::from_str(&DeLaPc::CodigoIncorrecto { quedan: 2 }.linea()).unwrap();
        assert_eq!(json["tipo"], "codigo_incorrecto");
        assert_eq!(json["quedan"], 2);
    }
}
