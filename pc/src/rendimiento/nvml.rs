//! La placa de video NVIDIA, con la librería que viene con el driver (nvml.dll).
//! Si no hay una NVIDIA, no se carga y listo.

use std::ffi::c_void;

use windows::Win32::System::LibraryLoader::{GetProcAddress, LoadLibraryW};
use windows::core::{s, w};

use super::Gpu;

#[repr(C)]
#[derive(Default)]
struct Utilizacion {
    gpu: u32,
    memoria: u32,
}

#[repr(C)]
#[derive(Default)]
struct Memoria {
    total: u64,
    libre: u64,
    usada: u64,
}

type Dispositivo = *mut c_void;
type FnIniciar = unsafe extern "C" fn() -> i32;
type FnDispositivo = unsafe extern "C" fn(u32, *mut Dispositivo) -> i32;
type FnNombre = unsafe extern "C" fn(Dispositivo, *mut u8, u32) -> i32;
type FnTemperatura = unsafe extern "C" fn(Dispositivo, u32, *mut u32) -> i32;
type FnUso = unsafe extern "C" fn(Dispositivo, *mut Utilizacion) -> i32;
type FnMemoria = unsafe extern "C" fn(Dispositivo, *mut Memoria) -> i32;
type FnNumero = unsafe extern "C" fn(Dispositivo, *mut u32) -> i32;

const OK: i32 = 0;
const SENSOR_GPU: u32 = 0;

pub struct Nvml {
    dispositivo: Dispositivo,
    nombre: String,
    temperatura: FnTemperatura,
    uso: FnUso,
    memoria: FnMemoria,
    potencia: Option<FnNumero>,
    ventilador: Option<FnNumero>,
    cerrar: Option<FnIniciar>,
}

impl Drop for Nvml {
    fn drop(&mut self) {
        if let Some(cerrar) = self.cerrar {
            unsafe {
                let _ = cerrar();
            }
        }
    }
}

impl Nvml {
    pub fn cargar() -> Option<Self> {
        unsafe {
            let libreria = LoadLibraryW(w!("nvml.dll"))
                .or_else(|_| {
                    LoadLibraryW(w!(r"C:\Program Files\NVIDIA Corporation\NVSMI\nvml.dll"))
                })
                .ok()?;
            // Cada función se busca por nombre; las que no estén se toman como que faltan.
            macro_rules! funcion {
                ($nombre:literal, $tipo:ty) => {
                    GetProcAddress(libreria, s!($nombre))
                        .map(|f| std::mem::transmute::<_, $tipo>(f))
                };
            }
            let iniciar = funcion!("nvmlInit_v2", FnIniciar)?;
            let cerrar = funcion!("nvmlShutdown", FnIniciar);
            let por_indice = funcion!("nvmlDeviceGetHandleByIndex_v2", FnDispositivo)?;
            let nombre = funcion!("nvmlDeviceGetName", FnNombre)?;
            let temperatura = funcion!("nvmlDeviceGetTemperature", FnTemperatura)?;
            let uso = funcion!("nvmlDeviceGetUtilizationRates", FnUso)?;
            let memoria = funcion!("nvmlDeviceGetMemoryInfo", FnMemoria)?;
            if iniciar() != OK {
                return None;
            }
            let mut dispositivo: Dispositivo = std::ptr::null_mut();
            if por_indice(0, &mut dispositivo) != OK || dispositivo.is_null() {
                if let Some(f) = cerrar {
                    let _ = f();
                }
                return None;
            }
            let mut texto = [0u8; 96];
            let nombre = if nombre(dispositivo, texto.as_mut_ptr(), texto.len() as u32) == OK {
                let fin = texto.iter().position(|&b| b == 0).unwrap_or(texto.len());
                String::from_utf8_lossy(&texto[..fin]).trim().to_string()
            } else {
                "Placa NVIDIA".to_string()
            };
            Some(Self {
                dispositivo,
                nombre,
                temperatura,
                uso,
                memoria,
                potencia: funcion!("nvmlDeviceGetPowerUsage", FnNumero),
                ventilador: funcion!("nvmlDeviceGetFanSpeed", FnNumero),
                cerrar,
            })
        }
    }

    pub fn leer(&self) -> Gpu {
        unsafe {
            let mut temperatura = 0u32;
            let tiene_temp = (self.temperatura)(self.dispositivo, SENSOR_GPU, &mut temperatura) == OK;
            let mut uso = Utilizacion::default();
            let _ = (self.uso)(self.dispositivo, &mut uso);
            let mut memoria = Memoria::default();
            let _ = (self.memoria)(self.dispositivo, &mut memoria);
            let numero = |f: Option<FnNumero>| {
                let f = f?;
                let mut valor = 0u32;
                (f(self.dispositivo, &mut valor) == OK).then_some(valor)
            };
            Gpu {
                nombre: self.nombre.clone(),
                uso: uso.gpu.min(100),
                temperatura: tiene_temp.then_some(temperatura),
                vram_usada: memoria.usada / 1_048_576,
                vram_total: memoria.total / 1_048_576,
                // NVML da milliwatts.
                potencia: numero(self.potencia).map(|mw| (mw + 500) / 1000),
                ventilador: numero(self.ventilador).map(|v| v.min(100)),
            }
        }
    }
}
