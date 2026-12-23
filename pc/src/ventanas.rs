//! Las ventanas de la primera vez: el aviso antes del Firewall, el número en grande y «Listo».
//!
//! Tienen los colores y la letra de la app del celu. Se dibujan a mano (GDI+ para las formas, GDI para
//! el texto) y los botones son botones de Windows de verdad: andan con el teclado y con lectores de pantalla.

use std::cell::RefCell;
use std::path::PathBuf;
use std::sync::{Arc, Mutex, Once};
use std::time::Duration;

use tokio::sync::Notify;
use windows::Win32::Foundation::{COLORREF, HWND, LPARAM, LRESULT, RECT, SIZE, WPARAM};
use windows::Win32::Graphics::Dwm::{DWMWINDOWATTRIBUTE, DwmSetWindowAttribute};
use windows::Win32::Graphics::Gdi::{
    AddFontMemResourceEx, BeginPaint, CreateFontW, CreateSolidBrush, DeleteObject, EndPaint,
    FONT_CHARSET, FONT_CLIP_PRECISION, FONT_OUTPUT_PRECISION, FONT_QUALITY, FillRect,
    GetTextExtentPoint32W, HDC, HFONT, InvalidateRect, PAINTSTRUCT, SelectObject, SetBkMode,
    SetTextColor, TRANSPARENT, TextOutW,
};
use windows::Win32::Graphics::GdiPlus::{
    DashCapRound, FillModeAlternate, GdipAddPathArc, GdipClosePathFigure, GdipCreateFromHDC,
    GdipCreatePath, GdipCreatePen1, GdipCreateSolidFill, GdipDeleteBrush, GdipDeleteGraphics,
    GdipDeletePath, GdipDeletePen, GdipDrawLines, GdipDrawPath, GdipFillPath,
    GdipSetPenLineCap197819, GdipSetPenLineJoin, GdipSetSmoothingMode, GdiplusStartup,
    GdiplusStartupInput, GpGraphics, GpPath, GpPen, LineCapRound, LineJoinRound, PointF,
    SmoothingModeAntiAlias, UnitPixel,
};
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::UI::Controls::{DRAWITEMSTRUCT, ODS_FOCUS, ODS_NOFOCUSRECT, ODS_SELECTED};
use windows::Win32::UI::HiDpi::{
    AdjustWindowRectExForDpi, DPI_AWARENESS_CONTEXT_SYSTEM_AWARE, GetDpiForSystem,
    SetThreadDpiAwarenessContext,
};
use windows::Win32::UI::Input::KeyboardAndMouse::SetFocus;
use windows::Win32::UI::WindowsAndMessaging::{
    BS_OWNERDRAW, CreateWindowExW, DefWindowProcW, DestroyWindow, DispatchMessageW, GetClientRect,
    GetMessageW, HMENU, HWND_NOTOPMOST, HWND_TOPMOST, IDC_ARROW, IsDialogMessageW, LoadCursorW,
    LoadIconW, MSG, PostMessageW, PostQuitMessage, RegisterClassW, SPI_GETWORKAREA, SW_SHOW,
    SW_SHOWNOACTIVATE, SWP_NOMOVE, SWP_NOSIZE, SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS,
    SetForegroundWindow, SetWindowPos, SetWindowTextW, ShowWindow, SystemParametersInfoW,
    TranslateMessage, WINDOW_EX_STYLE, WINDOW_STYLE, WM_APP, WM_CLOSE, WM_COMMAND, WM_DESTROY,
    WM_DRAWITEM, WM_ERASEBKGND, WM_PAINT, WNDCLASSW, WS_CAPTION, WS_CHILD, WS_CLIPCHILDREN,
    WS_OVERLAPPED, WS_SYSMENU, WS_TABSTOP, WS_VISIBLE,
};
use windows::core::{BOOL, HSTRING, PCWSTR, w};

use crate::anuncio;
use crate::config;
use crate::identidad;
use crate::servidor::Avisos;

// Los colores de la app del celu (tema oscuro), en 0xRRGGBB.
const FONDO: u32 = 0x0E1B22;
const TEXTO: u32 = 0xEAF4F4;
const SUAVE: u32 = 0x9DB5BB;
const PANEL: u32 = 0x17282F;
const CABECERA: u32 = 0x17444B;
const ACENTO: u32 = 0x8FE0CF;
const BORDE: u32 = 0x4E6C76;

/// El tamaño de adentro de la ventana, en puntos (se agranda según la escala de Windows).
const ANCHO: i32 = 640;
const ALTO: i32 = 416;

const ID_PRINCIPAL: usize = 1; // IDOK: Enter
const ID_CERRAR: usize = 2; // IDCANCEL: Escape
const ID_NO_FUI: usize = 101;

/// El código estaba bien: la ventana del número pasa a ser la de «Listo».
const WM_LISTO: u32 = WM_APP + 30;

#[derive(Clone)]
enum Vista {
    /// Antes de que Windows pregunte por el Firewall.
    Firewall,
    /// Después: falta el celu.
    Seguir { direccion: Option<String> },
    /// El número para escribir en el celu.
    Codigo { codigo: String, celu: String },
    /// Emparejado.
    Listo { arranca_sola: bool },
}

struct Boton {
    id: usize,
    texto: &'static str,
    principal: bool,
    /// x, y, ancho y alto, en puntos.
    lugar: (i32, i32, i32, i32),
}

impl Vista {
    fn titulo(&self) -> String {
        let que = match self {
            Vista::Firewall => "Windows te va a preguntar algo",
            Vista::Seguir { .. } => "seguí en el celular",
            Vista::Codigo { .. } => "escribí este número en el celular",
            Vista::Listo { .. } => "listo",
        };
        format!("{}: {que}", identidad::NOMBRE)
    }

    fn botones(&self) -> Vec<Boton> {
        let b = |id, texto, principal, lugar| Boton { id, texto, principal, lugar };
        match self {
            Vista::Firewall => vec![b(ID_PRINCIPAL, "Entendido, seguir", true, (36, 292, 222, 60))],
            Vista::Seguir { .. } => vec![b(ID_CERRAR, "Cerrar", true, (240, 324, 160, 56))],
            Vista::Codigo { .. } => vec![b(ID_NO_FUI, "No fui yo, cancelar", false, (210, 322, 220, 52))],
            Vista::Listo { .. } => vec![b(ID_CERRAR, "Cerrar", true, (240, 268, 160, 56))],
        }
    }
}

struct Estado {
    vista: Vista,
    escala: f32,
    botones: Vec<HWND>,
    cancelar: Option<Arc<Notify>>,
    letras: Letras,
}

thread_local! {
    static ESTADO: RefCell<Option<Estado>> = const { RefCell::new(None) };
}

/// La ventana abierta para emparejar (o la de «seguí en el celular»), y qué pedido la abrió.
static ABIERTA: Mutex<(u64, Option<isize>)> = Mutex::new((0, None));

/// Empieza un turno nuevo y devuelve la ventana que había, para cerrarla o cambiarla.
fn nuevo_turno() -> (u64, Option<HWND>) {
    let mut abierta = ABIERTA.lock().unwrap_or_else(|e| e.into_inner());
    abierta.0 += 1;
    (abierta.0, abierta.1.take().map(|h| HWND(h as *mut _)))
}

fn cerrar(ventana: Option<HWND>) {
    if let Some(v) = ventana {
        unsafe {
            let _ = PostMessageW(Some(v), WM_CLOSE, WPARAM(0), LPARAM(0));
        }
    }
}

/// Abre una ventana en su propio hilo, sin frenar al programa.
fn abrir(turno: u64, vista: Vista, cancelar: Option<Arc<Notify>>, demora: Duration) {
    let _ = std::thread::Builder::new()
        .name("ventana".into())
        .spawn(move || {
            std::thread::sleep(demora);
            correr(vista, cancelar, Some(turno));
        });
}

/// Se queda hasta que la persona toque «Entendido» (o cierre la ventana).
pub fn avisar_del_firewall() {
    // En un hilo aparte: así este no se queda con la escala de pantalla de la ventana.
    let _ = std::thread::spawn(|| correr(Vista::Firewall, None, None)).join();
}

/// En una PC nueva, después del aviso: qué hacer ahora. Sale abajo, cerca del reloj y sin ponerse
/// adelante, para no tapar el cartel del Firewall.
pub fn seguir_en_el_celu() {
    let (turno, anterior) = nuevo_turno();
    cerrar(anterior);
    let direccion = anuncio::ip_local().map(|ip| identidad::direccion(&ip.to_string()));
    abrir(turno, Vista::Seguir { direccion }, None, Duration::from_millis(400));
}

/// Lo que se ve en la PC mientras un celu se empareja.
pub struct AvisosWindows {
    pub carpeta: PathBuf,
    pub cancelar: Arc<Notify>,
}

impl Avisos for AvisosWindows {
    fn mostrar_codigo(&self, codigo: &str, celu: &str) {
        let (turno, anterior) = nuevo_turno();
        cerrar(anterior);
        let vista = Vista::Codigo {
            codigo: codigo.to_string(),
            celu: celu.to_string(),
        };
        abrir(turno, vista, Some(self.cancelar.clone()), Duration::ZERO);
    }

    fn cerrar_codigo(&self) {
        cerrar(nuevo_turno().1);
    }

    fn emparejado(&self, _celu: &str) {
        let arranca_sola = config::cargar(&self.carpeta).iniciar_con_windows;
        let (turno, ventana) = nuevo_turno();
        let cambiada = ventana.is_some_and(|v| unsafe {
            PostMessageW(Some(v), WM_LISTO, WPARAM(usize::from(arranca_sola)), LPARAM(0)).is_ok()
        });
        if !cambiada {
            // Habían cerrado la del número: se abre una nueva, que no depende de este turno.
            let _ = turno;
            let _ = std::thread::Builder::new()
                .name("ventana".into())
                .spawn(move || correr(Vista::Listo { arranca_sola }, None, None));
        }
    }
}

/// `mezcladora.exe --mostrar codigo`: abre una ventana suelta, para mirarla (solo en la versión de prueba).
#[cfg(feature = "prueba")]
pub fn mostrar_para_probar() -> bool {
    let argumentos: Vec<String> = std::env::args().collect();
    let Some(cual) = argumentos.iter().position(|a| a == "--mostrar").and_then(|i| argumentos.get(i + 1)) else {
        return false;
    };
    let vista = match cual.as_str() {
        "firewall" => Vista::Firewall,
        "seguir" => Vista::Seguir { direccion: Some(identidad::direccion("192.168.0.10")) },
        "listo" => Vista::Listo { arranca_sola: true },
        _ => Vista::Codigo { codigo: "4827".into(), celu: "Moto de Josué".into() },
    };
    correr(vista, None, None);
    true
}

// ---- La ventana ----

fn correr(vista: Vista, cancelar: Option<Arc<Notify>>, turno: Option<u64>) {
    unsafe {
        let _ = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_SYSTEM_AWARE);
        preparar_dibujo();
        let dpi = GetDpiForSystem().max(96);
        let escala = dpi as f32 / 96.0;
        let instancia = GetModuleHandleW(None).unwrap_or_default();
        let clase = w!("MezcladoraVentana");
        let registro = WNDCLASSW {
            lpfnWndProc: Some(procedimiento),
            hInstance: instancia.into(),
            hIcon: LoadIconW(Some(instancia.into()), PCWSTR(1 as *const u16)).unwrap_or_default(),
            hCursor: LoadCursorW(None, IDC_ARROW).unwrap_or_default(),
            lpszClassName: clase,
            ..Default::default()
        };
        RegisterClassW(&registro);

        let estilo = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_CLIPCHILDREN;
        let mut marco = RECT {
            left: 0,
            top: 0,
            right: (ANCHO as f32 * escala) as i32,
            bottom: (ALTO as f32 * escala) as i32,
        };
        let _ = AdjustWindowRectExForDpi(&mut marco, estilo, false, WINDOW_EX_STYLE::default(), dpi);
        let (ancho, alto) = (marco.right - marco.left, marco.bottom - marco.top);
        let mut libre = RECT::default();
        let _ = SystemParametersInfoW(
            SPI_GETWORKAREA,
            0,
            Some(&mut libre as *mut RECT as *mut _),
            SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0),
        );
        let al_costado = matches!(vista, Vista::Seguir { .. });
        let margen = (16.0 * escala) as i32;
        let (x, y) = if al_costado {
            (libre.right - ancho - margen, libre.bottom - alto - margen)
        } else {
            (
                libre.left + (libre.right - libre.left - ancho) / 2,
                libre.top + (libre.bottom - libre.top - alto) / 2,
            )
        };

        let Ok(ventana) = CreateWindowExW(
            WINDOW_EX_STYLE::default(),
            clase,
            &HSTRING::from(vista.titulo()),
            estilo,
            x.max(libre.left),
            y.max(libre.top),
            ancho,
            alto,
            None,
            None,
            Some(instancia.into()),
            None,
        ) else {
            return;
        };
        pintar_marco(ventana);
        let numero = matches!(vista, Vista::Codigo { .. });
        ESTADO.with(|e| {
            *e.borrow_mut() = Some(Estado {
                vista,
                escala,
                botones: Vec::new(),
                cancelar,
                letras: Letras::default(),
            });
        });
        poner_botones(ventana);

        // Si en el medio ya se terminó el emparejamiento, esta ventana llega tarde.
        let vigente = turno.is_none_or(|t| {
            let mut abierta = ABIERTA.lock().unwrap_or_else(|e| e.into_inner());
            if abierta.0 == t {
                abierta.1 = Some(ventana.0 as isize);
                true
            } else {
                false
            }
        });
        if vigente {
            if numero {
                // Por encima de todo: quien está con el celu en la mano tiene que verlo.
                let _ = SetWindowPos(ventana, Some(HWND_TOPMOST), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE);
            }
            if al_costado {
                let _ = ShowWindow(ventana, SW_SHOWNOACTIVATE);
            } else {
                let _ = ShowWindow(ventana, SW_SHOW);
                let _ = SetForegroundWindow(ventana);
            }
        } else {
            let _ = DestroyWindow(ventana);
        }

        let mut mensaje = MSG::default();
        while GetMessageW(&mut mensaje, None, 0, 0).as_bool() {
            if !IsDialogMessageW(ventana, &mensaje).as_bool() {
                let _ = TranslateMessage(&mensaje);
                DispatchMessageW(&mensaje);
            }
        }
        // Al soltar el estado se borran las letras.
        ESTADO.with(|e| e.borrow_mut().take());
    }
}

/// La barra de arriba, del color de la ventana (en Windows 10 queda oscura y nada más).
fn pintar_marco(ventana: HWND) {
    const MODO_OSCURO: DWMWINDOWATTRIBUTE = DWMWINDOWATTRIBUTE(20);
    const COLOR_BARRA: DWMWINDOWATTRIBUTE = DWMWINDOWATTRIBUTE(35);
    const COLOR_TITULO: DWMWINDOWATTRIBUTE = DWMWINDOWATTRIBUTE(36);
    let si = BOOL(1);
    let barra = color(PANEL);
    let titulo = color(TEXTO);
    unsafe {
        let _ = DwmSetWindowAttribute(ventana, MODO_OSCURO, &si as *const _ as *const _, 4);
        let _ = DwmSetWindowAttribute(ventana, COLOR_BARRA, &barra as *const _ as *const _, 4);
        let _ = DwmSetWindowAttribute(ventana, COLOR_TITULO, &titulo as *const _ as *const _, 4);
    }
}

fn poner_botones(ventana: HWND) {
    let Some((vista, escala, viejos)) = ESTADO.with(|e| {
        e.borrow_mut()
            .as_mut()
            .map(|e| (e.vista.clone(), e.escala, std::mem::take(&mut e.botones)))
    }) else {
        return;
    };
    let p = |n: i32| (n as f32 * escala).round() as i32;
    let mut nuevos = Vec::new();
    unsafe {
        for viejo in viejos {
            let _ = DestroyWindow(viejo);
        }
        let instancia = GetModuleHandleW(None).unwrap_or_default();
        for b in vista.botones() {
            let (x, y, ancho, alto) = b.lugar;
            if let Ok(h) = CreateWindowExW(
                WINDOW_EX_STYLE::default(),
                w!("BUTTON"),
                &HSTRING::from(b.texto),
                WINDOW_STYLE(WS_CHILD.0 | WS_VISIBLE.0 | WS_TABSTOP.0 | BS_OWNERDRAW as u32),
                p(x),
                p(y),
                p(ancho),
                p(alto),
                Some(ventana),
                Some(HMENU(b.id as *mut _)),
                Some(instancia.into()),
                None,
            ) {
                // «No fui yo» no recibe el foco: una tecla suelta no puede cancelar.
                if b.principal {
                    let _ = SetFocus(Some(h));
                }
                nuevos.push(h);
            }
        }
    }
    ESTADO.with(|e| {
        if let Some(e) = e.borrow_mut().as_mut() {
            e.botones = nuevos;
        }
    });
}

unsafe extern "system" fn procedimiento(ventana: HWND, mensaje: u32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    match mensaje {
        WM_ERASEBKGND => LRESULT(1),
        WM_PAINT => {
            let mut pintura = PAINTSTRUCT::default();
            unsafe {
                let hdc = BeginPaint(ventana, &mut pintura);
                ESTADO.with(|e| {
                    if let Some(e) = e.borrow_mut().as_mut() {
                        let mut zona = RECT::default();
                        let _ = GetClientRect(ventana, &mut zona);
                        dibujar(hdc, zona, e);
                    }
                });
                let _ = EndPaint(ventana, &pintura);
            }
            LRESULT(0)
        }
        WM_DRAWITEM => {
            let item = unsafe { &*(lparam.0 as *const DRAWITEMSTRUCT) };
            ESTADO.with(|e| {
                if let Some(e) = e.borrow_mut().as_mut() {
                    dibujar_boton(item, e);
                }
            });
            LRESULT(1)
        }
        WM_COMMAND => {
            match wparam.0 & 0xffff {
                ID_PRINCIPAL | ID_CERRAR => {
                    // Con el número a la vista, Enter y Escape no hacen nada: se cierra con la cruz.
                    let numero = ESTADO.with(|e| {
                        matches!(e.borrow().as_ref().map(|e| &e.vista), Some(Vista::Codigo { .. }))
                    });
                    if !numero {
                        unsafe {
                            let _ = DestroyWindow(ventana);
                        }
                    }
                }
                ID_NO_FUI => {
                    if let Some(c) = ESTADO.with(|e| e.borrow().as_ref().and_then(|e| e.cancelar.clone())) {
                        c.notify_waiters();
                    }
                    unsafe {
                        let _ = DestroyWindow(ventana);
                    }
                }
                _ => {}
            }
            LRESULT(0)
        }
        WM_LISTO => {
            let vista = Vista::Listo { arranca_sola: wparam.0 != 0 };
            let titulo = HSTRING::from(vista.titulo());
            ESTADO.with(|e| {
                if let Some(e) = e.borrow_mut().as_mut() {
                    e.vista = vista;
                }
            });
            poner_botones(ventana);
            unsafe {
                let _ = SetWindowTextW(ventana, &titulo);
                let _ = SetWindowPos(ventana, Some(HWND_NOTOPMOST), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE);
                let _ = InvalidateRect(Some(ventana), None, false);
            }
            LRESULT(0)
        }
        WM_CLOSE => {
            unsafe {
                let _ = DestroyWindow(ventana);
            }
            LRESULT(0)
        }
        WM_DESTROY => {
            let mut abierta = ABIERTA.lock().unwrap_or_else(|e| e.into_inner());
            if abierta.1 == Some(ventana.0 as isize) {
                abierta.1 = None;
            }
            drop(abierta);
            unsafe { PostQuitMessage(0) };
            LRESULT(0)
        }
        _ => unsafe { DefWindowProcW(ventana, mensaje, wparam, lparam) },
    }
}

// ---- Dibujar ----

#[derive(Clone, Copy, PartialEq, Eq, Hash)]
enum Peso {
    Normal,
    Medio,
    Semi,
    Negra,
}

/// Las letras creadas para esta ventana, por tamaño y peso.
#[derive(Default)]
struct Letras(std::collections::HashMap<(i32, Peso), HFONT>);

impl Letras {
    fn pedir(&mut self, pixeles: i32, peso: Peso) -> HFONT {
        *self.0.entry((pixeles, peso)).or_insert_with(|| {
            let (familia, grosor) = match peso {
                Peso::Normal => (w!("Rubik"), 400),
                Peso::Medio => (w!("Rubik Medium"), 400),
                Peso::Semi => (w!("Rubik SemiBold"), 400),
                Peso::Negra => (w!("Rubik"), 700),
            };
            unsafe {
                CreateFontW(
                    -pixeles,
                    0,
                    0,
                    0,
                    grosor,
                    0,
                    0,
                    0,
                    FONT_CHARSET(1),
                    FONT_OUTPUT_PRECISION(0),
                    FONT_CLIP_PRECISION(0),
                    FONT_QUALITY(5), // CLEARTYPE_QUALITY
                    0,
                    familia,
                )
            }
        })
    }
}

impl Drop for Letras {
    fn drop(&mut self) {
        for letra in self.0.values() {
            unsafe {
                let _ = DeleteObject((*letra).into());
            }
        }
    }
}

/// Carga la letra Rubik (viene adentro del .exe) y GDI+, una sola vez.
fn preparar_dibujo() {
    static UNA_VEZ: Once = Once::new();
    UNA_VEZ.call_once(|| {
        let letras: [&[u8]; 4] = [
            include_bytes!("../assets/letra/rubik_regular.ttf"),
            include_bytes!("../assets/letra/rubik_media.ttf"),
            include_bytes!("../assets/letra/rubik_seminegra.ttf"),
            include_bytes!("../assets/letra/rubik_negra.ttf"),
        ];
        unsafe {
            for letra in letras {
                let mut cuantas = 0u32;
                let _ = AddFontMemResourceEx(letra.as_ptr() as *const _, letra.len() as u32, None, &mut cuantas);
            }
            let mut ficha = 0usize;
            let entrada = GdiplusStartupInput {
                GdiplusVersion: 1,
                ..Default::default()
            };
            let _ = GdiplusStartup(&mut ficha, &entrada, std::ptr::null_mut());
        }
    });
}

fn color(rgb: u32) -> COLORREF {
    COLORREF(((rgb & 0xff) << 16) | (rgb & 0xff00) | (rgb >> 16))
}

const fn opaco(rgb: u32) -> u32 {
    0xff00_0000 | rgb
}

#[derive(Clone, Copy, PartialEq)]
enum Lado {
    Izquierda,
    Centro,
}

struct Lienzo<'a> {
    hdc: HDC,
    g: *mut GpGraphics,
    escala: f32,
    letras: &'a mut Letras,
}

impl<'a> Lienzo<'a> {
    fn nuevo(hdc: HDC, escala: f32, letras: &'a mut Letras) -> Self {
        let mut g = std::ptr::null_mut();
        unsafe {
            GdipCreateFromHDC(hdc, &mut g);
            GdipSetSmoothingMode(g, SmoothingModeAntiAlias);
            SetBkMode(hdc, TRANSPARENT);
        }
        Self { hdc, g, escala, letras }
    }

    fn redondeado(&self, (x, y, ancho, alto): (f32, f32, f32, f32), radio: f32, relleno: Option<u32>, borde: Option<(u32, f32)>) {
        let e = self.escala;
        // El borde va por adentro, como en el celu.
        let adentro = borde.map_or(0.0, |(_, grosor)| grosor / 2.0);
        let (x, y) = ((x + adentro) * e, (y + adentro) * e);
        let (ancho, alto) = ((ancho - adentro * 2.0) * e, (alto - adentro * 2.0) * e);
        let d = (radio * 2.0 * e).min(ancho).min(alto);
        unsafe {
            let mut camino: *mut GpPath = std::ptr::null_mut();
            GdipCreatePath(FillModeAlternate, &mut camino);
            GdipAddPathArc(camino, x, y, d, d, 180.0, 90.0);
            GdipAddPathArc(camino, x + ancho - d, y, d, d, 270.0, 90.0);
            GdipAddPathArc(camino, x + ancho - d, y + alto - d, d, d, 0.0, 90.0);
            GdipAddPathArc(camino, x, y + alto - d, d, d, 90.0, 90.0);
            GdipClosePathFigure(camino);
            if let Some(rgb) = relleno {
                let mut pincel = std::ptr::null_mut();
                GdipCreateSolidFill(opaco(rgb), &mut pincel);
                GdipFillPath(self.g, pincel as *mut _, camino);
                GdipDeleteBrush(pincel as *mut _);
            }
            if let Some((rgb, grosor)) = borde {
                let mut lapiz: *mut GpPen = std::ptr::null_mut();
                GdipCreatePen1(opaco(rgb), grosor * e, UnitPixel, &mut lapiz);
                GdipDrawPath(self.g, lapiz, camino);
                GdipDeletePen(lapiz);
            }
            GdipDeletePath(camino);
        }
    }

    /// Un trazo de un ícono de 24 × 24 puesto en `(x, y)` con ese tamaño.
    fn trazo(&self, (x, y, lado): (f32, f32, f32), puntos: &[(f32, f32)], rgb: u32, grosor: f32) {
        let f = lado / 24.0 * self.escala;
        let puntos: Vec<PointF> = puntos
            .iter()
            .map(|(px, py)| PointF {
                X: x * self.escala + px * f,
                Y: y * self.escala + py * f,
            })
            .collect();
        unsafe {
            let mut lapiz: *mut GpPen = std::ptr::null_mut();
            GdipCreatePen1(opaco(rgb), grosor * f, UnitPixel, &mut lapiz);
            GdipSetPenLineCap197819(lapiz, LineCapRound, LineCapRound, DashCapRound);
            GdipSetPenLineJoin(lapiz, LineJoinRound);
            GdipDrawLines(self.g, lapiz, puntos.as_ptr(), puntos.len() as i32);
            GdipDeletePen(lapiz);
        }
    }

    fn monitor(&self, x: f32, y: f32, lado: f32) {
        let u = lado / 24.0;
        self.redondeado((x + 2.0 * u, y + 3.0 * u, 20.0 * u, 14.0 * u), 3.0 * u, None, Some((TEXTO, 2.0 * u)));
        self.trazo((x, y, lado), &[(8.0, 20.0), (16.0, 20.0)], TEXTO, 2.0);
        self.trazo((x, y, lado), &[(12.0, 16.0), (12.0, 20.0)], TEXTO, 2.0);
    }

    fn celular(&self, x: f32, y: f32, lado: f32) {
        let u = lado / 24.0;
        self.redondeado((x + 6.0 * u, y + 1.5 * u, 12.0 * u, 21.0 * u), 3.5 * u, None, Some((TEXTO, 2.0 * u)));
        self.trazo((x, y, lado), &[(11.0, 18.5), (13.0, 18.5)], TEXTO, 2.0);
    }

    fn consola(&self, x: f32, y: f32, lado: f32, rgb: u32) {
        for cx in [5.0, 12.0, 19.0] {
            self.trazo((x, y, lado), &[(cx, 4.0), (cx, 20.0)], rgb, 2.0);
        }
        for (cx, cy) in [(5.0, 15.0), (12.0, 8.0), (19.0, 12.0)] {
            self.trazo((x, y, lado), &[(cx - 2.0, cy), (cx + 2.0, cy)], rgb, 3.4);
        }
    }

    fn medir(&self, texto: &str) -> SIZE {
        let letras: Vec<u16> = texto.encode_utf16().collect();
        let mut medida = SIZE::default();
        unsafe {
            let _ = GetTextExtentPoint32W(self.hdc, &letras, &mut medida);
        }
        medida
    }

    /// Escribe el texto en renglones de `ancho` como mucho y devuelve dónde termina, en puntos.
    #[allow(clippy::too_many_arguments)]
    fn texto(&mut self, texto: &str, x: f32, y: f32, ancho: f32, tamano: f32, renglon: f32, peso: Peso, rgb: u32, lado: Lado) -> f32 {
        let e = self.escala;
        let letra = self.letras.pedir((tamano * e).round() as i32, peso);
        unsafe {
            let anterior = SelectObject(self.hdc, letra.into());
            SetTextColor(self.hdc, color(rgb));
            let tope = (ancho * e) as i32;
            let mut renglones: Vec<String> = Vec::new();
            for parrafo in texto.split('\n') {
                let mut actual = String::new();
                for palabra in parrafo.split(' ') {
                    let probar = if actual.is_empty() {
                        palabra.to_string()
                    } else {
                        format!("{actual} {palabra}")
                    };
                    if !actual.is_empty() && self.medir(&probar).cx > tope {
                        renglones.push(std::mem::replace(&mut actual, palabra.to_string()));
                    } else {
                        actual = probar;
                    }
                }
                renglones.push(actual);
            }
            let mut arriba = y;
            for r in &renglones {
                let medida = self.medir(r);
                let px = match lado {
                    Lado::Izquierda => x * e,
                    Lado::Centro => x * e + (ancho * e - medida.cx as f32) / 2.0,
                };
                // La letra va centrada en el alto de su renglón.
                let py = arriba * e + (renglon * e - medida.cy as f32) / 2.0;
                let letras: Vec<u16> = r.encode_utf16().collect();
                let _ = TextOutW(self.hdc, px.round() as i32, py.round() as i32, &letras);
                arriba += renglon;
            }
            SelectObject(self.hdc, anterior);
            arriba
        }
    }
}

impl Drop for Lienzo<'_> {
    fn drop(&mut self) {
        unsafe {
            GdipDeleteGraphics(self.g);
        }
    }
}

fn llenar(hdc: HDC, zona: RECT, rgb: u32) {
    unsafe {
        let pincel = CreateSolidBrush(color(rgb));
        FillRect(hdc, &zona, pincel);
        let _ = DeleteObject(pincel.into());
    }
}

fn dibujar(hdc: HDC, zona: RECT, estado: &mut Estado) {
    use Lado::{Centro, Izquierda};
    llenar(hdc, zona, FONDO);
    let ancho = ANCHO as f32;
    if let Vista::Listo { .. } = estado.vista {
        let alto = (48.0 * estado.escala) as i32;
        let barra = RECT { top: zona.bottom - alto, ..zona };
        llenar(hdc, barra, CABECERA);
    }
    let mut l = Lienzo::nuevo(hdc, estado.escala, &mut estado.letras);
    match &estado.vista {
        Vista::Firewall => {
            let y = l.texto("Windows te va a preguntar algo", 36.0, 74.0, 300.0, 30.0, 35.0, Peso::Negra, TEXTO, Izquierda);
            l.texto(
                "Quiere saber si la Mezcladora puede usar tu Wi-Fi. Si no aceptás, el celular no encuentra esta PC.",
                36.0,
                y + 16.0,
                300.0,
                18.0,
                25.0,
                Peso::Normal,
                SUAVE,
                Izquierda,
            );
            // Cómo es el cartel que va a aparecer.
            l.redondeado((368.0, 104.0, 236.0, 208.0), 22.0, Some(CABECERA), None);
            let y = l.texto("Cuando aparezca el cartel del Firewall:", 388.0, 126.0, 196.0, 16.0, 22.0, Peso::Normal, TEXTO, Izquierda);
            let casilla = y + 16.0;
            l.redondeado((388.0, casilla, 28.0, 28.0), 7.0, Some(ACENTO), None);
            l.trazo((391.0, casilla + 3.0, 22.0), &[(5.0, 12.5), (9.5, 17.0), (19.0, 7.5)], FONDO, 2.4);
            l.texto("Redes privadas", 426.0, casilla, 160.0, 18.0, 28.0, Peso::Semi, TEXTO, Izquierda);
            let boton = casilla + 44.0;
            l.redondeado((388.0, boton, 196.0, 48.0), 10.0, Some(FONDO), Some((ACENTO, 3.0)));
            l.texto("Permitir", 388.0, boton, 196.0, 18.0, 48.0, Peso::Semi, TEXTO, Centro);
        }
        Vista::Seguir { direccion } => {
            l.celular((ancho - 72.0) / 2.0, 42.0, 72.0);
            let y = l.texto("Ahora seguí en el celular", 40.0, 134.0, ancho - 80.0, 30.0, 36.0, Peso::Negra, TEXTO, Centro);
            let y = l.texto(
                "Abrí la Mezcladora en el celular, con el mismo Wi-Fi que esta PC. Cuando la encuentre, acá aparece un número.",
                60.0,
                y + 10.0,
                ancho - 120.0,
                18.0,
                25.0,
                Peso::Normal,
                SUAVE,
                Centro,
            );
            if let Some(d) = direccion {
                l.texto(
                    &format!("Si no la encuentra, escribí esto en el celular: {d}"),
                    40.0,
                    y + 14.0,
                    ancho - 80.0,
                    16.0,
                    22.0,
                    Peso::Medio,
                    TEXTO,
                    Centro,
                );
            }
        }
        Vista::Codigo { codigo, celu } => {
            l.texto("Escribí este número en el celular", 30.0, 48.0, ancho - 60.0, 30.0, 36.0, Peso::Negra, TEXTO, Centro);
            let cifras: Vec<char> = codigo.chars().collect();
            let total = cifras.len() as f32 * 92.0 + (cifras.len().saturating_sub(1)) as f32 * 14.0;
            let mut x = (ancho - total) / 2.0;
            for c in cifras {
                l.redondeado((x, 116.0, 92.0, 116.0), 24.0, Some(CABECERA), None);
                l.texto(&c.to_string(), x, 116.0, 92.0, 68.0, 116.0, Peso::Negra, TEXTO, Centro);
                x += 106.0;
            }
            l.texto(&format!("Lo pide el celular «{celu}»."), 40.0, 262.0, ancho - 80.0, 17.0, 24.0, Peso::Normal, SUAVE, Centro);
        }
        Vista::Listo { arranca_sola } => {
            let medio = ancho / 2.0;
            l.celular(medio - 102.0, 36.0, 56.0);
            l.redondeado((medio - 35.0, 61.0, 70.0, 6.0), 3.0, Some(ACENTO), None);
            l.monitor(medio + 44.0, 34.0, 60.0);
            let y = l.texto("Listo, ya podés usar el celular", 30.0, 112.0, ancho - 60.0, 32.0, 38.0, Peso::Negra, TEXTO, Centro);
            let explica = if *arranca_sola {
                "Esta ventana no hace falta más. La Mezcladora queda al lado del reloj y se abre sola cuando prendés la PC."
            } else {
                "Esta ventana no hace falta más. La Mezcladora sigue andando y queda al lado del reloj."
            };
            l.texto(explica, 60.0, y + 14.0, ancho - 120.0, 18.0, 25.0, Peso::Normal, SUAVE, Centro);
            // Una barra de tareas de mentira, con el ícono en su lugar.
            let barra = (ALTO - 48) as f32;
            l.texto("Está acá", 430.0, barra, 80.0, 15.0, 48.0, Peso::Medio, TEXTO, Izquierda);
            l.redondeado((510.0, barra + 6.0, 36.0, 36.0), 10.0, Some(ACENTO), None);
            l.consola(517.0, barra + 13.0, 22.0, FONDO);
            l.texto("19:17", 562.0, barra, 60.0, 15.0, 48.0, Peso::Normal, TEXTO, Izquierda);
        }
    }
}

fn dibujar_boton(item: &DRAWITEMSTRUCT, estado: &mut Estado) {
    let id = item.CtlID as usize;
    let Some(boton) = estado.vista.botones().into_iter().find(|b| b.id == id) else {
        return;
    };
    llenar(item.hDC, item.rcItem, FONDO);
    let (_, _, ancho, alto) = boton.lugar;
    let zona = (0.0, 0.0, ancho as f32, alto as f32);
    let apretado = item.itemState.0 & ODS_SELECTED.0 != 0;
    let con_foco = item.itemState.0 & ODS_FOCUS.0 != 0 && item.itemState.0 & ODS_NOFOCUSRECT.0 == 0;
    let mut l = Lienzo::nuevo(item.hDC, estado.escala, &mut estado.letras);
    let (tinta, tamano, peso) = if boton.principal {
        l.redondeado(zona, 18.0, Some(if apretado { 0x74C9B7 } else { ACENTO }), None);
        if con_foco {
            l.redondeado((4.0, 4.0, zona.2 - 8.0, zona.3 - 8.0), 14.0, None, Some((FONDO, 2.0)));
        }
        (FONDO, 19.0, Peso::Semi)
    } else {
        let borde = if con_foco { ACENTO } else { BORDE };
        l.redondeado(zona, 18.0, apretado.then_some(PANEL), Some((borde, 2.0)));
        (TEXTO, 17.0, Peso::Medio)
    };
    l.texto(boton.texto, 0.0, 0.0, ancho as f32, tamano, alto as f32, peso, tinta, Lado::Centro);
}
