//! Discord: el volumen de cada persona del canal de voz en el que estás.
//!
//! Habla con Discord de escritorio por su conexión local (RPC). Corre en un hilo
//! propio: se conecta cuando Discord está abierto, pide permiso la primera vez y
//! publica el estado del canal para los celus.

pub(crate) mod cuenta;
pub mod sesion;
mod tubo;

use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::mpsc::{Receiver, RecvTimeoutError};
use std::time::{Duration, Instant};

use serde_json::Value;
use tokio::sync::watch;

pub use sesion::{EstadoDiscord, Situacion};
use sesion::{Salida, Sesion};
use tubo::Tubo;

/// Lo que pide el celu.
pub enum ComandoDiscord {
    Volumen {
        id: String,
        valor: u32,
    },
    Silencio {
        id: String,
        valor: bool,
    },
    /// Cambiar tu propio estado de silencio o ensordecido.
    Yo {
        silencio: Option<bool>,
        ensordecido: Option<bool>,
    },
    /// Volver a intentar después de un error (por ejemplo, si se rechazó el cartel).
    Reintentar,
}

pub struct Salidas {
    pub estado: watch::Sender<Arc<EstadoDiscord>>,
    pub hablando: watch::Sender<Arc<Vec<String>>>,
}

impl Salidas {
    fn publicar(&self, estado: EstadoDiscord, hablando: Vec<String>) {
        if **self.estado.borrow() != estado {
            self.estado.send_replace(Arc::new(estado));
        }
        if **self.hablando.borrow() != hablando {
            self.hablando.send_replace(Arc::new(hablando));
        }
    }
}

/// Cómo terminó una sesión con Discord, para saber cuánto esperar antes de reintentar.
enum Fin {
    /// Discord se cerró: se reintenta enseguida (y si no está, se espera).
    Cerrado,
    /// La persona pidió reintentar.
    Reintentar,
    /// Discord cortó con un error (por ejemplo, un Client ID que no existe).
    Error(String),
    /// El servidor se está cerrando.
    Desconectado,
}

const ESPERA_SIN_DISCORD: Duration = Duration::from_secs(5);
const ESPERA_ERROR: Duration = Duration::from_secs(60);

/// El bucle del hilo de Discord. Termina cuando el servidor cierra el canal de comandos.
pub fn correr(
    carpeta: PathBuf,
    comandos: Receiver<ComandoDiscord>,
    salidas: Salidas,
    clientes: Arc<AtomicUsize>,
) {
    loop {
        let Some(config) = cuenta::Config::cargar(&carpeta) else {
            salidas.publicar(EstadoDiscord::con(Situacion::SinConfigurar, ""), Vec::new());
            if !esperar(&comandos, ESPERA_SIN_DISCORD) {
                return;
            }
            continue;
        };
        let Some(mut canal) = Tubo::conectar() else {
            let mensaje = "Abrí Discord de escritorio en la PC (el del navegador no sirve).";
            salidas.publicar(EstadoDiscord::con(Situacion::Cerrado, mensaje), Vec::new());
            if !esperar(&comandos, ESPERA_SIN_DISCORD) {
                return;
            }
            continue;
        };
        match sesion(&mut canal, &config, &carpeta, &comandos, &salidas, &clientes) {
            Fin::Cerrado => {
                if !esperar(&comandos, Duration::from_secs(1)) {
                    return;
                }
            }
            Fin::Reintentar => {}
            Fin::Error(mensaje) => {
                salidas.publicar(EstadoDiscord::con(Situacion::Error, &mensaje), Vec::new());
                if !esperar(&comandos, ESPERA_ERROR) {
                    return;
                }
            }
            Fin::Desconectado => return,
        }
    }
}

/// Espera, pero corta antes si el celu pide reintentar. Devuelve `false` si el canal se cerró.
fn esperar(comandos: &Receiver<ComandoDiscord>, tiempo: Duration) -> bool {
    let hasta = Instant::now() + tiempo;
    while let Some(falta) = hasta.checked_duration_since(Instant::now()) {
        match comandos.recv_timeout(falta) {
            Ok(ComandoDiscord::Reintentar) => return true,
            Ok(_) => {}
            Err(RecvTimeoutError::Timeout) => return true,
            Err(RecvTimeoutError::Disconnected) => return false,
        }
    }
    true
}

fn sesion(
    canal: &mut Tubo,
    config: &cuenta::Config,
    carpeta: &Path,
    comandos: &Receiver<ComandoDiscord>,
    salidas: &Salidas,
    clientes: &AtomicUsize,
) -> Fin {
    let mut s = Sesion::new(&config.client_id, cuenta::guardado(carpeta, config));
    if canal
        .enviar(&tubo::trama(tubo::SALUDO, &s.saludo()))
        .is_err()
    {
        return Fin::Cerrado;
    }
    salidas.publicar(s.estado(), s.hablando());
    let mut buffer = Vec::new();
    let mut comando_pendiente: Option<ComandoDiscord> = None;

    loop {
        match canal.leer_disponible(&mut buffer) {
            Ok(true) => {}
            Ok(false) | Err(_) => return Fin::Cerrado,
        }
        let mut hubo_cambios = false;
        loop {
            let trama = match tubo::sacar_trama(&mut buffer) {
                Ok(Some(t)) => t,
                Ok(None) => break,
                Err(()) => return Fin::Cerrado,
            };
            let (opcode, mensaje) = trama;
            let enviar =
                |canal: &mut Tubo, op: u32, v: &Value| canal.enviar(&tubo::trama(op, v)).is_ok();
            match opcode {
                tubo::TRAMA => {
                    hubo_cambios = true;
                    for salida in s.manejar(&mensaje) {
                        let ok = match salida {
                            Salida::Enviar(v) => enviar(canal, tubo::TRAMA, &v),
                            Salida::OlvidarToken => {
                                cuenta::olvidar(carpeta);
                                true
                            }
                            Salida::Canjear(codigo) => {
                                match cuenta::canjear(carpeta, config, &codigo) {
                                    Ok(token) => match s.autenticar(&token) {
                                        Salida::Enviar(v) => enviar(canal, tubo::TRAMA, &v),
                                        _ => true,
                                    },
                                    Err(e) => {
                                        s.fallar(&format!(
                                            "No se pudo completar la autorización: {e}."
                                        ));
                                        true
                                    }
                                }
                            }
                        };
                        if !ok {
                            return Fin::Cerrado;
                        }
                    }
                }
                tubo::PING => {
                    if !enviar(canal, tubo::PONG, &mensaje) {
                        return Fin::Cerrado;
                    }
                }
                tubo::CIERRE => {
                    let motivo = mensaje["message"].as_str().unwrap_or("sin detalle");
                    return Fin::Error(format!(
                        "Discord cortó la conexión ({motivo}). Revisá el Client ID desde el ícono de la Mezcladora («Conectar con Discord»)."
                    ));
                }
                _ => {}
            }
        }

        while let Some(comando) = comando_pendiente.take().or_else(|| comandos.try_recv().ok()) {
            let pedido = match comando {
                ComandoDiscord::Volumen { id, valor } => s.volumen(&id, valor),
                ComandoDiscord::Silencio { id, valor } => s.silencio(&id, valor),
                ComandoDiscord::Yo {
                    silencio,
                    ensordecido,
                } => s.mi_voz(silencio, ensordecido),
                ComandoDiscord::Reintentar => return Fin::Reintentar,
            };
            if let Some(v) = pedido
                && canal.enviar(&tubo::trama(tubo::TRAMA, &v)).is_err()
            {
                return Fin::Cerrado;
            }
        }

        if hubo_cambios {
            salidas.publicar(s.estado(), s.hablando());
        }

        let pausa = if clientes.load(Ordering::Relaxed) == 0 {
            Duration::from_millis(250)
        } else if s.en_canal() {
            Duration::from_millis(25)
        } else {
            Duration::from_millis(100)
        };
        match comandos.recv_timeout(pausa) {
            Ok(comando) => comando_pendiente = Some(comando),
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return Fin::Desconectado,
        }
    }
}
