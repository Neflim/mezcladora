//! Procesos que más CPU y RAM consumen en Windows.
//!
//! Usa `NtQuerySystemInformation(SystemProcessInformation)` de `ntdll.dll`: lee todos los
//! procesos en una sola llamada, incluyendo los del sistema y juegos con anti-cheat, y devuelve
//! el «Private Working Set» (el mismo número de RAM que muestra el Administrador de tareas).

use std::collections::HashMap;
use std::ffi::c_void;

use windows::Win32::System::LibraryLoader::{GetProcAddress, LoadLibraryW};
use windows::core::{s, w};

use super::{Proceso, seleccionar_top};
use crate::audio::wasapi::nombre_de_proceso;

const SYSTEM_PROCESS_INFORMATION_CLASS: u32 = 5;
const STATUS_INFO_LENGTH_MISMATCH: i32 = 0xC000_0004_u32 as i32;
/// Tope de seguridad para el buffer de `NtQuerySystemInformation` (32 MiB).
const BUFFER_MAXIMO: usize = 32 * 1024 * 1024;
/// Cuántos procesos mandar por cada métrica (top 5 CPU ∪ top 5 RAM).
const POR_METRICA: usize = 5;

type FnNtQuerySystemInformation =
    unsafe extern "system" fn(u32, *mut c_void, u32, *mut u32) -> i32;

#[repr(C)]
#[allow(dead_code)]
struct UnicodeString {
    length: u16,
    maximum_length: u16,
    buffer: *const u16,
}

#[repr(C)]
#[allow(dead_code)]
struct SystemProcessInformation {
    next_entry_offset: u32,
    number_of_threads: u32,
    working_set_private_size: i64,
    hard_fault_count: u32,
    number_of_threads_high_watermark: u32,
    cycle_time: u64,
    create_time: i64,
    user_time: i64,
    kernel_time: i64,
    image_name: UnicodeString,
    base_priority: i32,
    unique_process_id: usize,
    inherited_from_unique_process_id: usize,
    handle_count: u32,
    session_id: u32,
    unique_process_key: usize,
    peak_virtual_size: usize,
    virtual_size: usize,
    page_fault_count: u32,
    peak_working_set_size: usize,
    working_set_size: usize,
}

struct MuestraProceso {
    pid: u32,
    creacion: i64,
    imagen: String,
    ticks_cpu: u64,
    ram_bytes: u64,
}

pub struct MedidorProcesos {
    consultar: Option<FnNtQuerySystemInformation>,
    /// Buffer reutilizado (alineado a 8 bytes) para evitar reservar memoria en cada lectura.
    buffer: Vec<u64>,
    /// Ticks de CPU acumulados de cada proceso `(pid, create_time)` en la lectura anterior.
    anteriores: HashMap<(u32, i64), u64>,
    /// Nombre presentable por archivo `.exe` en minúsculas.
    nombres: HashMap<String, String>,
}

impl MedidorProcesos {
    pub fn new() -> Self {
        let consultar = unsafe {
            LoadLibraryW(w!("ntdll.dll"))
                .ok()
                .and_then(|lib| GetProcAddress(lib, s!("NtQuerySystemInformation")))
                .map(|f| std::mem::transmute::<_, FnNtQuerySystemInformation>(f))
        };
        let mut medidor = Self {
            consultar,
            buffer: vec![0u64; 32 * 1024], // 256 KiB iniciales
            anteriores: HashMap::new(),
            nombres: HashMap::new(),
        };
        medidor.reiniciar();
        medidor
    }

    /// Toma una foto base para que la próxima lectura ya tenga delta real de CPU por proceso.
    pub fn reiniciar(&mut self) {
        self.anteriores.clear();
        for m in self.capturar() {
            self.anteriores.insert((m.pid, m.creacion), m.ticks_cpu);
        }
    }

    pub fn limpiar(&mut self) {
        self.anteriores.clear();
    }

    /// Lee los procesos actuales, los agrupa por app y devuelve el top de CPU y RAM.
    pub fn leer(&mut self, delta_cpu_sistema: u64) -> Vec<Proceso> {
        let muestras = self.capturar();
        if muestras.is_empty() {
            return Vec::new();
        }
        let mut nuevos_anteriores = HashMap::with_capacity(muestras.len());
        // Agrupados por ejecutable en minúsculas: (pid de muestra, nombre imagen, delta_ticks, ram_bytes).
        let mut grupos: HashMap<String, (u32, String, u64, u64)> = HashMap::new();

        for m in muestras {
            let clave_proc = (m.pid, m.creacion);
            let delta_ticks = self
                .anteriores
                .get(&clave_proc)
                .map_or(0, |&antes| m.ticks_cpu.saturating_sub(antes));
            nuevos_anteriores.insert(clave_proc, m.ticks_cpu);

            let clave = m.imagen.to_lowercase();
            let entrada = grupos.entry(clave).or_insert((m.pid, m.imagen, 0, 0));
            entrada.2 = entrada.2.saturating_add(delta_ticks);
            entrada.3 = entrada.3.saturating_add(m.ram_bytes);
        }
        self.anteriores = nuevos_anteriores;

        if self.nombres.len() > 256 {
            self.nombres.clear();
        }

        let total = delta_cpu_sistema as f64;
        let lista: Vec<Proceso> = grupos
            .into_iter()
            .map(|(clave, (pid, imagen, ticks, ram_bytes))| {
                let nombre = self
                    .nombres
                    .entry(clave)
                    .or_insert_with(|| {
                        nombre_de_proceso(pid).unwrap_or_else(|| nombre_limpio(&imagen))
                    })
                    .clone();
                let cpu = if total > 0.0 {
                    (((ticks as f64 / total) * 100.0).clamp(0.0, 100.0) * 10.0).round() as f32
                        / 10.0
                } else {
                    0.0
                };
                Proceso {
                    nombre,
                    cpu,
                    ram: ram_bytes / 1_048_576,
                }
            })
            .collect();

        seleccionar_top(lista, POR_METRICA)
    }

    fn capturar(&mut self) -> Vec<MuestraProceso> {
        let Some(consultar) = self.consultar else {
            return Vec::new();
        };
        let mut largo_devuelto = 0u32;
        loop {
            let capacidad_bytes = self.buffer.len() * std::mem::size_of::<u64>();
            let estado = unsafe {
                consultar(
                    SYSTEM_PROCESS_INFORMATION_CLASS,
                    self.buffer.as_mut_ptr() as *mut c_void,
                    capacidad_bytes as u32,
                    &mut largo_devuelto,
                )
            };
            if estado == STATUS_INFO_LENGTH_MISMATCH {
                let necesario = (largo_devuelto as usize)
                    .max(capacidad_bytes.saturating_mul(2))
                    .saturating_add(64 * 1024);
                if necesario > BUFFER_MAXIMO {
                    return Vec::new();
                }
                self.buffer.resize(necesario.div_ceil(8), 0);
                continue;
            }
            if estado < 0 {
                return Vec::new();
            }
            break;
        }

        let base = self.buffer.as_ptr() as *const u8;
        let capacidad = self.buffer.len() * std::mem::size_of::<u64>();
        let limite = if largo_devuelto == 0 {
            capacidad
        } else {
            capacidad.min(largo_devuelto as usize)
        };
        let tam_struct = std::mem::size_of::<SystemProcessInformation>();

        let mut salida = Vec::new();
        let mut offset = 0usize;
        loop {
            if offset.saturating_add(tam_struct) > limite {
                break;
            }
            let info = unsafe { &*(base.add(offset) as *const SystemProcessInformation) };
            let pid = info.unique_process_id as u32;
            if pid != 0 {
                let imagen = leer_nombre(&info.image_name);
                if !imagen.is_empty() {
                    let ticks_cpu =
                        (info.kernel_time.max(0) as u64).saturating_add(info.user_time.max(0) as u64);
                    let ram_bytes = if info.working_set_private_size > 0 {
                        info.working_set_private_size as u64
                    } else {
                        info.working_set_size as u64
                    };
                    salida.push(MuestraProceso {
                        pid,
                        creacion: info.create_time,
                        imagen,
                        ticks_cpu,
                        ram_bytes,
                    });
                }
            }
            if info.next_entry_offset == 0 {
                break;
            }
            let siguiente = offset.saturating_add(info.next_entry_offset as usize);
            if siguiente <= offset {
                break;
            }
            offset = siguiente;
        }
        salida
    }
}

fn leer_nombre(u: &UnicodeString) -> String {
    if u.buffer.is_null() || u.length < 2 || u.length % 2 != 0 {
        return String::new();
    }
    let largo = (u.length / 2) as usize;
    let slice = unsafe { std::slice::from_raw_parts(u.buffer, largo) };
    String::from_utf16_lossy(slice)
}

fn nombre_limpio(imagen: &str) -> String {
    let base = imagen
        .strip_suffix(".exe")
        .or_else(|| imagen.strip_suffix(".EXE"))
        .unwrap_or(imagen);
    let mut letras = base.chars();
    match letras.next() {
        Some(primera) => primera.to_uppercase().chain(letras).collect(),
        None => "Proceso".to_string(),
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn limpia_nombres_de_ejecutable() {
        assert_eq!(nombre_limpio("chrome.exe"), "Chrome");
        assert_eq!(nombre_limpio("System"), "System");
    }

    #[cfg(target_pointer_width = "64")]
    #[test]
    fn offsets_x64_de_system_process_information() {
        assert_eq!(std::mem::offset_of!(SystemProcessInformation, working_set_private_size), 0x08);
        assert_eq!(std::mem::offset_of!(SystemProcessInformation, user_time), 0x28);
        assert_eq!(std::mem::offset_of!(SystemProcessInformation, kernel_time), 0x30);
        assert_eq!(std::mem::offset_of!(SystemProcessInformation, image_name), 0x38);
        assert_eq!(std::mem::offset_of!(SystemProcessInformation, unique_process_id), 0x50);
        assert_eq!(std::mem::offset_of!(SystemProcessInformation, working_set_size), 0x90);
    }
}
