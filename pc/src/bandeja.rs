//! El ícono al lado del reloj, con su menú.

use std::cell::Cell;
use std::path::PathBuf;
use std::sync::mpsc::Sender;
use std::sync::{Arc, Mutex, OnceLock};

use tokio::sync::watch;
use windows::Win32::Foundation::{HWND, LPARAM, LRESULT, POINT, WPARAM};
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::UI::Shell::{
    NIF_ICON, NIF_MESSAGE, NIF_TIP, NIM_ADD, NIM_DELETE, NIM_MODIFY, NOTIFYICONDATAW,
    Shell_NotifyIconW,
};
use windows::Win32::UI::WindowsAndMessaging::{
    AppendMenuW, CreatePopupMenu, CreateWindowExW, DefWindowProcW, DestroyIcon, DestroyMenu,
    DestroyWindow, DispatchMessageW, GetCursorPos, GetMessageW, GetSystemMetrics, HICON, IDYES,
    IMAGE_ICON, LR_DEFAULTCOLOR, LoadImageW, MB_ICONQUESTION, MB_YESNO, MENU_ITEM_FLAGS,
    MF_CHECKED, MF_ENABLED, MF_GRAYED, MF_SEPARATOR, MF_STRING, MF_UNCHECKED, MSG, MessageBoxW,
    PostMessageW, PostQuitMessage, RegisterClassW, RegisterWindowMessageW, SM_CXSMICON,
    SetForegroundWindow, TPM_NONOTIFY, TPM_RETURNCMD, TPM_RIGHTBUTTON, TrackPopupMenu,
    TranslateMessage, WINDOW_EX_STYLE, WINDOW_STYLE, WM_APP, WM_DESTROY, WM_LBUTTONUP, WM_NULL,
    WM_RBUTTONUP, WNDCLASSW,
};
use windows::core::{HSTRING, PCWSTR, w};

use crate::actualizar;
use crate::anuncio;
use crate::config;
use crate::discord::{ComandoDiscord, cuenta};
use crate::discord_ui;
use crate::emparejar::Emparejados;
use crate::identidad;
use crate::permisos;
use crate::sistema;

pub struct Datos {
    pub emparejados: Arc<Mutex<Emparejados>>,
    pub revocar: watch::Sender<u64>,
    pub comandos_discord: Sender<ComandoDiscord>,
    pub carpeta: PathBuf,
}

static DATOS: OnceLock<Datos> = OnceLock::new();
/// Mensaje que manda Windows cuando se reinicia la barra de tareas: hay que volver a poner el ícono.
static BARRA_REINICIADA: OnceLock<u32> = OnceLock::new();

thread_local! {
    /// El ícono cargado una sola vez en el hilo de la bandeja, para no perder handles GDI.
    static ICONO: Cell<HICON> = Cell::new(HICON::default());
}

const AVISO_ICONO: u32 = WM_APP + 1;
const WM_ACTUALIZAR_REINICIAR: u32 = WM_APP + 2;
const MENU_INICIO: usize = 10;
const MENU_OLVIDAR: usize = 11;
const MENU_SALIR: usize = 12;
const MENU_FPS: usize = 13;
const MENU_DISCORD: usize = 14;
const MENU_ACTUALIZAR: usize = 15;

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

fn ip_actual() -> String {
    anuncio::ip_local().map_or_else(|| "sin red".to_string(), |ip| ip.to_string())
}

fn obtener_icono() -> HICON {
    ICONO.with(|celda| {
        let actual = celda.get();
        if !actual.0.is_null() {
            return actual;
        }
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
                let h = HICON(icono.0);
                celda.set(h);
                return h;
            }
        }
        HICON::default()
    })
}

fn poner_tip(datos: &mut NOTIFYICONDATAW, ip: &str) {
    let texto: Vec<u16> = format!("{} · {}", identidad::NOMBRE, identidad::direccion(ip)).encode_utf16().collect();
    let largo = texto.len().min(datos.szTip.len() - 1);
    datos.szTip[..largo].copy_from_slice(&texto[..largo]);
}

fn poner_icono(ventana: HWND) {
    let mut datos = NOTIFYICONDATAW {
        cbSize: std::mem::size_of::<NOTIFYICONDATAW>() as u32,
        hWnd: ventana,
        uID: 1,
        uFlags: NIF_ICON | NIF_MESSAGE | NIF_TIP,
        uCallbackMessage: AVISO_ICONO,
        hIcon: obtener_icono(),
        ..Default::default()
    };
    poner_tip(&mut datos, &ip_actual());
    unsafe {
        let _ = Shell_NotifyIconW(NIM_ADD, &datos);
    }
}

fn actualizar_tooltip(ventana: HWND, ip: &str) {
    let mut datos = NOTIFYICONDATAW {
        cbSize: std::mem::size_of::<NOTIFYICONDATAW>() as u32,
        hWnd: ventana,
        uID: 1,
        uFlags: NIF_TIP,
        ..Default::default()
    };
    poner_tip(&mut datos, ip);
    unsafe {
        let _ = Shell_NotifyIconW(NIM_MODIFY, &datos);
    }
}

fn sacar_icono(ventana: HWND) {
    let datos = NOTIFYICONDATAW {
        cbSize: std::mem::size_of::<NOTIFYICONDATAW>() as u32,
        hWnd: ventana,
        uID: 1,
        ..Default::default()
    };
    unsafe {
        let _ = Shell_NotifyIconW(NIM_DELETE, &datos);
    }
    ICONO.with(|celda| {
        let h = celda.replace(HICON::default());
        if !h.0.is_null() {
            unsafe {
                let _ = DestroyIcon(h);
            }
        }
    });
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
        WM_ACTUALIZAR_REINICIAR => {
            sacar_icono(ventana);
            if let Ok(exe) = std::env::current_exe() {
                let _ = std::process::Command::new(exe).arg("--actualizada").spawn();
            }
            unsafe {
                let _ = DestroyWindow(ventana);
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
    let ip = ip_actual();
    actualizar_tooltip(ventana, &ip);
    let inicio = config::cargar(&datos.carpeta).iniciar_con_windows;
    let emparejados = datos
        .emparejados
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .cantidad();
    let fps_ok = permisos::tiene_permiso_fps();
    let discord_ok = cuenta::Config::cargar(&datos.carpeta).is_some();

    unsafe {
        let Ok(menu) = CreatePopupMenu() else { return };
        let marcado = |si: bool| -> MENU_ITEM_FLAGS { if si { MF_CHECKED } else { MF_UNCHECKED } };
        let titulo = HSTRING::from(format!(
            "{} v{} · {}",
            identidad::NOMBRE,
            actualizar::VERSION_ACTUAL,
            identidad::direccion(&ip)
        ));
        let olvidar = HSTRING::from(format!("Olvidar los celus emparejados ({emparejados})"));
        let texto_actualizar = match actualizar::disponible_en_cache() {
            Some(nueva) => HSTRING::from(format!("Actualizar a v{}…", nueva.version)),
            None => HSTRING::from("Buscar actualizaciones…"),
        };
        let texto_fps = if fps_ok {
            w!("Medición de FPS habilitada")
        } else {
            w!("Habilitar medición de FPS…")
        };
        let texto_discord = if discord_ok {
            w!("Discord configurado…")
        } else {
            w!("Conectar con Discord…")
        };
        let _ = AppendMenuW(menu, MF_STRING | MF_GRAYED, 0, &titulo);
        let _ = AppendMenuW(menu, MF_SEPARATOR, 0, PCWSTR::null());
        let _ = AppendMenuW(
            menu,
            MF_STRING | marcado(inicio),
            MENU_INICIO,
            w!("Iniciar con Windows"),
        );
        let _ = AppendMenuW(menu, MF_SEPARATOR, 0, PCWSTR::null());
        let _ = AppendMenuW(
            menu,
            MF_STRING | marcado(fps_ok),
            MENU_FPS,
            texto_fps,
        );
        let _ = AppendMenuW(
            menu,
            MF_STRING | marcado(discord_ok),
            MENU_DISCORD,
            texto_discord,
        );
        let _ = AppendMenuW(menu, MF_SEPARATOR, 0, PCWSTR::null());
        let habilitado = if emparejados == 0 {
            MF_GRAYED
        } else {
            MF_ENABLED
        };
        let _ = AppendMenuW(menu, MF_STRING | habilitado, MENU_OLVIDAR, &olvidar);
        let _ = AppendMenuW(menu, MF_SEPARATOR, 0, PCWSTR::null());
        let _ = AppendMenuW(menu, MF_STRING, MENU_ACTUALIZAR, &texto_actualizar);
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
                    ..config::cargar(&datos.carpeta)
                };
                if sistema::iniciar_con_windows(nuevo.iniciar_con_windows) {
                    let _ = config::guardar(&datos.carpeta, &nuevo);
                } else {
                    sistema::error("No se pudo cambiar el inicio con Windows.");
                }
            }
            MENU_FPS => {
                permisos::habilitar_fps_interactivo(ventana);
            }
            MENU_DISCORD => {
                discord_ui::abrir(datos.carpeta.clone(), datos.comandos_discord.clone());
            }
            MENU_ACTUALIZAR => {
                if identidad::ES_PRUEBA {
                    sistema::mensaje("Esta es una versión de prueba: no se actualiza sola.");
                } else {
                    actualizar::buscar_interactivo(ventana, WM_ACTUALIZAR_REINICIAR);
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
                {
                    let resultado = datos
                        .emparejados
                        .lock()
                        .unwrap_or_else(|e| e.into_inner())
                        .olvidar_todos();
                    if resultado.is_ok() {
                        datos.revocar.send_modify(|n| *n += 1);
                    } else {
                        sistema::error("No se pudo borrar la lista de celus.");
                    }
                }
            }
            MENU_SALIR => {
                let _ = DestroyWindow(ventana);
            }
            _ => {}
        }
    }
}
