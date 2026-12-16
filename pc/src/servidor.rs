//! Atiende a los celus por TCP: los empareja y después les manda el estado y
//! los niveles, y pasa sus cambios al hilo de audio.

use std::collections::{HashMap, HashSet};
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::mpsc::Sender;
use std::sync::{Arc, Mutex};
use std::time::Duration;

use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader};
use tokio::net::tcp::{OwnedReadHalf, OwnedWriteHalf};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{Semaphore, watch};
use tokio::time::{Instant, timeout, timeout_at};

use crate::audio::{Cambio, Comando};
use crate::discord::{ComandoDiscord, EstadoDiscord};
use crate::emparejar::{Emparejados, INTENTOS, codigo_nuevo, limpiar_nombre};
use crate::medios::{AccionMedios, InfoMedios};
use crate::protocolo::{self, DeLaPc, DelCelu, Estado, Niveles};
use crate::rendimiento::Rendimiento;

/// Cómo muestra la PC el código de emparejamiento. En Windows es un cartel.
pub trait Avisos: Send + Sync {
    fn mostrar_codigo(&self, codigo: &str, celu: &str);
    fn cerrar_codigo(&self);
}

pub struct Servidor {
    pub pc: String,
    pub estado: watch::Receiver<Arc<Estado>>,
    pub niveles: watch::Receiver<Arc<Niveles>>,
    pub iconos: Arc<Mutex<HashMap<String, Arc<str>>>>,
    pub comandos: Sender<Comando>,
    pub discord: watch::Receiver<Arc<EstadoDiscord>>,
    pub hablando: watch::Receiver<Arc<Vec<String>>>,
    pub comandos_discord: Sender<ComandoDiscord>,
    pub medios: watch::Receiver<Arc<Option<InfoMedios>>>,
    pub comandos_medios: Sender<AccionMedios>,
    pub rendimiento: watch::Receiver<Arc<Rendimiento>>,
    pub despertar_rendimiento: Sender<()>,
    pub clientes: Arc<AtomicUsize>,
    pub emparejados: Arc<Mutex<Emparejados>>,
    pub revocar: watch::Receiver<u64>,
    pub avisos: Box<dyn Avisos>,
    /// Solo un celu a la vez puede estar emparejándose.
    pub emparejando: AtomicBool,
}

const LARGO_MAXIMO: u64 = 16 * 1024;
const MAX_CONEXIONES: usize = 32;
const ESPERA_HOLA: Duration = Duration::from_secs(10);
const DURACION_CODIGO: Duration = Duration::from_secs(120);
const ESPERA_ESCRIBIR: Duration = Duration::from_secs(5);

pub async fn correr(escucha: TcpListener, servidor: Arc<Servidor>) {
    let limite = Arc::new(Semaphore::new(MAX_CONEXIONES));
    loop {
        match escucha.accept().await {
            Ok((conexion, _)) => {
                let Ok(permiso) = limite.clone().try_acquire_owned() else {
                    continue;
                };
                let _ = conexion.set_nodelay(true);
                let servidor = servidor.clone();
                tokio::spawn(async move {
                    let _permiso = permiso;
                    atender(conexion, servidor).await;
                });
            }
            // Por ejemplo, sin descriptores libres: se espera un poco y se sigue.
            Err(_) => tokio::time::sleep(Duration::from_millis(200)).await,
        }
    }
}

async fn atender(conexion: TcpStream, s: Arc<Servidor>) {
    let (lectura, mut escritura) = conexion.into_split();
    let mut lector = BufReader::new(lectura);

    let Ok(Some(linea)) = timeout(ESPERA_HOLA, leer_linea(&mut lector)).await else {
        return;
    };
    let Some(DelCelu::Hola {
        equipo,
        nombre,
        token,
    }) = protocolo::leer(&linea)
    else {
        return;
    };
    if equipo.is_empty() || equipo.len() > 100 {
        return;
    }
    let ya_emparejado = token.as_deref().is_some_and(|t| {
        s.emparejados
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .valido(&equipo, t)
    });
    if !ya_emparejado
        && !emparejar(
            &mut lector,
            &mut escritura,
            &s,
            &equipo,
            &limpiar_nombre(&nombre),
        )
        .await
    {
        return;
    }
    sesion(lector, escritura, s).await;
}

/// Lee una línea completa. `None` si se cortó la conexión o la línea es demasiado larga.
async fn leer_linea(lector: &mut BufReader<OwnedReadHalf>) -> Option<String> {
    let mut linea = String::new();
    let leidos = (&mut *lector)
        .take(LARGO_MAXIMO)
        .read_line(&mut linea)
        .await
        .ok()?;
    (leidos > 0 && linea.ends_with('\n')).then_some(linea)
}

async fn enviar(escritura: &mut OwnedWriteHalf, mensaje: DeLaPc<'_>) -> bool {
    let linea = mensaje.linea();
    matches!(
        timeout(ESPERA_ESCRIBIR, escritura.write_all(linea.as_bytes())).await,
        Ok(Ok(()))
    )
}

/// Mientras exista, este celu tiene el turno para emparejarse y el cartel está abierto.
struct Turno<'a>(&'a Servidor);

impl Drop for Turno<'_> {
    fn drop(&mut self) {
        self.0.avisos.cerrar_codigo();
        self.0.emparejando.store(false, Ordering::SeqCst);
    }
}

async fn emparejar(
    lector: &mut BufReader<OwnedReadHalf>,
    escritura: &mut OwnedWriteHalf,
    s: &Servidor,
    equipo: &str,
    nombre: &str,
) -> bool {
    if s.emparejando.swap(true, Ordering::SeqCst) {
        let motivo = "Otro celu se está emparejando con esta PC. Probá de nuevo en un rato.";
        enviar(escritura, DeLaPc::Rechazado { motivo }).await;
        return false;
    }
    let _turno = Turno(s);
    let codigo = codigo_nuevo();
    s.avisos.mostrar_codigo(&codigo, nombre);
    if !enviar(escritura, DeLaPc::PedirCodigo { pc: &s.pc }).await {
        return false;
    }

    let vence = Instant::now() + DURACION_CODIGO;
    let mut errores = 0;
    loop {
        let linea = match timeout_at(vence, leer_linea(lector)).await {
            Ok(Some(linea)) => linea,
            Ok(None) => return false,
            Err(_) => {
                let motivo =
                    "Se venció el código. Volvé a conectar para que la PC muestre uno nuevo.";
                enviar(escritura, DeLaPc::Rechazado { motivo }).await;
                return false;
            }
        };
        let Some(DelCelu::Codigo { codigo: escrito }) = protocolo::leer(&linea) else {
            continue;
        };
        if escrito.trim() == codigo {
            let guardado = s
                .emparejados
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .agregar(equipo, nombre);
            return match guardado {
                Ok(token) => enviar(escritura, DeLaPc::Emparejado { token: &token }).await,
                Err(_) => {
                    let motivo = "La PC no pudo guardar el emparejamiento.";
                    enviar(escritura, DeLaPc::Rechazado { motivo }).await;
                    false
                }
            };
        }
        errores += 1;
        if errores >= INTENTOS {
            let motivo = "Código incorrecto. Volvé a conectar para que la PC muestre uno nuevo.";
            enviar(escritura, DeLaPc::Rechazado { motivo }).await;
            return false;
        }
        if !enviar(
            escritura,
            DeLaPc::CodigoIncorrecto {
                quedan: INTENTOS - errores,
            },
        )
        .await
        {
            return false;
        }
    }
}

/// Cuenta al celu como conectado mientras dura la sesión.
struct Contado(Arc<AtomicUsize>);

impl Drop for Contado {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::SeqCst);
    }
}

async fn sesion(lector: BufReader<OwnedReadHalf>, mut escritura: OwnedWriteHalf, s: Arc<Servidor>) {
    s.clientes.fetch_add(1, Ordering::SeqCst);
    let _contado = Contado(s.clientes.clone());
    let _ = s.comandos.send(Comando::Despertar);
    let _ = s.comandos_medios.send(AccionMedios::Despertar);
    let _ = s.despertar_rendimiento.send(());

    // Leer va aparte: así no se pierde media línea cuando hay que mandar algo.
    let mut leyendo = tokio::spawn(leer_comandos(
        lector,
        s.comandos.clone(),
        s.comandos_discord.clone(),
        s.comandos_medios.clone(),
    ));
    let mut estado = s.estado.clone();
    let mut niveles = s.niveles.clone();
    let mut discord = s.discord.clone();
    let mut hablando = s.hablando.clone();
    let mut medios = s.medios.clone();
    let mut rendimiento = s.rendimiento.clone();
    let mut revocar = s.revocar.clone();
    estado.mark_changed();
    discord.mark_changed();
    if !hablando.borrow().is_empty() {
        hablando.mark_changed();
    }
    medios.mark_changed();
    if rendimiento.borrow().ram_total > 0 {
        rendimiento.mark_changed();
    }
    let mut iconos_enviados: HashSet<String> = HashSet::new();

    'sesion: loop {
        tokio::select! {
            _ = &mut leyendo => break,
            cambio = revocar.changed() => {
                if cambio.is_ok() {
                    let motivo = "Este celu fue olvidado desde la PC. Volvé a emparejarlo.";
                    let _ = enviar(&mut escritura, DeLaPc::Rechazado { motivo }).await;
                }
                break;
            }
            cambio = estado.changed() => {
                if cambio.is_err() {
                    break;
                }
                let actual = estado.borrow_and_update().clone();
                if !enviar(&mut escritura, DeLaPc::Estado { pc: &s.pc, estado: &actual }).await {
                    break;
                }
                let nuevos: Vec<(String, Arc<str>)> = {
                    let iconos = s.iconos.lock().unwrap_or_else(|e| e.into_inner());
                    actual
                        .apps
                        .iter()
                        .filter(|a| !iconos_enviados.contains(&a.id))
                        .filter_map(|a| iconos.get(&a.id).map(|png| (a.id.clone(), png.clone())))
                        .collect()
                };
                for (id, png) in nuevos {
                    if !enviar(&mut escritura, DeLaPc::Icono { id: &id, png: &png }).await {
                        break 'sesion;
                    }
                    iconos_enviados.insert(id);
                }
            }
            cambio = niveles.changed() => {
                if cambio.is_err() {
                    break;
                }
                let actual = niveles.borrow_and_update().clone();
                if !enviar(&mut escritura, DeLaPc::Niveles(&actual)).await {
                    break;
                }
            }
            cambio = discord.changed() => {
                if cambio.is_err() {
                    break;
                }
                let actual = discord.borrow_and_update().clone();
                if !enviar(&mut escritura, DeLaPc::Discord(&actual)).await {
                    break;
                }
            }
            cambio = hablando.changed() => {
                if cambio.is_err() {
                    break;
                }
                let actual = hablando.borrow_and_update().clone();
                if !enviar(&mut escritura, DeLaPc::Hablando { ids: &actual }).await {
                    break;
                }
            }
            cambio = medios.changed() => {
                if cambio.is_err() {
                    break;
                }
                let actual = medios.borrow_and_update().clone();
                if !enviar(&mut escritura, DeLaPc::Medios { info: actual.as_ref().as_ref() }).await {
                    break;
                }
            }
            cambio = rendimiento.changed() => {
                if cambio.is_err() {
                    break;
                }
                let actual = rendimiento.borrow_and_update().clone();
                if !enviar(&mut escritura, DeLaPc::Rendimiento(&actual)).await {
                    break;
                }
            }
        }
    }
    leyendo.abort();
}

async fn leer_comandos(
    mut lector: BufReader<OwnedReadHalf>,
    comandos: Sender<Comando>,
    comandos_discord: Sender<ComandoDiscord>,
    comandos_medios: Sender<AccionMedios>,
) {
    while let Some(linea) = leer_linea(&mut lector).await {
        let enviado = match protocolo::leer(&linea) {
            Some(DelCelu::Volumen { id, valor }) => comandos
                .send(Comando::Cambiar {
                    id,
                    cambio: Cambio::Volumen(valor),
                })
                .is_ok(),
            Some(DelCelu::Silencio { id, valor }) => comandos
                .send(Comando::Cambiar {
                    id,
                    cambio: Cambio::Silencio(valor),
                })
                .is_ok(),
            Some(DelCelu::DiscordVolumen { id, valor }) => comandos_discord
                .send(ComandoDiscord::Volumen {
                    id,
                    valor: valor.round() as u32,
                })
                .is_ok(),
            Some(DelCelu::DiscordSilencio { id, valor }) => comandos_discord
                .send(ComandoDiscord::Silencio { id, valor })
                .is_ok(),
            Some(DelCelu::DiscordYo {
                silencio,
                ensordecido,
            }) => comandos_discord
                .send(ComandoDiscord::Yo {
                    silencio,
                    ensordecido,
                })
                .is_ok(),
            Some(DelCelu::DiscordReintentar) => {
                comandos_discord.send(ComandoDiscord::Reintentar).is_ok()
            }
            Some(DelCelu::Salida { id }) => comandos.send(Comando::ElegirSalida { id }).is_ok(),
            Some(DelCelu::Entrada { id }) => comandos.send(Comando::ElegirEntrada { id }).is_ok(),
            Some(DelCelu::Medios { accion }) => match AccionMedios::desde(&accion) {
                Some(a) => comandos_medios.send(a).is_ok(),
                None => true,
            },
            Some(DelCelu::MediosFuente { id }) => {
                comandos_medios.send(AccionMedios::ElegirFuente(id)).is_ok()
            }
            _ => true,
        };
        if !enviado {
            return;
        }
    }
}
