//! CPU y RAM con Windows, GPU con NVML y FPS con el rastreo de eventos.

use windows::Win32::Foundation::FILETIME;
use windows::Win32::System::SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX};
use windows::Win32::System::Threading::GetSystemTimes;

use super::fps::Medidor;
use super::nvml::Nvml;
use super::{Fuente, Rendimiento, uso_cpu};

pub struct Windows {
    cpu_antes: Option<(u64, u64, u64)>,
    nvml: Option<Nvml>,
    fps: Medidor,
}

impl Windows {
    pub fn new() -> Self {
        Self {
            cpu_antes: tiempos_cpu(),
            nvml: Nvml::cargar(),
            fps: Medidor::iniciar(),
        }
    }
}

fn numero(t: FILETIME) -> u64 {
    (t.dwHighDateTime as u64) << 32 | t.dwLowDateTime as u64
}

fn tiempos_cpu() -> Option<(u64, u64, u64)> {
    let (mut ocioso, mut nucleo, mut usuario) = (
        FILETIME::default(),
        FILETIME::default(),
        FILETIME::default(),
    );
    unsafe { GetSystemTimes(Some(&mut ocioso), Some(&mut nucleo), Some(&mut usuario)) }.ok()?;
    Some((numero(ocioso), numero(nucleo), numero(usuario)))
}

fn memoria() -> (u64, u64) {
    let mut estado = MEMORYSTATUSEX {
        dwLength: std::mem::size_of::<MEMORYSTATUSEX>() as u32,
        ..Default::default()
    };
    if unsafe { GlobalMemoryStatusEx(&mut estado) }.is_err() {
        return (0, 0);
    }
    let total = estado.ullTotalPhys / 1_048_576;
    (total.saturating_sub(estado.ullAvailPhys / 1_048_576), total)
}

impl Fuente for Windows {
    fn activar(&mut self, activo: bool) {
        self.fps.activar(activo);
        if activo {
            self.cpu_antes = tiempos_cpu();
        }
    }

    fn leer(&mut self) -> Rendimiento {
        let ahora = tiempos_cpu();
        let cpu = match (self.cpu_antes, ahora) {
            (Some(antes), Some(ahora)) => uso_cpu(antes, ahora),
            _ => 0.0,
        };
        self.cpu_antes = ahora;
        let (ram_usada, ram_total) = memoria();
        let (fps_estado, fps) = self.fps.leer();
        Rendimiento {
            cpu,
            ram_usada,
            ram_total,
            gpu: self.nvml.as_ref().map(Nvml::leer),
            fps,
            fps_estado,
        }
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    #[ignore = "necesita Windows: lo corre GitHub Actions"]
    fn lee_cpu_ram_y_fps() {
        let mut fuente = Windows::new();
        std::thread::sleep(std::time::Duration::from_millis(1500));
        let r = fuente.leer();
        assert!(r.ram_total > 0 && r.ram_usada <= r.ram_total, "{r:?}");
        assert!((0.0..=100.0).contains(&r.cpu), "{r:?}");
        // Las máquinas de GitHub corren como administrador: la medición de FPS tiene que arrancar.
        assert_eq!(r.fps_estado, super::super::EstadoFps::Midiendo, "{r:?}");
    }
}
