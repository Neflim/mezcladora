//! Los datos de la app de Discord (los guarda conectar-discord.cmd en `discord.json`)
//! y el token de autorización (`discord-token.json`), los dos solo en esta PC.

use std::fs;
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};
use serde_json::Value;

fn redireccion_por_defecto() -> String {
    "http://localhost".to_string()
}

fn api_por_defecto() -> String {
    "https://discord.com/api/v10".to_string()
}

#[derive(Debug, Clone, Deserialize)]
pub struct Config {
    pub client_id: String,
    pub client_secret: String,
    #[serde(default = "redireccion_por_defecto")]
    pub redirect_uri: String,
    /// Solo para las pruebas, que usan un Discord de mentira.
    #[serde(default = "api_por_defecto")]
    pub api: String,
}

impl Config {
    pub fn cargar(carpeta: &Path) -> Option<Self> {
        let texto = fs::read_to_string(carpeta.join("discord.json")).ok()?;
        let config: Config = serde_json::from_str(texto.trim_start_matches('\u{feff}')).ok()?;
        (!config.client_id.trim().is_empty() && !config.client_secret.trim().is_empty())
            .then_some(config)
    }
}

#[derive(Serialize, Deserialize)]
struct Token {
    access_token: String,
    refresh_token: String,
    /// Segundos desde 1970 en que vence.
    vence: u64,
}

fn archivo(carpeta: &Path) -> PathBuf {
    carpeta.join("discord-token.json")
}

fn ahora() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |d| d.as_secs())
}

pub fn olvidar(carpeta: &Path) {
    let _ = fs::remove_file(archivo(carpeta));
}

/// El token guardado, renovado si vence en menos de un día. `None` si no hay o no se pudo renovar.
pub fn guardado(carpeta: &Path, config: &Config) -> Option<String> {
    let texto = fs::read_to_string(archivo(carpeta)).ok()?;
    let token: Token = serde_json::from_str(&texto).ok()?;
    if token.vence > ahora() + 24 * 3600 {
        return Some(token.access_token);
    }
    match pedir(
        carpeta,
        config,
        &[
            ("grant_type", "refresh_token"),
            ("refresh_token", &token.refresh_token),
        ],
    ) {
        Ok(nuevo) => Some(nuevo),
        Err(_) => {
            olvidar(carpeta);
            None
        }
    }
}

/// Canjea el código que dio Discord al aceptar el cartel. Devuelve el token, ya guardado.
pub fn canjear(carpeta: &Path, config: &Config, codigo: &str) -> Result<String, String> {
    pedir(
        carpeta,
        config,
        &[
            ("grant_type", "authorization_code"),
            ("code", codigo),
            ("redirect_uri", &config.redirect_uri),
        ],
    )
}

/// HTTPS con la seguridad del sistema y sus certificados (en Windows, SChannel y el almacén de
/// Windows). Con la lista propia de certificados de ureq, SChannel rechaza la cadena de Discord.
fn agente() -> ureq::Agent {
    let tls = ureq::tls::TlsConfig::builder()
        .provider(ureq::tls::TlsProvider::NativeTls)
        .root_certs(ureq::tls::RootCerts::PlatformVerifier)
        .build();
    ureq::Agent::config_builder()
        .tls_config(tls)
        .timeout_global(Some(Duration::from_secs(20)))
        .http_status_as_error(false)
        .build()
        .into()
}

fn pedir(carpeta: &Path, config: &Config, campos: &[(&str, &str)]) -> Result<String, String> {
    let agente = agente();
    let mut formulario: Vec<(&str, &str)> = vec![
        ("client_id", config.client_id.as_str()),
        ("client_secret", config.client_secret.as_str()),
    ];
    formulario.extend_from_slice(campos);

    let mut respuesta = agente
        .post(format!("{}/oauth2/token", config.api.trim_end_matches('/')))
        .send_form(formulario)
        .map_err(|e| format!("no se pudo conectar con Discord: {e}"))?;
    let estado = respuesta.status();
    let texto = respuesta
        .body_mut()
        .read_to_string()
        .map_err(|e| e.to_string())?;
    if !estado.is_success() {
        let detalle: Value = serde_json::from_str(&texto).unwrap_or(Value::Null);
        let motivo = detalle["error_description"]
            .as_str()
            .or(detalle["error"].as_str())
            .unwrap_or("sin detalle");
        return Err(format!("Discord respondió {} ({motivo})", estado.as_u16()));
    }
    let datos: Value =
        serde_json::from_str(&texto).map_err(|_| "respuesta rara de Discord".to_string())?;
    let token = Token {
        access_token: datos["access_token"]
            .as_str()
            .ok_or("falta el token")?
            .to_string(),
        refresh_token: datos["refresh_token"]
            .as_str()
            .unwrap_or_default()
            .to_string(),
        vence: ahora() + datos["expires_in"].as_u64().unwrap_or(7 * 24 * 3600),
    };
    let _ = fs::create_dir_all(carpeta);
    fs::write(
        archivo(carpeta),
        serde_json::to_string(&token).unwrap_or_default(),
    )
    .map_err(|e| format!("no se pudo guardar el token: {e}"))?;
    Ok(token.access_token)
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn lee_la_config_con_o_sin_bom() {
        let carpeta = std::env::temp_dir().join(format!("mezcladora-discord-{}", ahora()));
        fs::create_dir_all(&carpeta).unwrap();
        assert!(Config::cargar(&carpeta).is_none());
        fs::write(
            carpeta.join("discord.json"),
            "\u{feff}{\"client_id\":\"1\",\"client_secret\":\"s\"}",
        )
        .unwrap();
        let c = Config::cargar(&carpeta).unwrap();
        assert_eq!(
            (c.redirect_uri.as_str(), c.api.as_str()),
            ("http://localhost", "https://discord.com/api/v10")
        );
        fs::write(
            carpeta.join("discord.json"),
            "{\"client_id\":\"\",\"client_secret\":\"s\"}",
        )
        .unwrap();
        assert!(Config::cargar(&carpeta).is_none());
        fs::remove_dir_all(carpeta).unwrap();
    }

    /// Se conecta de verdad a Discord con un cliente que no existe: si la conexión segura anda,
    /// Discord contesta con un error HTTP (y no hay error de certificados).
    #[test]
    #[ignore = "necesita internet: lo corre GitHub Actions en Windows"]
    fn llega_a_discord_por_https() {
        let carpeta = std::env::temp_dir().join(format!("mezcladora-https-{}", ahora()));
        let config = Config {
            client_id: "0".into(),
            client_secret: "x".into(),
            redirect_uri: redireccion_por_defecto(),
            api: api_por_defecto(),
        };
        let error = pedir(&carpeta, &config, &[("grant_type", "client_credentials")]).unwrap_err();
        assert!(
            error.starts_with("Discord respondió"),
            "la conexión segura falló: {error}"
        );
        assert!(!archivo(&carpeta).exists());
    }
}
