//! Ajustes del programa de la PC, en `config.json`.

use std::fs;
use std::io;
use std::path::Path;

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct Config {
    pub iniciar_con_windows: bool,
    /// Ya se mostró el aviso de la primera vez (antes del cartel del Firewall).
    pub bienvenida: bool,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            iniciar_con_windows: !crate::identidad::ES_PRUEBA,
            bienvenida: false,
        }
    }
}

pub fn cargar(carpeta: &Path) -> Config {
    fs::read_to_string(carpeta.join("config.json"))
        .ok()
        .and_then(|texto| serde_json::from_str(&texto).ok())
        .unwrap_or_default()
}

/// `true` solo en una PC donde nunca se usó. Quien ya la tenía (con celus emparejados o ajustes de una
/// versión anterior) ya pasó por el Firewall y no tiene que ver el aviso.
pub fn es_la_primera_vez(carpeta: &Path) -> bool {
    !cargar(carpeta).bienvenida
        && !["emparejados.json", "discord.json", "config.json"]
            .iter()
            .any(|archivo| carpeta.join(archivo).exists())
}

pub fn guardar(carpeta: &Path, config: &Config) -> io::Result<()> {
    fs::create_dir_all(carpeta)?;
    let destino = carpeta.join("config.json");
    let temporal = destino.with_extension("json.tmp");
    fs::write(&temporal, serde_json::to_string_pretty(config)?)?;
    fs::rename(temporal, destino)
}

#[cfg(test)]
mod pruebas {
    use super::*;

    fn carpeta(nombre: &str) -> std::path::PathBuf {
        let c = std::env::temp_dir().join(format!("mezcladora-config-{nombre}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&c);
        fs::create_dir_all(&c).unwrap();
        c
    }

    #[test]
    fn el_aviso_sale_una_sola_vez() {
        let c = carpeta("primera");
        assert!(es_la_primera_vez(&c));
        guardar(&c, &Config { bienvenida: true, ..cargar(&c) }).unwrap();
        assert!(!es_la_primera_vez(&c));
        fs::remove_dir_all(c).unwrap();
    }

    #[test]
    fn quien_ya_la_usaba_no_ve_el_aviso() {
        let c = carpeta("de-antes");
        fs::write(c.join("emparejados.json"), "[]").unwrap();
        assert!(!es_la_primera_vez(&c));
        fs::remove_dir_all(c).unwrap();
    }

    #[test]
    fn lee_la_config_de_antes() {
        let c = carpeta("vieja");
        fs::write(c.join("config.json"), r#"{"iniciar_con_windows": false}"#).unwrap();
        assert!(!cargar(&c).iniciar_con_windows);
        assert!(!es_la_primera_vez(&c));
        fs::remove_dir_all(c).unwrap();
    }
}
