// Sin ventana de consola en Windows: el programa vive en la bandeja.
#![cfg_attr(windows, windows_subsystem = "windows")]

mod actualizar;
mod anuncio;
mod audio;
mod discord;
mod emparejar;
mod medios;
mod protocolo;
mod rendimiento;
mod servidor;

#[cfg(any(windows, chequeo_windows))]
mod bandeja;
#[cfg(any(windows, chequeo_windows))]
mod config;
#[cfg(any(windows, chequeo_windows))]
mod discord_ui;
#[cfg(any(windows, chequeo_windows))]
mod permisos;
#[cfg(any(windows, chequeo_windows))]
mod sistema;

use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, AtomicUsize};
use std::sync::{Arc, Mutex};

use anyhow::Context;
use tokio::sync::watch;

use crate::emparejar::Emparejados;
use crate::protocolo::{Estado, Niveles, PUERTO};
use crate::servidor::Servidor;

fn main() {
    if let Err(error) = arrancar() {
        mostrar_error(&format!("{error:#}"));
        std::process::exit(1);
    }
}

fn arrancar() -> anyhow::Result<()> {
    #[cfg(any(windows, chequeo_windows))]
    if let Some(codigo) = permisos::manejar_linea_de_comandos() {
        std::process::exit(codigo);
    }

    let recien_actualizada = std::env::args().any(|a| a == "--actualizada");

    #[cfg(any(windows, chequeo_windows))]
    if !sistema::instancia_unica(recien_actualizada) {
        sistema::mensaje("La Mezcladora ya está abierta: buscá su ícono al lado del reloj.");
        return Ok(());
    }

    #[cfg(any(windows, chequeo_windows))]
    actualizar::limpiar_restos(recien_actualizada);

    #[cfg(any(windows, chequeo_windows))]
    permisos::asegurar_si_es_admin();

    let carpeta = dirs::data_dir()
        .context("No se encontró la carpeta de datos")?
        .join("mezcladora");
    std::fs::create_dir_all(&carpeta).context("No se pudo crear la carpeta de datos")?;
    let pc = anuncio::nombre_pc();

    let escucha = abrir_puerto(recien_actualizada)?;
    escucha.set_nonblocking(true)?;

    let (estado_tx, estado_rx) = watch::channel(Arc::new(Estado::default()));
    let (niveles_tx, niveles_rx) = watch::channel(Arc::new(Niveles::default()));
    let iconos = Arc::new(Mutex::new(HashMap::new()));
    let clientes = Arc::new(AtomicUsize::new(0));
    let (comandos_tx, comandos_rx) = std::sync::mpsc::channel();

    let salidas = audio::Salidas {
        estado: estado_tx,
        niveles: niveles_tx,
        iconos: iconos.clone(),
        clientes: clientes.clone(),
    };
    std::thread::Builder::new()
        .name("audio".into())
        .spawn(move || {
            // El audio de Windows se usa siempre desde el mismo hilo que lo abrió.
            match crear_backend() {
                Ok(backend) => audio::correr(backend, comandos_rx, salidas),
                Err(error) => {
                    mostrar_error(&format!("No se pudo abrir el audio de la PC: {error:#}"));
                    std::process::exit(1);
                }
            }
        })?;

    let (discord_tx, discord_rx) = watch::channel(Arc::new(discord::EstadoDiscord::default()));
    let (hablando_tx, hablando_rx) = watch::channel(Arc::new(Vec::new()));
    let (comandos_discord_tx, comandos_discord_rx) = std::sync::mpsc::channel();
    let salidas_discord = discord::Salidas {
        estado: discord_tx,
        hablando: hablando_tx,
    };
    let carpeta_discord = carpeta.clone();
    let clientes_discord = clientes.clone();
    std::thread::Builder::new()
        .name("discord".into())
        .spawn(move || {
            discord::correr(
                carpeta_discord,
                comandos_discord_rx,
                salidas_discord,
                clientes_discord,
            )
        })?;

    let (medios_tx, medios_rx) = watch::channel(Arc::new(None));
    let (comandos_medios_tx, comandos_medios_rx) = std::sync::mpsc::channel();
    let clientes_medios = clientes.clone();
    std::thread::Builder::new()
        .name("medios".into())
        .spawn(move || medios::correr(comandos_medios_rx, medios_tx, clientes_medios))?;

    let (rendimiento_tx, rendimiento_rx) =
        watch::channel(Arc::new(rendimiento::Rendimiento::default()));
    let (despertar_rendimiento_tx, despertar_rendimiento_rx) = std::sync::mpsc::channel();
    let clientes_rendimiento = clientes.clone();
    std::thread::Builder::new()
        .name("rendimiento".into())
        .spawn(move || {
            rendimiento::correr(
                despertar_rendimiento_rx,
                rendimiento_tx,
                clientes_rendimiento,
            )
        })?;

    let emparejados = Arc::new(Mutex::new(Emparejados::cargar(&carpeta)));
    let (revocar_tx, revocar_rx) = watch::channel(0u64);
    let servidor = Arc::new(Servidor {
        pc: pc.clone(),
        estado: estado_rx,
        niveles: niveles_rx,
        iconos,
        comandos: comandos_tx,
        discord: discord_rx,
        hablando: hablando_rx,
        comandos_discord: comandos_discord_tx.clone(),
        medios: medios_rx,
        comandos_medios: comandos_medios_tx,
        rendimiento: rendimiento_rx,
        despertar_rendimiento: despertar_rendimiento_tx,
        clientes,
        emparejados: emparejados.clone(),
        revocar: revocar_rx,
        avisos: crear_avisos(),
        emparejando: AtomicBool::new(false),
    });

    let runtime = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()?;
    let escucha = {
        let _dentro = runtime.enter();
        tokio::net::TcpListener::from_std(escucha)?
    };
    runtime.spawn(servidor::correr(escucha, servidor));

    let _anuncio = anuncio::anunciar(&pc, PUERTO);

    #[cfg(any(windows, chequeo_windows))]
    {
        if config::cargar(&carpeta).iniciar_con_windows {
            // Se reescribe siempre por si el .exe cambió de lugar.
            sistema::iniciar_con_windows(true);
        }
        actualizar::iniciar_chequeo_en_segundo_plano();
        if recien_actualizada {
            std::thread::spawn(|| {
                sistema::mensaje(&format!(
                    "Mezcladora quedó actualizada a la versión {}.",
                    actualizar::VERSION_ACTUAL
                ));
            });
        }
        bandeja::correr(bandeja::Datos {
            emparejados,
            revocar: revocar_tx,
            comandos_discord: comandos_discord_tx,
            carpeta,
        });
        // «Salir» en la bandeja: se corta todo sin esperar a nadie.
        std::process::exit(0);
    }

    #[cfg(not(any(windows, chequeo_windows)))]
    {
        let ip = anuncio::ip_local().map_or_else(|| "sin red".to_string(), |ip| ip.to_string());
        let _ = (emparejados, comandos_discord_tx);
        let _revocar = revocar_tx;
        println!(
            "Mezcladora escuchando en {ip}:{PUERTO} ({pc}). Datos en {}",
            carpeta.display()
        );
        runtime.block_on(std::future::pending::<()>());
        Ok(())
    }
}

#[cfg(any(windows, chequeo_windows))]
fn crear_backend() -> anyhow::Result<Box<dyn audio::Backend>> {
    Ok(Box::new(audio::wasapi::Wasapi::new()?))
}

#[cfg(not(any(windows, chequeo_windows)))]
fn crear_backend() -> anyhow::Result<Box<dyn audio::Backend>> {
    Ok(Box::new(audio::prueba::Prueba::new()))
}

#[cfg(any(windows, chequeo_windows))]
fn crear_avisos() -> Box<dyn servidor::Avisos> {
    Box::new(sistema::AvisosWindows)
}

#[cfg(not(any(windows, chequeo_windows)))]
fn crear_avisos() -> Box<dyn servidor::Avisos> {
    struct Consola;
    impl servidor::Avisos for Consola {
        fn mostrar_codigo(&self, codigo: &str, celu: &str) {
            println!("{celu} quiere emparejarse. Código: {codigo}");
        }
        fn cerrar_codigo(&self) {}
    }
    Box::new(Consola)
}

fn abrir_puerto(esperar_cierre: bool) -> anyhow::Result<std::net::TcpListener> {
    let intentos = if esperar_cierre { 20 } else { 1 };
    let mut ultimo_error = None;
    for i in 0..intentos {
        match std::net::TcpListener::bind(("0.0.0.0", PUERTO)) {
            Ok(escucha) => return Ok(escucha),
            Err(e) => {
                ultimo_error = Some(e);
                if i + 1 < intentos {
                    std::thread::sleep(std::time::Duration::from_millis(150));
                }
            }
        }
    }
    Err(ultimo_error.unwrap()).with_context(|| {
        format!("No se pudo usar el puerto {PUERTO}. ¿Hay otro programa usándolo?")
    })
}

fn mostrar_error(texto: &str) {
    #[cfg(any(windows, chequeo_windows))]
    sistema::error(texto);
    #[cfg(not(any(windows, chequeo_windows)))]
    eprintln!("{texto}");
}
