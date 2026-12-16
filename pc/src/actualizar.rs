//! Revisión y auto-actualización en 1 clic desde `versiones.json` (Cloudflare Pages)
//! y el ejecutable oficial de GitHub Releases.

#![cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Mutex;
#[cfg(any(windows, chequeo_windows))]
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;

use serde_json::Value;

pub const VERSION_ACTUAL: &str = env!("CARGO_PKG_VERSION");
pub const URL_PAGINA: &str = "https://mezcladora.pages.dev";
const URL_VERSIONES: &str = "https://mezcladora.pages.dev/versiones.json";
const PREFIJO_DESCARGA: &str = "https://github.com/Neflim/mezcladora/releases/download/";
const TAMANO_MINIMO_EXE: usize = 200 * 1024;
const TAMANO_MAXIMO_EXE: u64 = 50 * 1024 * 1024;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Disponible {
    pub version: String,
    /// Link directo al `.exe` en GitHub Releases si está en `versiones.json`.
    pub url_exe: Option<String>,
    /// Tamaño exacto del `.exe` sin comprimir (para verificar la descarga).
    pub tamano_exe: Option<u64>,
}

static DISPONIBLE: Mutex<Option<Disponible>> = Mutex::new(None);
#[cfg(any(windows, chequeo_windows))]
static ACTUALIZANDO: AtomicBool = AtomicBool::new(false);

/// Devuelve la última actualización detectada en segundo plano, si hay una más nueva.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn disponible_en_cache() -> Option<Disponible> {
    DISPONIBLE
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .clone()
}

/// Arranca un chequeo silencioso unos segundos después de iniciar la PC (sin molestar si no hay red).
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn iniciar_chequeo_en_segundo_plano() {
    let _ = std::thread::Builder::new()
        .name("actualizar-check".into())
        .spawn(|| {
            std::thread::sleep(Duration::from_secs(6));
            if let Ok(disponible) = consultar() {
                *DISPONIBLE.lock().unwrap_or_else(|e| e.into_inner()) = disponible;
            }
        });
}

/// Borra los restos `.viejo` / `.nuevo` que deja una auto-actualización anterior.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn limpiar_restos(reintentar: bool) {
    let Ok(exe) = std::env::current_exe() else {
        return;
    };
    let viejo = ruta_con_sufijo(&exe, ".viejo");
    let nuevo = ruta_con_sufijo(&exe, ".nuevo");
    let intentos = if reintentar { 15 } else { 1 };
    for _ in 0..intentos {
        let _ = fs::remove_file(&nuevo);
        match fs::remove_file(&viejo) {
            Ok(()) => break,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => break,
            Err(_) if reintentar => std::thread::sleep(Duration::from_millis(200)),
            Err(_) => break,
        }
    }
}

/// Compara versiones tipo `0.5.3` o `v0.5.3-build.21`.
pub fn es_mas_nueva(remota: &str, local: &str) -> bool {
    let parsear = |texto: &str| -> Option<Vec<u32>> {
        let limpia = texto
            .trim()
            .trim_start_matches(['v', 'V'])
            .split(['-', '+'])
            .next()?
            .trim();
        if limpia.is_empty() {
            return None;
        }
        limpia.split('.').map(|p| p.parse::<u32>().ok()).collect()
    };
    let (Some(mut r), Some(mut l)) = (parsear(remota), parsear(local)) else {
        return false;
    };
    let largo = r.len().max(l.len());
    r.resize(largo, 0);
    l.resize(largo, 0);
    r > l
}

fn parsear_versiones(json: &str, version_local: &str) -> Result<Option<Disponible>, String> {
    let datos: Value = serde_json::from_str(json)
        .map_err(|_| "La respuesta de actualizaciones no se pudo leer.".to_string())?;
    let pc = &datos["pc"];
    let version = pc["version"]
        .as_str()
        .map(str::trim)
        .filter(|v| !v.is_empty())
        .ok_or_else(|| "No se encontró el número de versión.".to_string())?;
    if !es_mas_nueva(version, version_local) {
        return Ok(None);
    }
    let url_exe = pc["url_directa"]
        .as_str()
        .map(str::trim)
        .filter(|u| u.starts_with(PREFIJO_DESCARGA) && u.ends_with(".exe"))
        .map(str::to_string);
    let tamano_exe = pc["tamano_original"].as_u64().filter(|&t| t > 0);
    Ok(Some(Disponible {
        version: version.to_string(),
        url_exe,
        tamano_exe,
    }))
}

fn agente(timeout_segundos: u64) -> ureq::Agent {
    let tls = ureq::tls::TlsConfig::builder()
        .provider(ureq::tls::TlsProvider::NativeTls)
        .root_certs(ureq::tls::RootCerts::PlatformVerifier)
        .build();
    ureq::Agent::config_builder()
        .tls_config(tls)
        .timeout_global(Some(Duration::from_secs(timeout_segundos)))
        .http_status_as_error(false)
        .build()
        .into()
}

/// Consulta `versiones.json` y devuelve `Some` solo si hay una versión más nueva que `VERSION_ACTUAL`.
pub fn consultar() -> Result<Option<Disponible>, String> {
    let mut resp = agente(12)
        .get(URL_VERSIONES)
        .call()
        .map_err(|e| format!("No se pudo consultar actualizaciones: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!(
            "El servidor de actualizaciones respondió error {}.",
            resp.status().as_u16()
        ));
    }
    let texto = resp
        .body_mut()
        .read_to_string()
        .map_err(|e| format!("No se pudo leer el listado de versiones: {e}"))?;
    let resultado = parsear_versiones(&texto, VERSION_ACTUAL)?;
    *DISPONIBLE.lock().unwrap_or_else(|e| e.into_inner()) = resultado.clone();
    Ok(resultado)
}

fn ruta_con_sufijo(exe: &Path, sufijo: &str) -> PathBuf {
    let mut texto = exe.as_os_str().to_os_string();
    texto.push(sufijo);
    PathBuf::from(texto)
}

fn reemplazar_ejecutable(exe: &Path, bytes: &[u8]) -> Result<(), String> {
    if bytes.len() < TAMANO_MINIMO_EXE || !bytes.starts_with(b"MZ") {
        return Err("El archivo descargado no parece un ejecutable válido.".into());
    }
    let nuevo = ruta_con_sufijo(exe, ".nuevo");
    let viejo = ruta_con_sufijo(exe, ".viejo");
    fs::write(&nuevo, bytes).map_err(|e| {
        if e.kind() == std::io::ErrorKind::PermissionDenied {
            "Windows no dejó escribir en la carpeta donde está Mezcladora.".to_string()
        } else {
            format!("No se pudo guardar la nueva versión: {e}")
        }
    })?;
    let _ = fs::remove_file(&viejo);
    if let Err(e) = fs::rename(exe, &viejo) {
        let _ = fs::remove_file(&nuevo);
        return Err(format!("No se pudo reemplazar el ejecutable actual: {e}"));
    }
    if let Err(e) = fs::rename(&nuevo, exe) {
        // Restauramos el original si falló el segundo paso.
        let _ = fs::rename(&viejo, exe);
        let _ = fs::remove_file(&nuevo);
        return Err(format!("No se pudo activar la nueva versión: {e}"));
    }
    Ok(())
}

#[cfg(any(windows, chequeo_windows))]
fn descargar_e_instalar(disponible: &Disponible) -> Result<(), String> {
    let Some(url) = disponible.url_exe.as_deref() else {
        return Err("Esta versión todavía no trae descarga directa automática.".into());
    };
    let mut resp = agente(90)
        .get(url)
        .call()
        .map_err(|e| format!("No se pudo descargar la nueva versión: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!(
            "La descarga falló con error {}.",
            resp.status().as_u16()
        ));
    }
    let bytes = resp
        .body_mut()
        .with_config()
        .limit(TAMANO_MAXIMO_EXE)
        .read_to_vec()
        .map_err(|e| format!("Se cortó la descarga de la actualización: {e}"))?;
    if let Some(esperado) = disponible.tamano_exe
        && bytes.len() as u64 != esperado
    {
        return Err("La descarga quedó incompleta. Probá de nuevo en un instante.".into());
    }
    let exe = std::env::current_exe()
        .map_err(|e| format!("No se pudo ubicar mezcladora.exe: {e}"))?;
    reemplazar_ejecutable(&exe, &bytes)
}

/// Flujo interactivo disparado desde el menú de la bandeja (en un hilo propio para no trabar).
/// Si termina de instalar el nuevo `.exe`, envía `mensaje_reinicio` a `ventana`.
#[cfg(any(windows, chequeo_windows))]
pub fn buscar_interactivo(ventana: windows::Win32::Foundation::HWND, mensaje_reinicio: u32) {
    use windows::Win32::Foundation::{HWND, LPARAM, WPARAM};
    use windows::Win32::UI::WindowsAndMessaging::{
        IDYES, MB_ICONQUESTION, MB_YESNO, MessageBoxW, PostMessageW,
    };
    use windows::core::{HSTRING, w};

    if ACTUALIZANDO.swap(true, Ordering::SeqCst) {
        return;
    }
    let ventana_raw = ventana.0 as usize;
    let _ = std::thread::Builder::new()
        .name("actualizar-ui".into())
        .spawn(move || {
            let destino = HWND(ventana_raw as *mut _);
            let resultado = consultar();
            match resultado {
                Err(err) => {
                    crate::sistema::error(&format!(
                        "{err}\n\nFijate tu conexión a internet e intentá de nuevo."
                    ));
                }
                Ok(None) => {
                    crate::sistema::mensaje(&format!(
                        "Ya tenés la última versión de Mezcladora (v{VERSION_ACTUAL})."
                    ));
                }
                Ok(Some(nueva)) => {
                    let pregunta = if nueva.url_exe.is_some() {
                        format!(
                            "Hay una versión nueva de Mezcladora: v{} (tenés v{VERSION_ACTUAL}).\n\n\
                             ¿Querés actualizar ahora? Se descarga y reinicia sola en unos segundos.",
                            nueva.version
                        )
                    } else {
                        format!(
                            "Hay una versión nueva de Mezcladora: v{} (tenés v{VERSION_ACTUAL}).\n\n\
                             ¿Querés abrir la página de descarga?",
                            nueva.version
                        )
                    };
                    let acepta = unsafe {
                        MessageBoxW(
                            Some(destino),
                            &HSTRING::from(pregunta),
                            w!("Mezcladora"),
                            MB_YESNO | MB_ICONQUESTION,
                        ) == IDYES
                    };
                    if acepta {
                        if nueva.url_exe.is_some() {
                            match descargar_e_instalar(&nueva) {
                                Ok(()) => {
                                    let _ = unsafe {
                                        PostMessageW(
                                            Some(destino),
                                            mensaje_reinicio,
                                            WPARAM(0),
                                            LPARAM(0),
                                        )
                                    };
                                }
                                Err(err) => {
                                    let aviso = format!(
                                        "{err}\n\n¿Querés abrir la página de descarga para bajarla a mano?"
                                    );
                                    let abrir = unsafe {
                                        MessageBoxW(
                                            Some(destino),
                                            &HSTRING::from(aviso),
                                            w!("Mezcladora"),
                                            MB_YESNO | MB_ICONQUESTION,
                                        ) == IDYES
                                    };
                                    if abrir {
                                        crate::sistema::abrir_url(URL_PAGINA);
                                    }
                                }
                            }
                        } else {
                            crate::sistema::abrir_url(URL_PAGINA);
                        }
                    }
                }
            }
            ACTUALIZANDO.store(false, Ordering::SeqCst);
        });
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn compara_versiones_semver() {
        assert!(es_mas_nueva("0.5.3", "0.5.2"));
        assert!(es_mas_nueva("v0.5.10-build.30", "0.5.3"));
        assert!(es_mas_nueva("1.0.0", "0.9.9"));
        assert!(!es_mas_nueva("0.5.2", "0.5.2"));
        assert!(!es_mas_nueva("0.5.1", "0.5.2"));
        assert!(!es_mas_nueva("rara", "0.5.2"));
    }

    #[test]
    fn parsea_versiones_json_y_valida_url() {
        let json = r#"{
            "pc": {
                "archivo": "descargas/mezcladora-pc.zip",
                "version": "0.6.0",
                "tamano": 1500000,
                "tamano_original": 3400000,
                "url_directa": "https://github.com/Neflim/mezcladora/releases/download/v0.6.0-build.25/mezcladora.exe"
            }
        }"#;
        let disp = parsear_versiones(json, "0.5.3").unwrap().unwrap();
        assert_eq!(disp.version, "0.6.0");
        assert_eq!(disp.tamano_exe, Some(3_400_000));
        assert!(disp.url_exe.as_deref().unwrap().ends_with("mezcladora.exe"));

        // Misma versión o menor → None.
        assert!(parsear_versiones(json, "0.6.0").unwrap().is_none());

        // URL de dominio no oficial → descartada por seguridad (no descarga de cualquier lado).
        let trucho = r#"{"pc":{"version":"0.9.0","url_directa":"https://evil.example/mezcladora.exe"}}"#;
        let d2 = parsear_versiones(trucho, "0.5.3").unwrap().unwrap();
        assert!(d2.url_exe.is_none());
    }

    #[test]
    fn reemplaza_ejecutable_y_rechaza_archivos_invalidos() {
        let carpeta = std::env::temp_dir().join(format!("mezcladora-upd-{}", std::process::id()));
        let _ = fs::create_dir_all(&carpeta);
        let exe = carpeta.join("mezcladora.exe");
        fs::write(&exe, b"MZ-viejo").unwrap();

        assert!(reemplazar_ejecutable(&exe, b"no es exe").is_err());
        assert_eq!(fs::read(&exe).unwrap(), b"MZ-viejo");

        let mut nuevo = vec![0u8; TAMANO_MINIMO_EXE + 16];
        nuevo[0] = b'M';
        nuevo[1] = b'Z';
        nuevo[2] = b'!';
        reemplazar_ejecutable(&exe, &nuevo).unwrap();
        assert_eq!(fs::read(&exe).unwrap().len(), nuevo.len());
        assert_eq!(fs::read(ruta_con_sufijo(&exe, ".viejo")).unwrap(), b"MZ-viejo");

        let _ = fs::remove_dir_all(&carpeta);
    }
}
