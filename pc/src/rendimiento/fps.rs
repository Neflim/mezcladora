//! Los FPS del juego, contando los cuadros que presenta (eventos «Present» de DXGI, como
//! hace PresentMon). Usa el rastreo de eventos de Windows (ETW), que pide ser administrador
//! o estar en el grupo «Usuarios del registro de rendimiento» (menú de la bandeja).

use std::collections::HashMap;
use std::sync::Mutex;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant};

use windows::Win32::Foundation::{ERROR_ACCESS_DENIED, ERROR_SUCCESS, HWND, WIN32_ERROR};
use windows::Win32::System::Diagnostics::Etw::{
    CONTROLTRACE_HANDLE, CloseTrace, ControlTraceW, EVENT_CONTROL_CODE_ENABLE_PROVIDER,
    EVENT_RECORD, EVENT_TRACE_CONTROL_STOP, EVENT_TRACE_LOGFILEW, EVENT_TRACE_PROPERTIES,
    EVENT_TRACE_REAL_TIME_MODE, EnableTraceEx2, OpenTraceW, PROCESS_TRACE_MODE_EVENT_RECORD,
    PROCESS_TRACE_MODE_REAL_TIME, ProcessTrace, StartTraceW, TRACE_LEVEL_INFORMATION,
    WNODE_FLAG_TRACED_GUID,
};
use windows::Win32::System::Performance::QueryPerformanceFrequency;
use windows::Win32::UI::WindowsAndMessaging::{GetForegroundWindow, GetWindowThreadProcessId};
use windows::core::{GUID, HSTRING, PCWSTR, PWSTR};

use super::{EstadoFps, Fps};
use crate::audio::wasapi::nombre_de_proceso;

/// Microsoft-Windows-DXGI.
const DXGI: GUID = GUID::from_u128(0xca11c036_0102_4a2d_a6ad_f03cfed5d3c9);
/// Present_Start y PresentMultiplaneOverlay_Start.
const EVENTOS_PRESENT: [u16; 2] = [42, 55];

/// Por proceso, desde la última lectura: cuántos cuadros y la hora (QPC) del primero y del último.
static CUADROS: Mutex<Option<HashMap<u32, Cuenta>>> = Mutex::new(None);

#[derive(Clone, Copy)]
struct Cuenta {
    cuadros: u32,
    primero: i64,
    ultimo: i64,
}
static ESTADO: Mutex<EstadoFps> = Mutex::new(EstadoFps::Preparando);
/// Cuando no hay celus conectados, el callback ETW descarta cuadros sin bloquear el mutex.
static ACTIVO: AtomicBool = AtomicBool::new(true);

pub struct Medidor {
    /// Ticks del reloj QPC por segundo.
    frecuencia: f64,
    nombres: HashMap<u32, String>,
    /// La última medición, para no mostrar 0 si en un segundo no llegó ninguna tanda.
    anterior: Option<(u32, Fps, Instant)>,
}

impl Medidor {
    /// Arranca la medición en un hilo aparte (si falla, queda anotado en el estado).
    pub fn iniciar() -> Self {
        std::thread::Builder::new()
            .name("fps".into())
            .spawn(|| {
                loop {
                    let estado = match escuchar() {
                        Err(e) if e == ERROR_ACCESS_DENIED => EstadoFps::SinPermiso,
                        _ => EstadoFps::NoDisponible,
                    };
                    *ESTADO.lock().unwrap_or_else(|e| e.into_inner()) = estado;
                    // Puede que después se dé el permiso: se vuelve a probar cada tanto.
                    std::thread::sleep(Duration::from_secs(60));
                }
            })
            .ok();
        let mut frecuencia = 0i64;
        let _ = unsafe { QueryPerformanceFrequency(&mut frecuencia) };
        Self {
            frecuencia: frecuencia.max(1) as f64,
            nombres: HashMap::new(),
            anterior: None,
        }
    }

    pub fn activar(&mut self, activo: bool) {
        let antes = ACTIVO.swap(activo, Ordering::Relaxed);
        if !activo || !antes {
            CUADROS.lock().unwrap_or_else(|e| e.into_inner()).take();
            self.anterior = None;
        }
    }

    /// Los FPS de la ventana que está adelante, desde la última vez que se llamó.
    pub fn leer(&mut self) -> (EstadoFps, Option<Fps>) {
        let cuadros = CUADROS
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .take()
            .unwrap_or_default();
        let estado = *ESTADO.lock().unwrap_or_else(|e| e.into_inner());
        if estado != EstadoFps::Midiendo {
            return (estado, None);
        }
        let Some(pid) = proceso_adelante() else {
            return (estado, None);
        };
        // Windows entrega los eventos en tandas: los FPS salen de la hora de cada cuadro, no de cuándo llegaron.
        let medido = cuadros.get(&pid).and_then(|c| {
            if c.cuadros < 2 || c.ultimo <= c.primero {
                return None;
            }
            let segundos = (c.ultimo - c.primero) as f64 / self.frecuencia;
            (segundos > 0.05).then(|| ((c.cuadros - 1) as f64 / segundos) as f32)
        });
        let Some(valor) = medido else {
            return match &self.anterior {
                Some((anterior, fps, cuando))
                    if *anterior == pid && cuando.elapsed() < Duration::from_millis(2500) =>
                {
                    (estado, Some(fps.clone()))
                }
                _ => (estado, None),
            };
        };
        if self.nombres.len() > 50 {
            self.nombres.clear();
        }
        let app = self
            .nombres
            .entry(pid)
            .or_insert_with(|| nombre_de_proceso(pid).unwrap_or_else(|| "El juego".into()))
            .clone();
        let fps = Fps {
            app,
            valor: valor.round(),
        };
        self.anterior = Some((pid, fps.clone(), Instant::now()));
        (estado, Some(fps))
    }
}

fn proceso_adelante() -> Option<u32> {
    unsafe {
        let ventana: HWND = GetForegroundWindow();
        if ventana.is_invalid() {
            return None;
        }
        let mut pid = 0u32;
        GetWindowThreadProcessId(ventana, Some(&mut pid));
        (pid != 0).then_some(pid)
    }
}

unsafe extern "system" fn al_evento(registro: *mut EVENT_RECORD) {
    if !ACTIVO.load(Ordering::Relaxed) {
        return;
    }
    let Some(registro) = (unsafe { registro.as_ref() }) else {
        return;
    };
    let encabezado = &registro.EventHeader;
    if encabezado.ProviderId != DXGI || !EVENTOS_PRESENT.contains(&encabezado.EventDescriptor.Id) {
        return;
    }
    let hora = encabezado.TimeStamp;
    if let Ok(mut cuadros) = CUADROS.lock() {
        let cuenta = cuadros
            .get_or_insert_with(HashMap::new)
            .entry(encabezado.ProcessId)
            .or_insert(Cuenta {
                cuadros: 0,
                primero: hora,
                ultimo: hora,
            });
        cuenta.cuadros += 1;
        cuenta.primero = cuenta.primero.min(hora);
        cuenta.ultimo = cuenta.ultimo.max(hora);
    }
}

/// Las propiedades de la sesión, con el nombre al final como pide Windows.
fn propiedades(buffer: &mut [u64]) -> *mut EVENT_TRACE_PROPERTIES {
    buffer.fill(0);
    let tamano = std::mem::size_of_val(buffer) as u32;
    let p = buffer.as_mut_ptr() as *mut EVENT_TRACE_PROPERTIES;
    unsafe {
        (*p).Wnode.BufferSize = tamano;
        (*p).Wnode.Flags = WNODE_FLAG_TRACED_GUID;
        (*p).Wnode.ClientContext = 1; // reloj QPC
        (*p).LogFileMode = EVENT_TRACE_REAL_TIME_MODE;
        // Que entregue lo que tenga al menos una vez por segundo, aunque el buffer no esté lleno.
        (*p).FlushTimer = 1;
        (*p).LoggerNameOffset = std::mem::size_of::<EVENT_TRACE_PROPERTIES>() as u32;
    }
    p
}

/// Abre la sesión de rastreo y se queda leyendo eventos. Solo vuelve si algo falla.
fn escuchar() -> Result<(), WIN32_ERROR> {
    let mut buffer = vec![0u64; (std::mem::size_of::<EVENT_TRACE_PROPERTIES>() + 512) / 8];
    let nombre = HSTRING::from(crate::identidad::SESION_FPS);
    let nombre = PCWSTR(nombre.as_ptr());
    unsafe {
        // Si quedó abierta de una vez anterior (por ejemplo, si la Mezcladora se cerró de golpe), se cierra.
        let _ = ControlTraceW(
            CONTROLTRACE_HANDLE::default(),
            nombre,
            propiedades(&mut buffer),
            EVENT_TRACE_CONTROL_STOP,
        );

        let mut sesion = CONTROLTRACE_HANDLE::default();
        let error = StartTraceW(&mut sesion, nombre, propiedades(&mut buffer));
        if error != ERROR_SUCCESS {
            return Err(error);
        }
        let error = EnableTraceEx2(
            sesion,
            &DXGI,
            EVENT_CONTROL_CODE_ENABLE_PROVIDER.0,
            TRACE_LEVEL_INFORMATION as u8,
            0,
            0,
            0,
            None,
        );
        if error != ERROR_SUCCESS {
            let _ = ControlTraceW(
                sesion,
                PCWSTR::null(),
                propiedades(&mut buffer),
                EVENT_TRACE_CONTROL_STOP,
            );
            return Err(error);
        }

        let mut archivo = EVENT_TRACE_LOGFILEW {
            LoggerName: PWSTR(nombre.as_ptr() as *mut u16),
            ..Default::default()
        };
        archivo.Anonymous1.ProcessTraceMode =
            PROCESS_TRACE_MODE_REAL_TIME | PROCESS_TRACE_MODE_EVENT_RECORD;
        archivo.Anonymous2.EventRecordCallback = Some(al_evento);
        let lector = OpenTraceW(&mut archivo);
        if lector.Value == u64::MAX {
            let _ = ControlTraceW(
                sesion,
                PCWSTR::null(),
                propiedades(&mut buffer),
                EVENT_TRACE_CONTROL_STOP,
            );
            return Err(WIN32_ERROR(windows::Win32::Foundation::GetLastError().0));
        }
        *ESTADO.lock().unwrap_or_else(|e| e.into_inner()) = EstadoFps::Midiendo;
        // Se queda acá mientras la sesión esté abierta.
        let error = ProcessTrace(&[lector], None, None);
        let _ = CloseTrace(lector);
        let _ = ControlTraceW(
            sesion,
            PCWSTR::null(),
            propiedades(&mut buffer),
            EVENT_TRACE_CONTROL_STOP,
        );
        if error != ERROR_SUCCESS {
            Err(error)
        } else {
            Ok(())
        }
    }
}
