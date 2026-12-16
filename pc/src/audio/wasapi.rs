//! El audio de Windows (WASAPI): las mismas sesiones que muestra el mezclador de volumen.

use std::collections::{HashMap, HashSet};

use windows::Win32::Devices::FunctionDiscovery::PKEY_Device_FriendlyName;
use windows::Win32::Foundation::{CloseHandle, S_OK};
use windows::Win32::Graphics::Gdi::{
    BI_RGB, BITMAP, BITMAPINFO, BITMAPINFOHEADER, CreateCompatibleDC, DIB_RGB_COLORS, DeleteDC,
    DeleteObject, GetDIBits, GetObjectW, HBITMAP,
};
use windows::Win32::Media::Audio::Endpoints::{IAudioEndpointVolume, IAudioMeterInformation};
use windows::Win32::Media::Audio::{
    AudioSessionStateExpired, DEVICE_STATE_ACTIVE, IAudioSessionControl2, IAudioSessionManager2,
    IMMDevice, IMMDeviceEnumerator, ISimpleAudioVolume, MMDeviceEnumerator, eCapture,
    eCommunications, eConsole, eMultimedia, eRender,
};
use windows::Win32::Storage::FileSystem::{
    GetFileVersionInfoSizeW, GetFileVersionInfoW, VerQueryValueW,
};
use windows::Win32::System::Com::StructuredStorage::PropVariantToStringAlloc;
use windows::Win32::System::Com::{
    CLSCTX_ALL, COINIT_MULTITHREADED, CoCreateInstance, CoInitializeEx, CoTaskMemFree, STGM_READ,
};
use windows::Win32::System::Threading::{
    OpenProcess, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION, QueryFullProcessImageNameW,
};
use windows::Win32::UI::Shell::SHDefExtractIconW;
use windows::Win32::UI::WindowsAndMessaging::{DestroyIcon, GetIconInfo, HICON, ICONINFO};
use windows::core::{GUID, HSTRING, Interface, PCWSTR, PWSTR};

use super::{Backend, CLAVE_SISTEMA, Cambio, Lectura, NivelesCrudos, Sesion};
use crate::protocolo::{Control, ID_GENERAL, ID_MICROFONO, SalidaAudio};

/// El micrófono predeterminado.
#[derive(Clone)]
struct Microfono {
    id: String,
    volumen: IAudioEndpointVolume,
    medidor: IAudioMeterInformation,
}

/// La interfaz que usa el propio Windows para cambiar el dispositivo predeterminado. No está
/// documentada, pero es la que usan desde hace años EarTrumpet y otros mezcladores.
/// Solo importa el orden: los métodos que no se usan van con tipos genéricos.
mod politica {
    #![allow(non_snake_case, dead_code)]

    use core::ffi::c_void;

    use windows::Win32::Media::Audio::ERole;
    use windows::core::{HRESULT, IUnknown, PCWSTR, interface};

    #[interface("f8679f50-850a-41cf-9c72-430f290290c8")]
    pub unsafe trait IPolicyConfig: IUnknown {
        fn GetMixFormat(&self, id: PCWSTR, formato: *mut *mut c_void) -> HRESULT;
        fn GetDeviceFormat(&self, id: PCWSTR, defecto: i32, formato: *mut *mut c_void) -> HRESULT;
        fn ResetDeviceFormat(&self, id: PCWSTR) -> HRESULT;
        fn SetDeviceFormat(&self, id: PCWSTR, a: *mut c_void, b: *mut c_void) -> HRESULT;
        fn GetProcessingPeriod(
            &self,
            id: PCWSTR,
            defecto: i32,
            a: *mut i64,
            b: *mut i64,
        ) -> HRESULT;
        fn SetProcessingPeriod(&self, id: PCWSTR, periodo: *mut i64) -> HRESULT;
        fn GetShareMode(&self, id: PCWSTR, modo: *mut c_void) -> HRESULT;
        fn SetShareMode(&self, id: PCWSTR, modo: *mut c_void) -> HRESULT;
        fn GetPropertyValue(&self, id: PCWSTR, clave: *const c_void, valor: *mut c_void)
        -> HRESULT;
        fn SetPropertyValue(&self, id: PCWSTR, clave: *const c_void, valor: *mut c_void)
        -> HRESULT;
        fn SetDefaultEndpoint(&self, id: PCWSTR, rol: ERole) -> HRESULT;
        fn SetEndpointVisibility(&self, id: PCWSTR, visible: i32) -> HRESULT;
    }

    /// Los métodos de la interfaz son privados de este módulo: este es el único que se usa afuera.
    pub unsafe fn usar_por_defecto(politica: &IPolicyConfig, id: PCWSTR, rol: ERole) -> HRESULT {
        unsafe { politica.SetDefaultEndpoint(id, rol) }
    }
}
use politica::IPolicyConfig;

const CLSID_POLICY_CONFIG: GUID = GUID::from_u128(0x870af99c_171d_4f9e_af0d_e63df40c2bc9);

/// Tamaño de los íconos que se mandan al celu.
const TAM_ICONO: i32 = 64;

#[derive(Clone)]
struct Dispositivo {
    id: String,
    volumen: IAudioEndpointVolume,
    medidor: IAudioMeterInformation,
    sesiones: IAudioSessionManager2,
}

struct SesionViva {
    clave: String,
    volumen: ISimpleAudioVolume,
    medidor: IAudioMeterInformation,
}

pub struct Wasapi {
    enumerador: IMMDeviceEnumerator,
    dispositivo: Option<Dispositivo>,
    microfono: Option<Microfono>,
    /// Nombre de cada salida de audio, por id.
    nombres_salida: HashMap<String, String>,
    sesiones: Vec<SesionViva>,
    /// Ruta del .exe de cada proceso (los que no se pueden abrir quedan en `None`).
    rutas: HashMap<u32, Option<String>>,
    /// Nombre lindo de cada .exe, por ruta.
    nombres: HashMap<String, String>,
    /// Ruta del .exe de cada app, para sacar el ícono.
    rutas_por_clave: HashMap<String, String>,
}

impl Wasapi {
    pub fn new() -> windows::core::Result<Self> {
        unsafe {
            CoInitializeEx(None, COINIT_MULTITHREADED).ok()?;
            let enumerador = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)?;
            Ok(Self {
                enumerador,
                dispositivo: None,
                microfono: None,
                nombres_salida: HashMap::new(),
                sesiones: Vec::new(),
                rutas: HashMap::new(),
                nombres: HashMap::new(),
                rutas_por_clave: HashMap::new(),
            })
        }
    }

    /// Busca los parlantes que Windows usa ahora; si cambiaron (por ejemplo, se
    /// enchufaron auriculares), abre los nuevos.
    fn refrescar_dispositivo(&mut self) -> Option<Dispositivo> {
        let actual = unsafe {
            self.enumerador
                .GetDefaultAudioEndpoint(eRender, eMultimedia)
        };
        let Ok(dispositivo) = actual else {
            self.dispositivo = None;
            return None;
        };
        let id = unsafe { dispositivo.GetId() }
            .map(|p| unsafe { tomar_texto(p) })
            .unwrap_or_default();
        if self.dispositivo.as_ref().map(|d| &d.id) != Some(&id) {
            self.dispositivo = unsafe {
                (|| -> windows::core::Result<Dispositivo> {
                    Ok(Dispositivo {
                        id,
                        volumen: dispositivo.Activate(CLSCTX_ALL, None)?,
                        medidor: dispositivo.Activate(CLSCTX_ALL, None)?,
                        sesiones: dispositivo.Activate(CLSCTX_ALL, None)?,
                    })
                })()
                .ok()
            };
        }
        self.dispositivo.clone()
    }

    /// El micrófono que usa Windows ahora (si cambió, abre el nuevo).
    fn refrescar_microfono(&mut self) -> Option<Microfono> {
        let Ok(dispositivo) =
            (unsafe { self.enumerador.GetDefaultAudioEndpoint(eCapture, eConsole) })
        else {
            self.microfono = None;
            return None;
        };
        let id = unsafe { dispositivo.GetId() }
            .map(|p| unsafe { tomar_texto(p) })
            .unwrap_or_default();
        if self.microfono.as_ref().map(|m| &m.id) != Some(&id) {
            self.microfono = unsafe {
                (|| -> windows::core::Result<Microfono> {
                    Ok(Microfono {
                        id,
                        volumen: dispositivo.Activate(CLSCTX_ALL, None)?,
                        medidor: dispositivo.Activate(CLSCTX_ALL, None)?,
                    })
                })()
                .ok()
            };
        }
        self.microfono.clone()
    }

    /// Las salidas de audio conectadas, marcando la que se usa ahora.
    fn salidas(&mut self) -> Vec<SalidaAudio> {
        let activa = self.dispositivo.as_ref().map(|d| d.id.clone());
        self.dispositivos(eRender, activa.as_deref(), "Salida de audio")
    }

    /// Los micrófonos conectados, marcando el que se usa ahora.
    fn entradas(&mut self) -> Vec<SalidaAudio> {
        let activa = self.microfono.as_ref().map(|m| m.id.clone());
        self.dispositivos(eCapture, activa.as_deref(), "Micrófono")
    }

    fn dispositivos(
        &mut self,
        flujo: windows::Win32::Media::Audio::EDataFlow,
        activa: Option<&str>,
        por_defecto: &str,
    ) -> Vec<SalidaAudio> {
        if self.nombres_salida.len() > 64 {
            self.nombres_salida.clear();
        }
        let Ok(coleccion) = (unsafe {
            self.enumerador
                .EnumAudioEndpoints(flujo, DEVICE_STATE_ACTIVE)
        }) else {
            return Vec::new();
        };
        let cantidad = unsafe { coleccion.GetCount() }.unwrap_or(0);
        let mut lista = Vec::new();
        for i in 0..cantidad {
            let Ok(dispositivo) = (unsafe { coleccion.Item(i) }) else {
                continue;
            };
            let Ok(id) = (unsafe { dispositivo.GetId() }).map(|p| unsafe { tomar_texto(p) }) else {
                continue;
            };
            let nombre = self
                .nombres_salida
                .entry(id.clone())
                .or_insert_with(|| {
                    nombre_de_dispositivo(&dispositivo).unwrap_or_else(|| por_defecto.into())
                })
                .clone();
            lista.push(SalidaAudio {
                activa: activa == Some(id.as_str()),
                id,
                nombre,
            });
        }
        lista.sort_by_key(|s| s.nombre.to_lowercase());
        lista
    }

    fn ruta(&mut self, pid: u32) -> Option<String> {
        if pid == 0 {
            return None;
        }
        self.rutas
            .entry(pid)
            .or_insert_with(|| ruta_del_proceso(pid))
            .clone()
    }

    fn nombre(&mut self, ruta: &str) -> String {
        if self.nombres.len() > 256 {
            self.nombres.clear();
        }
        self.nombres
            .entry(ruta.to_string())
            .or_insert_with(|| descripcion(ruta).unwrap_or_else(|| nombre_de_archivo(ruta)))
            .clone()
    }
}

impl Backend for Wasapi {
    fn leer(&mut self) -> Lectura {
        self.sesiones.clear();
        let microfono = self.refrescar_microfono().map(|m| unsafe {
            Control {
                volumen: m.volumen.GetMasterVolumeLevelScalar().unwrap_or(0.0),
                silencio: m.volumen.GetMute().map(|b| b.as_bool()).unwrap_or(false),
            }
        });
        let entradas = self.entradas();
        let Some(d) = self.refrescar_dispositivo() else {
            return Lectura {
                microfono,
                entradas,
                ..Default::default()
            };
        };
        let general = unsafe {
            Control {
                volumen: d.volumen.GetMasterVolumeLevelScalar().unwrap_or(0.0),
                silencio: d.volumen.GetMute().map(|b| b.as_bool()).unwrap_or(false),
            }
        };
        let salidas = self.salidas();

        let mut lista = Vec::new();
        let Ok(enumerador) = (unsafe { d.sesiones.GetSessionEnumerator() }) else {
            return Lectura {
                general: Some(general),
                microfono,
                salidas,
                entradas,
                sesiones: lista,
            };
        };
        let cantidad = unsafe { enumerador.GetCount() }.unwrap_or(0);
        let mut pids = HashSet::new();
        for i in 0..cantidad {
            let Ok(control) = (unsafe { enumerador.GetSession(i) }) else {
                continue;
            };
            // Las sesiones vencidas son de apps que ya cerraron su audio.
            if unsafe { control.GetState() }.is_ok_and(|e| e == AudioSessionStateExpired) {
                continue;
            }
            let (Ok(control2), Ok(volumen), Ok(medidor)) = (
                control.cast::<IAudioSessionControl2>(),
                control.cast::<ISimpleAudioVolume>(),
                control.cast::<IAudioMeterInformation>(),
            ) else {
                continue;
            };

            let (clave, nombre) = if unsafe { control2.IsSystemSoundsSession() } == S_OK {
                (CLAVE_SISTEMA.to_string(), "Sonidos del sistema".to_string())
            } else {
                let pid = unsafe { control2.GetProcessId() }.unwrap_or(0);
                pids.insert(pid);
                match self.ruta(pid) {
                    Some(ruta) => {
                        let clave = archivo(&ruta).to_lowercase();
                        let nombre = self.nombre(&ruta);
                        self.rutas_por_clave.insert(clave.clone(), ruta);
                        (clave, nombre)
                    }
                    None => (format!("pid-{pid}"), format!("Proceso {pid}")),
                }
            };

            let (nivel_volumen, silencio) = unsafe {
                (
                    volumen.GetMasterVolume().unwrap_or(1.0),
                    volumen.GetMute().map(|b| b.as_bool()).unwrap_or(false),
                )
            };
            lista.push(Sesion {
                clave: clave.clone(),
                nombre,
                volumen: nivel_volumen,
                silencio,
            });
            self.sesiones.push(SesionViva {
                clave,
                volumen,
                medidor,
            });
        }
        // Los procesos que ya no están se olvidan (Windows puede reusar sus números).
        self.rutas.retain(|pid, _| pids.contains(pid));
        Lectura {
            general: Some(general),
            microfono,
            salidas,
            entradas,
            sesiones: lista,
        }
    }

    fn niveles(&mut self) -> NivelesCrudos {
        let microfono = self
            .microfono
            .as_ref()
            .and_then(|m| unsafe { m.medidor.GetPeakValue() }.ok())
            .unwrap_or(0.0);
        let general = self
            .dispositivo
            .as_ref()
            .and_then(|d| unsafe { d.medidor.GetPeakValue() }.ok())
            .unwrap_or(0.0);
        let sesiones = self
            .sesiones
            .iter()
            .map(|s| {
                (
                    s.clave.clone(),
                    unsafe { s.medidor.GetPeakValue() }.unwrap_or(0.0),
                )
            })
            .collect();
        NivelesCrudos {
            general,
            microfono,
            sesiones,
        }
    }

    fn cambiar(&mut self, id: &str, cambio: &Cambio) {
        let nada = std::ptr::null();
        let extremo = match id {
            ID_GENERAL => Some(self.dispositivo.as_ref().map(|d| &d.volumen)),
            ID_MICROFONO => Some(self.microfono.as_ref().map(|m| &m.volumen)),
            _ => None,
        };
        if let Some(extremo) = extremo {
            if let Some(volumen) = extremo {
                let _ = unsafe {
                    match *cambio {
                        Cambio::Volumen(v) => volumen.SetMasterVolumeLevelScalar(v, nada),
                        Cambio::Silencio(s) => volumen.SetMute(s, nada),
                    }
                };
            }
            return;
        }
        for s in self.sesiones.iter().filter(|s| s.clave == id) {
            let _ = unsafe {
                match *cambio {
                    Cambio::Volumen(v) => s.volumen.SetMasterVolume(v, nada),
                    Cambio::Silencio(silencio) => s.volumen.SetMute(silencio, nada),
                }
            };
        }
    }

    fn elegir_salida(&mut self, id: &str) {
        if !self.salidas().iter().any(|s| s.id == id) {
            return;
        }
        establecer_por_defecto(id);
        // Los cambios que vengan atrás (por ejemplo, de una escena) ya van a la salida y sesiones nuevas.
        self.refrescar_dispositivo();
        let _ = self.leer();
    }

    fn elegir_entrada(&mut self, id: &str) {
        if !self.entradas().iter().any(|e| e.id == id) {
            return;
        }
        establecer_por_defecto(id);
        self.refrescar_microfono();
    }

    fn icono(&mut self, clave: &str) -> Option<Vec<u8>> {
        let ruta = self.rutas_por_clave.get(clave)?;
        unsafe { icono_png(ruta) }
    }
}

/// Cambia el dispositivo predeterminado de Windows (sirve tanto para salidas como para micrófonos).
fn establecer_por_defecto(id: &str) {
    unsafe {
        let Ok(configuracion) =
            CoCreateInstance::<_, IPolicyConfig>(&CLSID_POLICY_CONFIG, None, CLSCTX_ALL)
        else {
            return;
        };
        let id = HSTRING::from(id);
        // Los tres roles: así cambian juntos la música, los juegos y las llamadas.
        for rol in [eConsole, eMultimedia, eCommunications] {
            let _ = politica::usar_por_defecto(&configuracion, PCWSTR(id.as_ptr()), rol);
        }
    }
}

/// «Auriculares (Realtek USB Audio)», como en el ícono de volumen de Windows.
fn nombre_de_dispositivo(dispositivo: &IMMDevice) -> Option<String> {
    unsafe {
        let propiedades = dispositivo.OpenPropertyStore(STGM_READ).ok()?;
        let valor = propiedades.GetValue(&PKEY_Device_FriendlyName).ok()?;
        let texto = PropVariantToStringAlloc(&valor).ok()?;
        let nombre = tomar_texto(texto);
        (!nombre.trim().is_empty()).then_some(nombre)
    }
}

/// El nombre de un proceso para mostrar («Cyberpunk 2077», «Google Chrome»), por su número.
#[cfg_attr(not(windows), allow(dead_code))]
pub(crate) fn nombre_de_proceso(pid: u32) -> Option<String> {
    let ruta = ruta_del_proceso(pid)?;
    Some(descripcion(&ruta).unwrap_or_else(|| nombre_de_archivo(&ruta)))
}

/// Copia un texto que Windows armó con CoTaskMemAlloc y lo libera.
unsafe fn tomar_texto(texto: PWSTR) -> String {
    unsafe {
        let copia = texto.to_string().unwrap_or_default();
        CoTaskMemFree(Some(texto.0 as *const _));
        copia
    }
}

fn ruta_del_proceso(pid: u32) -> Option<String> {
    unsafe {
        let proceso = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid).ok()?;
        let mut buffer = [0u16; 1024];
        let mut largo = buffer.len() as u32;
        let resultado = QueryFullProcessImageNameW(
            proceso,
            PROCESS_NAME_WIN32,
            PWSTR(buffer.as_mut_ptr()),
            &mut largo,
        );
        let _ = CloseHandle(proceso);
        resultado.ok()?;
        Some(String::from_utf16_lossy(&buffer[..largo as usize]))
    }
}

/// `C:\...\Discord.exe` → `Discord.exe`
fn archivo(ruta: &str) -> &str {
    ruta.rsplit(['\\', '/']).next().unwrap_or(ruta)
}

/// `C:\...\spotify.exe` → `Spotify`
fn nombre_de_archivo(ruta: &str) -> String {
    let base = archivo(ruta);
    let base = base
        .strip_suffix(".exe")
        .or_else(|| base.strip_suffix(".EXE"))
        .unwrap_or(base);
    let mut letras = base.chars();
    match letras.next() {
        Some(primera) => primera.to_uppercase().chain(letras).collect(),
        None => "App".to_string(),
    }
}

/// La «Descripción» del .exe (la que muestra el Administrador de tareas): «Google Chrome», «Discord».
fn descripcion(ruta: &str) -> Option<String> {
    unsafe {
        let ruta = HSTRING::from(ruta);
        let tamano = GetFileVersionInfoSizeW(&ruta, None);
        if tamano == 0 {
            return None;
        }
        let mut datos = vec![0u8; tamano as usize];
        GetFileVersionInfoW(&ruta, None, tamano, datos.as_mut_ptr() as *mut _).ok()?;

        let mut idiomas = Vec::new();
        let mut puntero = std::ptr::null_mut();
        let mut largo = 0u32;
        if VerQueryValueW(
            datos.as_ptr() as *const _,
            &HSTRING::from("\\VarFileInfo\\Translation"),
            &mut puntero,
            &mut largo,
        )
        .as_bool()
            && !puntero.is_null()
        {
            let pares = std::slice::from_raw_parts(puntero as *const u16, largo as usize / 2);
            for par in pares.chunks_exact(2) {
                idiomas.push(format!("{:04x}{:04x}", par[0], par[1]));
            }
        }
        idiomas.extend(["040904b0".to_string(), "040904e4".to_string()]);

        for idioma in idiomas {
            let consulta = HSTRING::from(format!("\\StringFileInfo\\{idioma}\\FileDescription"));
            let mut puntero = std::ptr::null_mut();
            let mut largo = 0u32;
            if VerQueryValueW(
                datos.as_ptr() as *const _,
                &consulta,
                &mut puntero,
                &mut largo,
            )
            .as_bool()
                && !puntero.is_null()
                && largo > 0
            {
                let texto = PCWSTR(puntero as *const u16)
                    .to_string()
                    .unwrap_or_default();
                let texto: String = texto.trim().chars().take(40).collect();
                if !texto.is_empty() {
                    return Some(texto);
                }
            }
        }
        None
    }
}

unsafe fn icono_png(ruta: &str) -> Option<Vec<u8>> {
    unsafe {
        let mut icono = HICON::default();
        let ruta = HSTRING::from(ruta);
        SHDefExtractIconW(&ruta, 0, 0, Some(&mut icono), None, TAM_ICONO as u32)
            .ok()
            .ok()?;
        let png = icono_a_png(icono);
        let _ = DestroyIcon(icono);
        png
    }
}

unsafe fn icono_a_png(icono: HICON) -> Option<Vec<u8>> {
    unsafe {
        let mut info = ICONINFO::default();
        GetIconInfo(icono, &mut info).ok()?;
        let color = leer_bitmap(info.hbmColor);
        let mascara = leer_bitmap(info.hbmMask);
        if !info.hbmColor.is_invalid() {
            let _ = DeleteObject(info.hbmColor.into());
        }
        if !info.hbmMask.is_invalid() {
            let _ = DeleteObject(info.hbmMask.into());
        }

        let (ancho, alto, mut pixeles) = color?;
        for p in pixeles.chunks_exact_mut(4) {
            p.swap(0, 2); // BGRA → RGBA
        }
        // Los íconos viejos no traen transparencia: la da la máscara (blanco = transparente).
        if pixeles.chunks_exact(4).all(|p| p[3] == 0) {
            let (_, _, mascara) = mascara?;
            for (p, m) in pixeles.chunks_exact_mut(4).zip(mascara.chunks_exact(4)) {
                p[3] = if m[0] == 0 { 255 } else { 0 };
            }
        }

        let mut salida = Vec::new();
        {
            let mut codificador = png::Encoder::new(&mut salida, ancho as u32, alto as u32);
            codificador.set_color(png::ColorType::Rgba);
            codificador.set_depth(png::BitDepth::Eight);
            let mut escritor = codificador.write_header().ok()?;
            escritor.write_image_data(&pixeles).ok()?;
        }
        Some(salida)
    }
}

/// Los píxeles de un bitmap en BGRA, de arriba hacia abajo.
unsafe fn leer_bitmap(bitmap: HBITMAP) -> Option<(i32, i32, Vec<u8>)> {
    unsafe {
        if bitmap.is_invalid() {
            return None;
        }
        let mut datos = BITMAP::default();
        let leido = GetObjectW(
            bitmap.into(),
            std::mem::size_of::<BITMAP>() as i32,
            Some(&mut datos as *mut BITMAP as *mut _),
        );
        if leido == 0 || datos.bmWidth <= 0 || datos.bmHeight <= 0 {
            return None;
        }
        let (ancho, alto) = (datos.bmWidth, datos.bmHeight.min(datos.bmWidth));
        let mut info = BITMAPINFO {
            bmiHeader: BITMAPINFOHEADER {
                biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                biWidth: ancho,
                biHeight: -alto,
                biPlanes: 1,
                biBitCount: 32,
                biCompression: BI_RGB.0,
                ..Default::default()
            },
            ..Default::default()
        };
        let mut pixeles = vec![0u8; (ancho * alto * 4) as usize];
        let contexto = CreateCompatibleDC(None);
        let filas = GetDIBits(
            contexto,
            bitmap,
            0,
            alto as u32,
            Some(pixeles.as_mut_ptr() as *mut _),
            &mut info,
            DIB_RGB_COLORS,
        );
        let _ = DeleteDC(contexto);
        (filas == alto).then_some((ancho, alto, pixeles))
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn nombres_desde_la_ruta() {
        assert_eq!(
            archivo(r"C:\Program Files\Discord\Discord.exe"),
            "Discord.exe"
        );
        assert_eq!(nombre_de_archivo(r"C:\x\spotify.exe"), "Spotify");
        assert_eq!(nombre_de_archivo(r"C:\x\VLC.EXE"), "VLC");
    }
}
