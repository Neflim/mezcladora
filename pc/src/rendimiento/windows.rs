//! CPU y RAM con Windows, GPU con NVML y FPS con el rastreo de eventos.

use windows::Win32::Foundation::FILETIME;
use windows::Win32::System::Registry::{HKEY_LOCAL_MACHINE, RRF_RT_REG_SZ, RegGetValueW};
use windows::Win32::System::SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX};
use windows::Win32::System::Threading::GetSystemTimes;
use windows::core::w;

use super::fps::Medidor;
use super::gpu::GpuWindows;
use super::nvml::Nvml;
use super::procesos::MedidorProcesos;
use super::{Fuente, Gpu, Rendimiento, limpiar_nombre_cpu, uso_cpu};

enum LectorGpu {
    Nvidia(Nvml),
    Generica(GpuWindows),
}

impl LectorGpu {
    fn cargar() -> Option<Self> {
        Nvml::cargar()
            .map(Self::Nvidia)
            .or_else(|| GpuWindows::cargar().map(Self::Generica))
    }

    fn reiniciar(&self) {
        if let Self::Generica(g) = self {
            g.reiniciar();
        }
    }

    fn leer(&mut self) -> Gpu {
        match self {
            Self::Nvidia(n) => n.leer(),
            Self::Generica(g) => g.leer(),
        }
    }
}

pub struct Windows {
    cpu_antes: Option<(u64, u64, u64)>,
    cpu_nombre: Option<String>,
    gpu: Option<LectorGpu>,
    fps: Medidor,
    procesos: MedidorProcesos,
}

impl Windows {
    pub fn new() -> Self {
        Self {
            cpu_antes: tiempos_cpu(),
            cpu_nombre: leer_nombre_cpu(),
            gpu: LectorGpu::cargar(),
            fps: Medidor::iniciar(),
            procesos: MedidorProcesos::new(),
        }
    }
}

fn leer_nombre_cpu() -> Option<String> {
    leer_nombre_cpu_registro().or_else(leer_nombre_cpu_cpuid)
}

fn leer_nombre_cpu_registro() -> Option<String> {
    let mut buffer = [0u16; 256];
    let mut bytes = (buffer.len() * std::mem::size_of::<u16>()) as u32;
    let res = unsafe {
        RegGetValueW(
            HKEY_LOCAL_MACHINE,
            w!("HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0"),
            w!("ProcessorNameString"),
            RRF_RT_REG_SZ,
            None,
            Some(buffer.as_mut_ptr() as *mut _),
            Some(&mut bytes),
        )
    };
    if res.is_err() || bytes < 2 {
        return None;
    }
    let largo = (bytes as usize / 2).min(buffer.len());
    let texto = String::from_utf16_lossy(&buffer[..largo]);
    limpiar_nombre_cpu(texto.trim_end_matches('\0'))
}

#[cfg(target_arch = "x86_64")]
fn leer_nombre_cpu_cpuid() -> Option<String> {
    use std::arch::x86_64::__cpuid;

    let max_ext = __cpuid(0x8000_0000).eax;
    if max_ext < 0x8000_0004 {
        return None;
    }
    let mut bytes = [0u8; 48];
    for (i, leaf) in [0x8000_0002u32, 0x8000_0003, 0x8000_0004]
        .into_iter()
        .enumerate()
    {
        let r = __cpuid(leaf);
        let base = i * 16;
        bytes[base..base + 4].copy_from_slice(&r.eax.to_le_bytes());
        bytes[base + 4..base + 8].copy_from_slice(&r.ebx.to_le_bytes());
        bytes[base + 8..base + 12].copy_from_slice(&r.ecx.to_le_bytes());
        bytes[base + 12..base + 16].copy_from_slice(&r.edx.to_le_bytes());
    }
    let fin = bytes.iter().position(|&b| b == 0).unwrap_or(bytes.len());
    let texto = String::from_utf8_lossy(&bytes[..fin]);
    limpiar_nombre_cpu(&texto)
}

#[cfg(not(target_arch = "x86_64"))]
fn leer_nombre_cpu_cpuid() -> Option<String> {
    None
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
            self.procesos.reiniciar();
            if let Some(gpu) = &self.gpu {
                gpu.reiniciar();
            }
        } else {
            self.procesos.limpiar();
        }
    }

    fn leer(&mut self) -> Rendimiento {
        let ahora = tiempos_cpu();
        let (cpu, delta_total) = match (self.cpu_antes, ahora) {
            (Some(antes), Some(ahora)) => {
                let total = ahora
                    .1
                    .saturating_sub(antes.1)
                    .saturating_add(ahora.2.saturating_sub(antes.2));
                (uso_cpu(antes, ahora), total)
            }
            _ => (0.0, 0),
        };
        self.cpu_antes = ahora;
        let (ram_usada, ram_total) = memoria();
        let (fps_estado, fps) = self.fps.leer();
        let procesos = self.procesos.leer(delta_total);
        Rendimiento {
            cpu,
            cpu_nombre: self.cpu_nombre.clone(),
            ram_usada,
            ram_total,
            gpu: self.gpu.as_mut().map(LectorGpu::leer),
            fps,
            fps_estado,
            procesos,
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
        assert!(
            r.cpu_nombre.as_deref().is_some_and(|n| !n.is_empty()),
            "tiene que leer el nombre de la CPU: {r:?}"
        );
        // Las máquinas de GitHub corren como administrador: la medición de FPS tiene que arrancar.
        assert_eq!(r.fps_estado, super::super::EstadoFps::Midiendo, "{r:?}");
        assert!(!r.procesos.is_empty(), "tiene que detectar procesos: {r:?}");
        assert!(
            r.procesos
                .iter()
                .all(|p| !p.nombre.is_empty() && (0.0..=100.0).contains(&p.cpu) && p.ram <= r.ram_total),
            "{:?}",
            r.procesos
        );
    }
}
