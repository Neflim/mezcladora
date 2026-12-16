//! Los datos de la app de Discord (se guardan desde el menú de la bandeja en `discord.json`)
//! y el token de autorización (`discord-token.json`), los dos solo en esta PC.

use std::fs;
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::audio::base64;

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

/// Borra tanto la configuración (`discord.json`) como el token guardado.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn borrar_config(carpeta: &Path) -> std::io::Result<()> {
    olvidar(carpeta);
    match fs::remove_file(carpeta.join("discord.json")) {
        Ok(()) => Ok(()),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(e) => Err(e),
    }
}

/// Comprueba Client ID + Client Secret contra Discord y los guarda en `%APPDATA%\mezcladora\discord.json`.
/// Devuelve el nombre de la app de Discord si salió bien.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn verificar_y_guardar(
    carpeta: &Path,
    client_id: &str,
    client_secret: &str,
) -> Result<String, String> {
    let id = client_id.trim();
    let clave = client_secret.trim();
    if !(15..=22).contains(&id.len()) || !id.bytes().all(|b| b.is_ascii_digit()) {
        return Err("Ese Client ID no parece válido (son solo números, unos 18 o 19 dígitos).".into());
    }
    if clave.is_empty() {
        return Err("Pegá el Client Secret de tu app de Discord.".into());
    }
    let agente = agente();
    let basico = base64(format!("{id}:{clave}").as_bytes());
    let mut respuesta = agente
        .post("https://discord.com/api/v10/oauth2/token")
        .header("Authorization", &format!("Basic {basico}"))
        .send_form([("grant_type", "client_credentials"), ("scope", "identify")])
        .map_err(|e| format!("No se pudo conectar con Discord: {e}"))?;
    let estado = respuesta.status();
    let texto = respuesta
        .body_mut()
        .read_to_string()
        .map_err(|e| format!("No se pudo leer la respuesta de Discord: {e}"))?;
    if !estado.is_success() {
        if matches!(estado.as_u16(), 400 | 401) {
            return Err(
                "Discord no aceptó ese Client ID o Client Secret. Fijate de copiarlos de la misma app (Reset Secret genera una clave nueva)."
                    .into(),
            );
        }
        return Err(format!("Discord respondió con error {}.", estado.as_u16()));
    }
    let datos: Value = serde_json::from_str(&texto).unwrap_or(Value::Null);
    let mut nombre = "Mezcladora".to_string();
    if let Some(tok) = datos["access_token"].as_str()
        && let Ok(mut info) = agente
            .get("https://discord.com/api/v10/oauth2/@me")
            .header("Authorization", &format!("Bearer {tok}"))
            .call()
        && info.status().is_success()
        && let Ok(cuerpo) = info.body_mut().read_to_string()
        && let Ok(json_info) = serde_json::from_str::<Value>(&cuerpo)
        && let Some(n) = json_info["application"]["name"].as_str()
        && !n.trim().is_empty()
    {
        nombre = n.trim().to_string();
    }

    fs::create_dir_all(carpeta).map_err(|e| format!("No se pudo crear la carpeta de datos: {e}"))?;
    let json = serde_json::json!({
        "client_id": id,
        "client_secret": clave,
        "redirect_uri": redireccion_por_defecto(),
    });
    let destino = carpeta.join("discord.json");
    let temporal = destino.with_extension("json.tmp");
    let contenido = serde_json::to_string_pretty(&json).unwrap_or_default();
    fs::write(&temporal, contenido)
        .and_then(|()| fs::rename(&temporal, &destino))
        .map_err(|e| format!("No se pudo guardar discord.json: {e}"))?;
    olvidar(carpeta);
    Ok(nombre)
}

#[derive(Debug)]
enum ErrorPedido {
    /// Discord rechazó el token o el código (400/401): no sirve reintentar con lo mismo.
    Rechazado(String),
    /// Error de red, corte temporal o falla del servidor: el token guardado todavía puede servir.
    Transitorio(String),
}

impl ErrorPedido {
    fn mensaje(self) -> String {
        match self {
            Self::Rechazado(m) | Self::Transitorio(m) => m,
        }
    }
}

/// El token guardado, renovado si vence en menos de un día. `None` si no hay o fue rechazado.
pub fn guardado(carpeta: &Path, config: &Config) -> Option<String> {
    let texto = fs::read_to_string(archivo(carpeta)).ok()?;
    let token: Token = serde_json::from_str(&texto).ok()?;
    let ya = ahora();
    if token.vence > ya + 24 * 3600 {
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
        Err(ErrorPedido::Rechazado(_)) => {
            olvidar(carpeta);
            None
        }
        Err(ErrorPedido::Transitorio(_)) => {
            // Si no había internet no borramos el refresh_token; si el access_token sigue vigente, se usa.
            (token.vence > ya).then_some(token.access_token)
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
    .map_err(ErrorPedido::mensaje)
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

fn pedir(
    carpeta: &Path,
    config: &Config,
    campos: &[(&str, &str)],
) -> Result<String, ErrorPedido> {
    let agente = agente();
    let mut formulario: Vec<(&str, &str)> = vec![
        ("client_id", config.client_id.as_str()),
        ("client_secret", config.client_secret.as_str()),
    ];
    formulario.extend_from_slice(campos);

    let mut respuesta = agente
        .post(format!("{}/oauth2/token", config.api.trim_end_matches('/')))
        .send_form(formulario)
        .map_err(|e| ErrorPedido::Transitorio(format!("no se pudo conectar con Discord: {e}")))?;
    let estado = respuesta.status();
    let texto = respuesta
        .body_mut()
        .read_to_string()
        .map_err(|e| ErrorPedido::Transitorio(e.to_string()))?;
    if !estado.is_success() {
        let detalle: Value = serde_json::from_str(&texto).unwrap_or(Value::Null);
        let motivo = detalle["error_description"]
            .as_str()
            .or(detalle["error"].as_str())
            .unwrap_or("sin detalle");
        let mensaje = format!("Discord respondió {} ({motivo})", estado.as_u16());
        return Err(if matches!(estado.as_u16(), 400 | 401) {
            ErrorPedido::Rechazado(mensaje)
        } else {
            ErrorPedido::Transitorio(mensaje)
        });
    }
    let datos: Value = serde_json::from_str(&texto)
        .map_err(|_| ErrorPedido::Transitorio("respuesta rara de Discord".to_string()))?;
    let token = Token {
        access_token: datos["access_token"]
            .as_str()
            .ok_or_else(|| ErrorPedido::Transitorio("falta el token".to_string()))?
            .to_string(),
        refresh_token: datos["refresh_token"]
            .as_str()
            .unwrap_or_default()
            .to_string(),
        vence: ahora() + datos["expires_in"].as_u64().unwrap_or(7 * 24 * 3600),
    };
    let _ = fs::create_dir_all(carpeta);
    let destino = archivo(carpeta);
    let temporal = destino.with_extension("json.tmp");
    let contenido = serde_json::to_string(&token).unwrap_or_default();
    fs::write(&temporal, contenido)
        .and_then(|()| fs::rename(&temporal, &destino))
        .map_err(|e| ErrorPedido::Transitorio(format!("no se pudo guardar el token: {e}")))?;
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

    #[test]
    fn no_borra_el_token_si_no_hay_internet() {
        let carpeta = std::env::temp_dir().join(format!("mezcladora-discord-red-{}", ahora()));
        fs::create_dir_all(&carpeta).unwrap();
        let token = Token {
            access_token: "vigente".into(),
            refresh_token: "renovar".into(),
            // Vence en 1 hora (< 24h): intenta renovar, pero sigue vigente si no hay red.
            vence: ahora() + 3600,
        };
        fs::write(archivo(&carpeta), serde_json::to_string(&token).unwrap()).unwrap();
        let puerto = std::net::TcpListener::bind("127.0.0.1:0")
            .unwrap()
            .local_addr()
            .unwrap()
            .port();
        let config = Config {
            client_id: "1".into(),
            client_secret: "s".into(),
            redirect_uri: redireccion_por_defecto(),
            api: format!("http://127.0.0.1:{puerto}"),
        };
        assert_eq!(guardado(&carpeta, &config).as_deref(), Some("vigente"));
        assert!(archivo(&carpeta).exists());
        fs::remove_dir_all(carpeta).unwrap();
    }

    #[test]
    fn valida_client_id_y_secret_antes_de_llamar_a_discord() {
        let carpeta = std::env::temp_dir().join(format!("mezcladora-discord-val-{}", ahora()));
        assert!(verificar_y_guardar(&carpeta, "abc", "clave").is_err());
        assert!(verificar_y_guardar(&carpeta, "12345", "clave").is_err());
        assert!(verificar_y_guardar(&carpeta, "123456789012345678", "   ").is_err());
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
        let error = pedir(&carpeta, &config, &[("grant_type", "client_credentials")])
            .unwrap_err()
            .mensaje();
        assert!(
            error.starts_with("Discord respondió"),
            "la conexión segura falló: {error}"
        );
        assert!(!archivo(&carpeta).exists());
    }
}
