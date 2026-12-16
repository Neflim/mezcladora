//! Cómo anda la PC: uso de CPU y RAM, la placa de video (NVIDIA) y los FPS del juego.

#[cfg(any(windows, chequeo_windows))]
mod fps;
#[cfg(any(windows, chequeo_windows))]
mod gpu;
#[cfg(any(windows, chequeo_windows))]
mod nvml;
#[cfg(any(windows, chequeo_windows))]
mod procesos;
#[cfg(not(any(windows, chequeo_windows)))]
mod prueba;
#[cfg(any(windows, chequeo_windows))]
mod windows;

use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::mpsc::{Receiver, RecvTimeoutError};
use std::time::Duration;

use serde::Serialize;
use tokio::sync::watch;

#[derive(Debug, Clone, Default, PartialEq, Serialize)]
pub struct Rendimiento {
    /// Uso de la CPU, de 0 a 100.
    pub cpu: f32,
    /// Modelo del procesador («AMD Ryzen 5 5600X», «Intel Core i5-12400F»).
    pub cpu_nombre: Option<String>,
    /// En MB.
    pub ram_usada: u64,
    pub ram_total: u64,
    /// `None` si no hay una placa NVIDIA.
    pub gpu: Option<Gpu>,
    /// Los FPS de la ventana que está adelante, si está dibujando algo.
    pub fps: Option<Fps>,
    pub fps_estado: EstadoFps,
    /// Las apps que más CPU y RAM están consumiendo.
    pub procesos: Vec<Proceso>,
}

/// Un programa (con todos sus subprocesos sumados) y cuánto CPU/RAM consume.
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Proceso {
    pub nombre: String,
    /// Porcentaje de CPU total (0 a 100).
    pub cpu: f32,
    /// Memoria RAM en MB.
    pub ram: u64,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Gpu {
    pub nombre: String,
    /// De 0 a 100.
    pub uso: u32,
    /// En grados (si el driver la informa).
    pub temperatura: Option<u32>,
    /// En MB.
    pub vram_usada: u64,
    pub vram_total: u64,
    /// En watts.
    pub potencia: Option<u32>,
    /// Del 0 al 100 %.
    pub ventilador: Option<u32>,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Fps {
    /// El juego o la app: «Cyberpunk 2077».
    pub app: String,
    pub valor: f32,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub enum EstadoFps {
    #[default]
    Preparando,
    Midiendo,
    /// Falta el permiso de Windows (se otorga desde el menú de la bandeja).
    SinPermiso,
    NoDisponible,
}

pub trait Fuente {
    /// Se llama una vez por segundo.
    fn leer(&mut self) -> Rendimiento;
    /// Avisa si hay celus mirando o no, para no juntar datos al pedo en reposo.
    fn activar(&mut self, _activo: bool) {}
}

/// Mide una vez por segundo mientras haya celus conectados.
pub fn correr(
    despertar: Receiver<()>,
    salida: watch::Sender<Arc<Rendimiento>>,
    clientes: Arc<AtomicUsize>,
) {
    let mut fuente = crear();
    let mut activo = false;
    fuente.activar(false);
    loop {
        if clientes.load(Ordering::Relaxed) == 0 {
            if activo {
                fuente.activar(false);
                activo = false;
            }
            match despertar.recv() {
                Ok(()) => continue,
                Err(_) => return,
            }
        }
        if !activo {
            fuente.activar(true);
            activo = true;
            // Un cuarto de segundo de base para que la primera lectura de CPU ya sea real.
            match despertar.recv_timeout(Duration::from_millis(250)) {
                Ok(()) | Err(RecvTimeoutError::Timeout) => {}
                Err(RecvTimeoutError::Disconnected) => return,
            }
            if clientes.load(Ordering::Relaxed) == 0 {
                continue;
            }
        }
        let medido = fuente.leer();
        if **salida.borrow() != medido {
            salida.send_replace(Arc::new(medido));
        }
        match despertar.recv_timeout(Duration::from_secs(1)) {
            Ok(()) | Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return,
        }
    }
}

#[cfg(any(windows, chequeo_windows))]
fn crear() -> Box<dyn Fuente> {
    Box::new(windows::Windows::new())
}

#[cfg(not(any(windows, chequeo_windows)))]
fn crear() -> Box<dyn Fuente> {
    Box::new(prueba::Prueba::new())
}

/// Uso de CPU entre dos lecturas de los tiempos del sistema (ocioso, núcleo, usuario).
/// El tiempo de núcleo ya incluye el ocioso.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn uso_cpu(antes: (u64, u64, u64), ahora: (u64, u64, u64)) -> f32 {
    let ocioso = ahora.0.saturating_sub(antes.0) as f64;
    let total = ahora.1.saturating_sub(antes.1) as f64 + ahora.2.saturating_sub(antes.2) as f64;
    if total <= 0.0 {
        return 0.0;
    }
    (((total - ocioso) / total * 100.0).clamp(0.0, 100.0) * 10.0).round() as f32 / 10.0
}

/// Limpia marcas y espacios sobrantes del nombre de la CPU que reporta Windows/CPUID.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn limpiar_nombre_cpu(crudo: &str) -> Option<String> {
    let sin_marcas = crudo
        .replace("(R)", "")
        .replace("(r)", "")
        .replace("(TM)", "")
        .replace("(tm)", "")
        .replace("(C)", "");
    let limpio = sin_marcas.split_whitespace().collect::<Vec<_>>().join(" ");
    (!limpio.is_empty()).then_some(limpio)
}

/// Se queda con la unión del top por CPU y el top por RAM para no mandar cientos de procesos.
#[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
pub fn seleccionar_top(lista: Vec<Proceso>, por_metrica: usize) -> Vec<Proceso> {
    let mut por_cpu: Vec<usize> = (0..lista.len()).collect();
    por_cpu.sort_by(|&a, &b| {
        lista[b]
            .cpu
            .total_cmp(&lista[a].cpu)
            .then_with(|| lista[b].ram.cmp(&lista[a].ram))
    });
    let mut por_ram: Vec<usize> = (0..lista.len()).collect();
    por_ram.sort_by(|&a, &b| {
        lista[b]
            .ram
            .cmp(&lista[a].ram)
            .then_with(|| lista[b].cpu.total_cmp(&lista[a].cpu))
    });
    let mut elegidos: Vec<usize> = Vec::new();
    for i in por_cpu.into_iter().take(por_metrica) {
        if (lista[i].cpu > 0.0 || lista[i].ram > 0) && !elegidos.contains(&i) {
            elegidos.push(i);
        }
    }
    for i in por_ram.into_iter().take(por_metrica) {
        if lista[i].ram > 0 && !elegidos.contains(&i) {
            elegidos.push(i);
        }
    }
    let mut salida: Vec<Proceso> = elegidos.into_iter().map(|i| lista[i].clone()).collect();
    salida.sort_by(|a, b| {
        b.cpu
            .total_cmp(&a.cpu)
            .then_with(|| b.ram.cmp(&a.ram))
            .then_with(|| a.nombre.cmp(&b.nombre))
    });
    salida
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn calcula_el_uso_de_cpu() {
        // 100 de núcleo (con 75 ociosos) + 100 de usuario: 125 de 200 trabajando.
        assert_eq!(uso_cpu((0, 0, 0), (75, 100, 100)), 62.5);
        assert_eq!(uso_cpu((10, 10, 10), (10, 10, 10)), 0.0);
    }

    #[test]
    fn se_manda_como_espera_el_celu() {
        let r = Rendimiento {
            cpu: 12.5,
            fps: Some(Fps {
                app: "Juego".into(),
                valor: 144.0,
            }),
            fps_estado: EstadoFps::SinPermiso,
            ..Default::default()
        };
        let json = serde_json::to_value(&r).unwrap();
        assert_eq!(json["fps_estado"], "sin_permiso");
        assert_eq!(json["fps"]["valor"], 144.0);
        assert!(json["cpu_nombre"].is_null());
        assert!(json["gpu"].is_null());
        assert_eq!(json["procesos"], serde_json::json!([]));
    }

    #[test]
    fn limpia_nombre_de_cpu() {
        assert_eq!(
            limpiar_nombre_cpu("12th Gen Intel(R) Core(TM) i5-12400F   "),
            Some("12th Gen Intel Core i5-12400F".into())
        );
        assert_eq!(
            limpiar_nombre_cpu("AMD Ryzen 5 5600X 6-Core Processor             "),
            Some("AMD Ryzen 5 5600X 6-Core Processor".into())
        );
        assert_eq!(limpiar_nombre_cpu("   "), None);
    }

    #[test]
    fn selecciona_top_cpu_y_ram_sin_duplicados() {
        let p = |nombre: &str, cpu, ram| Proceso {
            nombre: nombre.into(),
            cpu,
            ram,
        };
        let top = seleccionar_top(
            vec![
                p("Juego", 45.0, 3200),
                p("Chrome", 5.0, 2400),
                p("Compilador", 30.0, 200),
                p("Idle", 0.0, 10),
                p("Otro", 0.0, 0),
            ],
            2,
        );
        let nombres: Vec<_> = top.iter().map(|x| x.nombre.as_str()).collect();
        assert_eq!(nombres, ["Juego", "Compilador", "Chrome"]);
    }
}
