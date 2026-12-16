//! Ajustes del programa de la PC, en `config.json`.

use std::fs;
use std::io;
use std::path::Path;

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct Config {
    pub iniciar_con_windows: bool,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            iniciar_con_windows: true,
        }
    }
}

pub fn cargar(carpeta: &Path) -> Config {
    fs::read_to_string(carpeta.join("config.json"))
        .ok()
        .and_then(|texto| serde_json::from_str(&texto).ok())
        .unwrap_or_default()
}

pub fn guardar(carpeta: &Path, config: &Config) -> io::Result<()> {
    fs::create_dir_all(carpeta)?;
    let destino = carpeta.join("config.json");
    let temporal = destino.with_extension("json.tmp");
    fs::write(&temporal, serde_json::to_string_pretty(config)?)?;
    fs::rename(temporal, destino)
}
