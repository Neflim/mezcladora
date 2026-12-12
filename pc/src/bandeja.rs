//! El ícono al lado del reloj, con su menú.

use std::path::PathBuf;
use std::sync::{Arc, Mutex, OnceLock};

use windows::Win32::Foundation::{HWND, LPARAM, LRESULT, POINT, WPARAM};
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::UI::Shell::{
    NIF_ICON, NIF_MESSAGE, NIF_TIP, NIM_ADD, NIM_DELETE, NOTIFYICONDATAW, Shell_NotifyIconW,
};
use windows::Win32::UI::WindowsAndMessaging::{
    AppendMenuW, CreatePopupMenu, CreateWindowExW, DefWindowProcW, DestroyMenu, DestroyWindow,
    DispatchMessageW, GetCursorPos, GetMessageW, GetSystemMetrics, HICON, IDYES, IMAGE_ICON,
    LR_DEFAULTCOLOR, LoadImageW, MB_ICONQUESTION, MB_YESNO, MENU_ITEM_FLAGS, MF_CHECKED,
    MF_ENABLED, MF_GRAYED, MF_SEPARATOR, MF_STRING, MF_UNCHECKED, MSG, MessageBoxW, PostMessageW,
    PostQuitMessage, RegisterClassW, RegisterWindowMessageW, SM_CXSMICON, SetForegroundWindow,
    TPM_NONOTIFY, TPM_RETURNCMD, TPM_RIGHTBUTTON, TrackPopupMenu, TranslateMessage,
    WINDOW_EX_STYLE, WINDOW_STYLE, WM_APP, WM_DESTROY, WM_LBUTTONUP, WM_NULL, WM_RBUTTONUP,
    WNDCLASSW,
};
use windows::core::{HSTRING, PCWSTR, w};

use crate::config;
use crate::emparejar::Emparejados;
use crate::sistema;

pub struct Datos {
    pub ip: String,
    pub emparejados: Arc<Mutex<Emparejados>>,
    pub carpeta: PathBuf,
}

static DATOS: OnceLock<Datos> = OnceLock::new();
/// Mensaje que manda Windows cuando se reinicia la barra de tareas: hay que volver a poner el ícono.
static BARRA_REINICIADA: OnceLock<u32> = OnceLock::new();

const AVISO_ICONO: u32 = WM_APP + 1;
const MENU_INICIO: usize = 10;
const MENU_OLVIDAR: usize = 11;
const MENU_SALIR: usize = 12;

/// Muestra el ícono y atiende su menú. Vuelve cuando se elige «Salir».
pub fn correr(datos: Datos) {
    let _ = DATOS.set(datos);
    unsafe {
        let instancia = GetModuleHandleW(None).unwrap_or_default();
        let clase = w!("MezcladoraBandeja");
        let registro = WNDCLASSW {
            lpfnWndProc: Some(procedimiento),
            hInstance: instancia.into(),
            lpszClassName: clase,
            ..Default::default()
        };
        RegisterClassW(&registro);
        // Una ventana invisible: solo sirve para recibir los clics del ícono.
        let Ok(ventana) = CreateWindowExW(
            WINDOW_EX_STYLE::default(),
            clase,
            w!("Mezcladora"),
            WINDOW_STYLE::default(),
            0,
            0,
            0,
            0,
            None,
            None,
            Some(instancia.into()),
            None,
        ) else {
            return;
        };
        let _ = BARRA_REINICIADA.set(RegisterWindowMessageW(w!("TaskbarCreated")));
        poner_icono(ventana);

        let mut mensaje = MSG::default();
        while GetMessageW(&mut mensaje, None, 0, 0).as_bool() {
            let _ = TranslateMessage(&mensaje);
            DispatchMessageW(&mensaje);
        }
    }
}

fn datos_icono(ventana: HWND) -> NOTIFYICONDATAW {
    let mut datos = NOTIFYICONDATAW {
        cbSize: std::mem::size_of::<NOTIFYICONDATAW>() as u32,
        hWnd: ventana,
        uID: 1,
        uFlags: NIF_ICON | NIF_MESSAGE | NIF_TIP,
        uCallbackMessage: AVISO_ICONO,
        ..Default::default()
    };
    unsafe {
        let instancia = GetModuleHandleW(None).unwrap_or_default();
        let tamano = GetSystemMetrics(SM_CXSMICON);
        // El ícono 1 es el que build.rs mete en el .exe.
        if let Ok(icono) = LoadImageW(
            Some(instancia.into()),
            PCWSTR(1 as *const u16),
            IMAGE_ICON,
            tamano,
            tamano,
            LR_DEFAULTCOLOR,
        ) {
            datos.hIcon = HICON(icono.0);
        }
    }
    let ip = DATOS.get().map_or("", |d| d.ip.as_str());
    let texto: Vec<u16> = format!("Mezcladora · {ip}").encode_utf16().collect();
    let largo = texto.len().min(datos.szTip.len() - 1);
    datos.szTip[..largo].copy_from_slice(&texto[..largo]);
    datos
}

fn poner_icono(ventana: HWND) {
    unsafe {
        let _ = Shell_NotifyIconW(NIM_ADD, &datos_icono(ventana));
    }
}

fn sacar_icono(ventana: HWND) {
    unsafe {
        let _ = Shell_NotifyIconW(NIM_DELETE, &datos_icono(ventana));
    }
}

unsafe extern "system" fn procedimiento(
    ventana: HWND,
    mensaje: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    if BARRA_REINICIADA.get() == Some(&mensaje) {
        poner_icono(ventana);
        return LRESULT(0);
    }
    match mensaje {
        AVISO_ICONO => {
            let evento = (lparam.0 & 0xffff) as u32;
            if evento == WM_RBUTTONUP || evento == WM_LBUTTONUP {
                mostrar_menu(ventana);
            }
            LRESULT(0)
        }
        WM_DESTROY => {
            sacar_icono(ventana);
            unsafe { PostQuitMessage(0) };
            LRESULT(0)
        }
        _ => unsafe { DefWindowProcW(ventana, mensaje, wparam, lparam) },
    }
}

fn mostrar_menu(ventana: HWND) {
    let Some(datos) = DATOS.get() else { return };
    let inicio = config::cargar(&datos.carpeta).iniciar_con_windows;
    let emparejados = datos.emparejados.lock().unwrap().cantidad();

    unsafe {
        let Ok(menu) = CreatePopupMenu() else { return };
        let marcado = |si: bool| -> MENU_ITEM_FLAGS { if si { MF_CHECKED } else { MF_UNCHECKED } };
        let titulo = HSTRING::from(format!("Mezcladora · {}", datos.ip));
        let olvidar = HSTRING::from(format!("Olvidar los celus emparejados ({emparejados})"));
        let _ = AppendMenuW(menu, MF_STRING | MF_GRAYED, 0, &titulo);
        let _ = AppendMenuW(menu, MF_SEPARATOR, 0, PCWSTR::null());
        let _ = AppendMenuW(
            menu,
            MF_STRING | marcado(inicio),
            MENU_INICIO,
            w!("Iniciar con Windows"),
        );
        let habilitado = if emparejados == 0 {
            MF_GRAYED
        } else {
            MF_ENABLED
        };
        let _ = AppendMenuW(menu, MF_STRING | habilitado, MENU_OLVIDAR, &olvidar);
        let _ = AppendMenuW(menu, MF_SEPARATOR, 0, PCWSTR::null());
        let _ = AppendMenuW(menu, MF_STRING, MENU_SALIR, w!("Salir"));

        let mut punto = POINT::default();
        let _ = GetCursorPos(&mut punto);
        // Sin esto el menú no se cierra al hacer clic afuera.
        let _ = SetForegroundWindow(ventana);
        let elegido = TrackPopupMenu(
            menu,
            TPM_RIGHTBUTTON | TPM_RETURNCMD | TPM_NONOTIFY,
            punto.x,
            punto.y,
            None,
            ventana,
            None,
        );
        let _ = PostMessageW(Some(ventana), WM_NULL, WPARAM(0), LPARAM(0));
        let _ = DestroyMenu(menu);

        match elegido.0 as usize {
            MENU_INICIO => {
                let nuevo = config::Config {
                    iniciar_con_windows: !inicio,
                };
                if sistema::iniciar_con_windows(nuevo.iniciar_con_windows) {
                    let _ = config::guardar(&datos.carpeta, &nuevo);
                } else {
                    sistema::error("No se pudo cambiar el inicio con Windows.");
                }
            }
            MENU_OLVIDAR => {
                let pregunta = HSTRING::from(format!(
                    "¿Olvidar los {emparejados} celus emparejados?\n\nPara volver a usarlos vas a tener que emparejarlos de nuevo."
                ));
                if MessageBoxW(
                    Some(ventana),
                    &pregunta,
                    w!("Mezcladora"),
                    MB_YESNO | MB_ICONQUESTION,
                ) == IDYES
                    && datos.emparejados.lock().unwrap().olvidar_todos().is_err()
                {
                    sistema::error("No se pudo borrar la lista de celus.");
                }
            }
            MENU_SALIR => {
                let _ = DestroyWindow(ventana);
            }
            _ => {}
        }
    }
}
