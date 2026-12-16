//! Placas de video AMD, Intel o cualquier GPU DirectX en Windows (cuando no hay NVIDIA/NVML).
//!
//! - Nombre, fabricante, LUID y VRAM total: DXGI (`dxgi.dll`).
//! - Uso (%) por motor y VRAM usada en todo el sistema: PDH (`pdh.dll`), los mismos contadores
//!   que usa el Administrador de tareas (con rutas en inglés para andar en cualquier idioma).
//! - Temperatura opcional en placas AMD: `atiadlxx.dll` (ADL2 OverdriveN), si el driver la expone.

use std::collections::HashMap;
use std::ffi::c_void;
use std::sync::OnceLock;

use windows::Win32::System::LibraryLoader::{GetProcAddress, LoadLibraryW};
use windows::core::{GUID, PCWSTR, s, w};

use super::Gpu;

const VENDOR_AMD: u32 = 0x1002;
const DXGI_ADAPTER_FLAG_SOFTWARE: u32 = 2;
const IID_IDXGIFACTORY1: GUID = GUID::from_u128(0x770aae78_f26f_4dba_a829_253c83d1b387);

const PDH_FMT_DOUBLE: u32 = 0x0000_0200;
const PDH_FMT_LARGE: u32 = 0x0000_0400;
const PDH_MORE_DATA: u32 = 0x8000_07D2;
const PDH_CSTATUS_VALID_DATA: u32 = 0x0000_0000;
const PDH_CSTATUS_NEW_DATA: u32 = 0x0000_0001;
const PDH_BUFFER_MAXIMO: usize = 8 * 1024 * 1024;

#[repr(C)]
#[derive(Clone, Copy, Default)]
struct Luid {
    low_part: u32,
    high_part: i32,
}

#[repr(C)]
#[allow(dead_code)]
struct DxgiAdapterDesc1 {
    description: [u16; 128],
    vendor_id: u32,
    device_id: u32,
    sub_sys_id: u32,
    revision: u32,
    dedicated_video_memory: usize,
    dedicated_system_memory: usize,
    shared_system_memory: usize,
    adapter_luid: Luid,
    flags: u32,
}

/// Puntero COM liviano que libera (`IUnknown::Release`, índice 2 de la vtable) al salir de ámbito.
struct ComPtr(*mut c_void);

impl Drop for ComPtr {
    fn drop(&mut self) {
        if !self.0.is_null() {
            unsafe {
                let vtbl = *(self.0 as *const *const *const c_void);
                let release: unsafe extern "system" fn(*mut c_void) -> u32 =
                    std::mem::transmute(*vtbl.add(2));
                release(self.0);
            }
        }
    }
}

struct InfoAdaptador {
    nombre: String,
    vendor_id: u32,
    luid_clave: String,
    vram_total_mb: u64,
    usa_dedicada: bool,
}

fn detectar_adaptador() -> Option<InfoAdaptador> {
    type FnCreateFactory1 = unsafe extern "system" fn(*const GUID, *mut *mut c_void) -> i32;
    type FnEnumAdapters1 = unsafe extern "system" fn(*mut c_void, u32, *mut *mut c_void) -> i32;
    type FnGetDesc1 = unsafe extern "system" fn(*mut c_void, *mut DxgiAdapterDesc1) -> i32;

    unsafe {
        let dxgi = LoadLibraryW(w!("dxgi.dll")).ok()?;
        let crear: FnCreateFactory1 =
            std::mem::transmute(GetProcAddress(dxgi, s!("CreateDXGIFactory1"))?);
        let mut fabrica_ptr: *mut c_void = std::ptr::null_mut();
        if crear(&IID_IDXGIFACTORY1, &mut fabrica_ptr) < 0 || fabrica_ptr.is_null() {
            return None;
        }
        let fabrica = ComPtr(fabrica_ptr);
        let fabrica_vtbl = *(fabrica.0 as *const *const *const c_void);
        let enum_adapters1: FnEnumAdapters1 = std::mem::transmute(*fabrica_vtbl.add(12));

        let mut mejor: Option<(usize, usize, InfoAdaptador)> = None;
        for indice in 0..16u32 {
            let mut adaptador_ptr: *mut c_void = std::ptr::null_mut();
            if enum_adapters1(fabrica.0, indice, &mut adaptador_ptr) < 0 || adaptador_ptr.is_null()
            {
                break;
            }
            let adaptador = ComPtr(adaptador_ptr);
            let adaptador_vtbl = *(adaptador.0 as *const *const *const c_void);
            let get_desc1: FnGetDesc1 = std::mem::transmute(*adaptador_vtbl.add(10));
            let mut desc: DxgiAdapterDesc1 = std::mem::zeroed();
            if get_desc1(adaptador.0, &mut desc) < 0 {
                continue;
            }
            // Ignoramos el adaptador de software (Microsoft Basic Render Driver).
            if (desc.flags & DXGI_ADAPTER_FLAG_SOFTWARE) != 0 {
                continue;
            }
            let fin = desc
                .description
                .iter()
                .position(|&c| c == 0)
                .unwrap_or(desc.description.len());
            let nombre = String::from_utf16_lossy(&desc.description[..fin])
                .trim()
                .to_string();
            if nombre.is_empty() {
                continue;
            }
            let usa_dedicada = desc.dedicated_video_memory >= 128 * 1_048_576;
            let total_bytes = if usa_dedicada {
                desc.dedicated_video_memory
            } else {
                desc.shared_system_memory.max(desc.dedicated_video_memory)
            };
            let candidato = InfoAdaptador {
                nombre,
                vendor_id: desc.vendor_id,
                luid_clave: format!(
                    "luid_0x{:08x}_0x{:08x}",
                    desc.adapter_luid.high_part as u32, desc.adapter_luid.low_part
                ),
                vram_total_mb: (total_bytes as u64) / 1_048_576,
                usa_dedicada,
            };
            let clave_orden = (desc.dedicated_video_memory, desc.shared_system_memory);
            if mejor
                .as_ref()
                .is_none_or(|(d, s, _)| clave_orden > (*d, *s))
            {
                mejor = Some((clave_orden.0, clave_orden.1, candidato));
            }
        }
        mejor.map(|(_, _, info)| info)
    }
}

#[repr(C)]
#[derive(Copy, Clone)]
union PdhValorUnion {
    double_value: f64,
    large_value: i64,
}

#[repr(C)]
#[derive(Copy, Clone)]
struct PdhFmtCounterValue {
    c_status: u32,
    valor: PdhValorUnion,
}

#[repr(C)]
#[derive(Copy, Clone)]
struct PdhFmtCounterValueItemW {
    sz_name: *const u16,
    fmt_value: PdhFmtCounterValue,
}

type FnPdhOpenQueryW = unsafe extern "system" fn(PCWSTR, usize, *mut isize) -> u32;
type FnPdhAddEnglishCounterW = unsafe extern "system" fn(isize, PCWSTR, usize, *mut isize) -> u32;
type FnPdhCollectQueryData = unsafe extern "system" fn(isize) -> u32;
type FnPdhGetFormattedCounterArrayW =
    unsafe extern "system" fn(isize, u32, *mut u32, *mut u32, *mut c_void) -> u32;
type FnPdhCloseQuery = unsafe extern "system" fn(isize) -> u32;

struct PdhGpu {
    consulta: isize,
    contador_uso: Option<isize>,
    contador_vram: Option<isize>,
    collect: FnPdhCollectQueryData,
    get_array: FnPdhGetFormattedCounterArrayW,
    close: FnPdhCloseQuery,
    buffer: Vec<u64>,
}

impl Drop for PdhGpu {
    fn drop(&mut self) {
        if self.consulta != 0 {
            unsafe {
                let _ = (self.close)(self.consulta);
            }
        }
    }
}

impl PdhGpu {
    fn abrir(usa_dedicada: bool) -> Option<Self> {
        unsafe {
            let lib = LoadLibraryW(w!("pdh.dll")).ok()?;
            macro_rules! funcion {
                ($nombre:literal, $tipo:ty) => {
                    GetProcAddress(lib, s!($nombre)).map(|f| std::mem::transmute::<_, $tipo>(f))
                };
            }
            let open = funcion!("PdhOpenQueryW", FnPdhOpenQueryW)?;
            let add = funcion!("PdhAddEnglishCounterW", FnPdhAddEnglishCounterW)?;
            let collect = funcion!("PdhCollectQueryData", FnPdhCollectQueryData)?;
            let get_array = funcion!(
                "PdhGetFormattedCounterArrayW",
                FnPdhGetFormattedCounterArrayW
            )?;
            let close = funcion!("PdhCloseQuery", FnPdhCloseQuery)?;

            let mut consulta = 0isize;
            if open(PCWSTR::null(), 0, &mut consulta) != 0 || consulta == 0 {
                return None;
            }
            let mut contador_uso = 0isize;
            let tiene_uso = add(
                consulta,
                w!(r"\GPU Engine(*)\Utilization Percentage"),
                0,
                &mut contador_uso,
            ) == 0
                && contador_uso != 0;

            let ruta_vram = if usa_dedicada {
                w!(r"\GPU Adapter Memory(*)\Dedicated Usage")
            } else {
                w!(r"\GPU Adapter Memory(*)\Shared Usage")
            };
            let mut contador_vram = 0isize;
            let tiene_vram = add(consulta, ruta_vram, 0, &mut contador_vram) == 0
                && contador_vram != 0;

            if !tiene_uso && !tiene_vram {
                let _ = close(consulta);
                return None;
            }
            let _ = collect(consulta);
            Some(Self {
                consulta,
                contador_uso: tiene_uso.then_some(contador_uso),
                contador_vram: tiene_vram.then_some(contador_vram),
                collect,
                get_array,
                close,
                buffer: vec![0u64; 16 * 1024],
            })
        }
    }

    fn reiniciar(&self) {
        unsafe {
            let _ = (self.collect)(self.consulta);
        }
    }

    fn leer(&mut self, luid_clave: &str) -> (u32, u64) {
        if unsafe { (self.collect)(self.consulta) } != 0 {
            return (0, 0);
        }
        let uso = self
            .contador_uso
            .map(|c| self.leer_uso(c, luid_clave))
            .unwrap_or(0);
        let vram = self
            .contador_vram
            .map(|c| self.leer_vram(c, luid_clave))
            .unwrap_or(0);
        (uso, vram)
    }

    fn leer_uso(&mut self, contador: isize, luid_clave: &str) -> u32 {
        let mut muestras = Vec::new();
        self.recorrer_contador(contador, PDH_FMT_DOUBLE, |nombre, valor| {
            let v = unsafe { valor.double_value };
            if v.is_finite() && v > 0.0 {
                muestras.push((nombre, v));
            }
        });
        calcular_uso_gpu(&muestras, luid_clave)
    }

    fn leer_vram(&mut self, contador: isize, luid_clave: &str) -> u64 {
        let mut bytes = 0u64;
        self.recorrer_contador(contador, PDH_FMT_LARGE, |nombre, valor| {
            if coincide_luid(&nombre, luid_clave) {
                let v = unsafe { valor.large_value };
                if v > 0 {
                    bytes = bytes.saturating_add(v as u64);
                }
            }
        });
        bytes / 1_048_576
    }

    fn recorrer_contador(
        &mut self,
        contador: isize,
        formato: u32,
        mut al_item: impl FnMut(String, PdhValorUnion),
    ) {
        let mut tam_bytes = (self.buffer.len() * std::mem::size_of::<u64>()) as u32;
        let mut cantidad = 0u32;
        let mut estado = unsafe {
            (self.get_array)(
                contador,
                formato,
                &mut tam_bytes,
                &mut cantidad,
                self.buffer.as_mut_ptr() as *mut c_void,
            )
        };
        if estado == PDH_MORE_DATA {
            let necesario = (tam_bytes as usize).saturating_add(4096);
            if necesario > PDH_BUFFER_MAXIMO {
                return;
            }
            self.buffer.resize(necesario.div_ceil(8), 0);
            tam_bytes = (self.buffer.len() * std::mem::size_of::<u64>()) as u32;
            cantidad = 0;
            estado = unsafe {
                (self.get_array)(
                    contador,
                    formato,
                    &mut tam_bytes,
                    &mut cantidad,
                    self.buffer.as_mut_ptr() as *mut c_void,
                )
            };
        }
        if estado != 0 || cantidad == 0 {
            return;
        }
        let max_items = (self.buffer.len() * std::mem::size_of::<u64>())
            / std::mem::size_of::<PdhFmtCounterValueItemW>();
        let items = unsafe {
            std::slice::from_raw_parts(
                self.buffer.as_ptr() as *const PdhFmtCounterValueItemW,
                (cantidad as usize).min(max_items),
            )
        };
        for item in items {
            if item.fmt_value.c_status != PDH_CSTATUS_VALID_DATA
                && item.fmt_value.c_status != PDH_CSTATUS_NEW_DATA
            {
                continue;
            }
            if item.sz_name.is_null() {
                continue;
            }
            let nombre = unsafe { leer_cstr_wide(item.sz_name, 512) };
            al_item(nombre, item.fmt_value.valor);
        }
    }
}

unsafe fn leer_cstr_wide(ptr: *const u16, max: usize) -> String {
    let mut len = 0usize;
    while len < max && unsafe { *ptr.add(len) } != 0 {
        len += 1;
    }
    let slice = unsafe { std::slice::from_raw_parts(ptr, len) };
    String::from_utf16_lossy(slice)
}

/// Temperatura de GPU AMD vía `atiadlxx.dll` (OverdriveN). Opcional: si falla, se omite sin romper nada.
type FnMalloc = unsafe extern "C" fn(usize) -> *mut c_void;
static CRT_MALLOC: OnceLock<Option<FnMalloc>> = OnceLock::new();

unsafe extern "system" fn adl_malloc(tamano: i32) -> *mut c_void {
    if tamano <= 0 {
        return std::ptr::null_mut();
    }
    let malloc = CRT_MALLOC.get_or_init(|| unsafe {
        LoadLibraryW(w!("ucrtbase.dll"))
            .or_else(|_| LoadLibraryW(w!("msvcrt.dll")))
            .ok()
            .and_then(|lib| GetProcAddress(lib, s!("malloc")))
            .map(|f| std::mem::transmute::<_, FnMalloc>(f))
    });
    match *malloc {
        Some(f) => unsafe { f(tamano as usize) },
        None => std::ptr::null_mut(),
    }
}

type FnAdlMallocCb = unsafe extern "system" fn(i32) -> *mut c_void;
type FnAdl2Create = unsafe extern "C" fn(FnAdlMallocCb, i32, *mut *mut c_void) -> i32;
type FnAdl2Destroy = unsafe extern "C" fn(*mut c_void) -> i32;
type FnAdl2NumAdapters = unsafe extern "C" fn(*mut c_void, *mut i32) -> i32;
type FnAdl2TempGet = unsafe extern "C" fn(*mut c_void, i32, i32, *mut i32) -> i32;

struct AmdTemp {
    ctx: *mut c_void,
    adaptador: i32,
    leer_temp: FnAdl2TempGet,
    destruir: FnAdl2Destroy,
}

impl Drop for AmdTemp {
    fn drop(&mut self) {
        if !self.ctx.is_null() {
            unsafe {
                let _ = (self.destruir)(self.ctx);
            }
        }
    }
}

impl AmdTemp {
    fn cargar() -> Option<Self> {
        unsafe {
            let lib = LoadLibraryW(w!("atiadlxx.dll")).ok()?;
            macro_rules! funcion {
                ($nombre:literal, $tipo:ty) => {
                    GetProcAddress(lib, s!($nombre)).map(|f| std::mem::transmute::<_, $tipo>(f))
                };
            }
            let crear = funcion!("ADL2_Main_Control_Create", FnAdl2Create)?;
            let destruir = funcion!("ADL2_Main_Control_Destroy", FnAdl2Destroy)?;
            let cantidad = funcion!("ADL2_Adapter_NumberOfAdapters_Get", FnAdl2NumAdapters)?;
            let leer_temp = funcion!("ADL2_OverdriveN_Temperature_Get", FnAdl2TempGet)?;

            let mut ctx: *mut c_void = std::ptr::null_mut();
            if crear(adl_malloc, 1, &mut ctx) != 0 || ctx.is_null() {
                return None;
            }
            let mut total = 0i32;
            if cantidad(ctx, &mut total) != 0 || total <= 0 {
                let _ = destruir(ctx);
                return None;
            }
            for indice in 0..total.min(32) {
                let mut miligrados = 0i32;
                // Tipo 1 = temperatura Edge (en miligrados Celsius).
                if leer_temp(ctx, indice, 1, &mut miligrados) == 0 {
                    let grados = miligrados / 1000;
                    if (1..=130).contains(&grados) {
                        return Some(Self {
                            ctx,
                            adaptador: indice,
                            leer_temp,
                            destruir,
                        });
                    }
                }
            }
            let _ = destruir(ctx);
            None
        }
    }

    fn temperatura(&self) -> Option<u32> {
        let mut miligrados = 0i32;
        let ok = unsafe { (self.leer_temp)(self.ctx, self.adaptador, 1, &mut miligrados) } == 0;
        if !ok {
            return None;
        }
        let grados = miligrados / 1000;
        (1..=130).contains(&grados).then_some(grados as u32)
    }
}

pub struct GpuWindows {
    info: InfoAdaptador,
    pdh: Option<PdhGpu>,
    amd: Option<AmdTemp>,
}

impl GpuWindows {
    pub fn cargar() -> Option<Self> {
        let info = detectar_adaptador()?;
        let pdh = PdhGpu::abrir(info.usa_dedicada);
        let amd = if info.vendor_id == VENDOR_AMD {
            AmdTemp::cargar()
        } else {
            None
        };
        Some(Self { info, pdh, amd })
    }

    pub fn reiniciar(&self) {
        if let Some(pdh) = &self.pdh {
            pdh.reiniciar();
        }
    }

    pub fn leer(&mut self) -> Gpu {
        let (uso, vram_usada) = self
            .pdh
            .as_mut()
            .map(|p| p.leer(&self.info.luid_clave))
            .unwrap_or((0, 0));
        Gpu {
            nombre: self.info.nombre.clone(),
            uso: uso.min(100),
            temperatura: self.amd.as_ref().and_then(AmdTemp::temperatura),
            vram_usada: if self.info.vram_total_mb > 0 {
                vram_usada.min(self.info.vram_total_mb)
            } else {
                vram_usada
            },
            vram_total: self.info.vram_total_mb,
            potencia: None,
            ventilador: None,
        }
    }
}

fn coincide_luid(instancia: &str, luid_clave: &str) -> bool {
    instancia.to_ascii_lowercase().contains(luid_clave)
}

/// Suma el uso de todos los procesos dentro de cada motor de nuestra GPU y devuelve el motor más cargado
/// (el mismo cálculo que muestra el Administrador de tareas de Windows).
fn calcular_uso_gpu(muestras: &[(String, f64)], luid_clave: &str) -> u32 {
    let mut por_motor: HashMap<String, f64> = HashMap::new();
    for (instancia, valor) in muestras {
        let minusculas = instancia.to_ascii_lowercase();
        if !minusculas.contains(luid_clave) {
            continue;
        }
        let motor = minusculas
            .find("eng_")
            .map(|i| minusculas[i..].to_string())
            .unwrap_or(minusculas);
        *por_motor.entry(motor).or_insert(0.0) += *valor;
    }
    let maximo = por_motor.values().copied().fold(0.0f64, f64::max);
    (maximo.round().clamp(0.0, 100.0)) as u32
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn calcula_uso_por_motor_y_filtra_por_luid() {
        let luid = "luid_0x00000000_0x00012345";
        let muestras = vec![
            (
                "pid_100_luid_0x00000000_0x00012345_phys_0_eng_0_engtype_3D".into(),
                42.3,
            ),
            (
                "pid_200_luid_0x00000000_0x00012345_phys_0_eng_0_engtype_3D".into(),
                18.2,
            ),
            (
                "pid_200_luid_0x00000000_0x00012345_phys_0_eng_1_engtype_Copy".into(),
                12.0,
            ),
            // Otra GPU (ej. integrada): no se debe sumar.
            (
                "pid_300_luid_0x00000000_0x00099999_phys_0_eng_0_engtype_3D".into(),
                95.0,
            ),
        ];
        assert_eq!(calcular_uso_gpu(&muestras, luid), 61);
    }

    #[cfg(target_pointer_width = "64")]
    #[test]
    fn tamanos_x64_dxgi_y_pdh() {
        assert_eq!(std::mem::size_of::<DxgiAdapterDesc1>(), 312);
        assert_eq!(std::mem::offset_of!(DxgiAdapterDesc1, adapter_luid), 0x128);
        assert_eq!(std::mem::size_of::<PdhFmtCounterValue>(), 16);
        assert_eq!(std::mem::size_of::<PdhFmtCounterValueItemW>(), 24);
    }
}
