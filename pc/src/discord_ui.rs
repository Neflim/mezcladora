//! Ventana nativa de Windows para configurar Discord desde el menú de la bandeja,
//! sin scripts `.cmd` ni ventanas negras de PowerShell.

use std::cell::RefCell;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::Sender;

use windows::Win32::Foundation::{HWND, LPARAM, LRESULT, WPARAM};
use windows::Win32::Graphics::Gdi::{
    CreateFontW, DeleteObject, FONT_CHARSET, FONT_CLIP_PRECISION, FONT_OUTPUT_PRECISION,
    FONT_QUALITY, HBRUSH, HFONT,
};
use windows::Win32::System::LibraryLoader::{GetModuleHandleW, GetProcAddress, LoadLibraryW};
use windows::Win32::UI::Shell::ShellExecuteW;
use windows::Win32::UI::WindowsAndMessaging::{
    CreateWindowExW, DefWindowProcW, DestroyWindow, DispatchMessageW, GetMessageW,
    GetSystemMetrics, GetWindowTextLengthW, GetWindowTextW, HMENU, IDYES, IsDialogMessageW,
    MB_ICONQUESTION, MB_YESNO, MSG, MessageBoxW, PostMessageW, PostQuitMessage, RegisterClassW,
    SM_CXSCREEN, SM_CYSCREEN, SW_SHOWNORMAL, SendMessageW, SetForegroundWindow, SetWindowTextW,
    ShowWindow, TranslateMessage, WINDOW_EX_STYLE, WINDOW_STYLE, WM_APP, WM_CLOSE, WM_COMMAND,
    WM_DESTROY, WNDCLASSW, WS_CAPTION, WS_CHILD, WS_OVERLAPPED, WS_SYSMENU, WS_TABSTOP, WS_VISIBLE,
};
use windows::core::{HSTRING, PCWSTR, s, w};

use crate::discord::{ComandoDiscord, cuenta};
use crate::sistema;

const ID_GUARDAR: usize = 1; // IDOK (Enter)
const ID_CANCELAR: usize = 2; // IDCANCEL (Escape)
const ID_PORTAL: usize = 101;
const ID_CLIENT_ID: usize = 102;
const ID_CLIENT_SECRET: usize = 103;
const ID_ESTADO: usize = 104;
const ID_BORRAR: usize = 106;

const COLOR_BTNFACE_INDEX: usize = 15;

const WM_SETFONT: u32 = 0x0030;
const WM_VERIFICACION_LISTA: u32 = WM_APP + 20;
const WS_EX_CLIENTEDGE: u32 = 0x0000_0200;
const ES_AUTOHSCROLL: u32 = 0x0080;
const ES_PASSWORD: u32 = 0x0020;
const BS_DEFPUSHBUTTON: u32 = 0x0001;
const BN_CLICKED: u32 = 0;

static ABIERTA: AtomicBool = AtomicBool::new(false);

struct EstadoDialogo {
    carpeta: PathBuf,
    comandos_discord: Sender<ComandoDiscord>,
    campo_id: HWND,
    campo_secret: HWND,
    etiqueta_estado: HWND,
    boton_guardar: HWND,
    boton_borrar: Option<HWND>,
    fuente: HFONT,
    fuente_negrita: HFONT,
    verificando: bool,
}

thread_local! {
    static DIALOGO: RefCell<Option<EstadoDialogo>> = const { RefCell::new(None) };
}

type FnEnableWindow = unsafe extern "system" fn(HWND, i32) -> i32;

fn habilitar_control(hwnd: HWND, activo: bool) {
    unsafe {
        if let Ok(u32_dll) = LoadLibraryW(w!("user32.dll"))
            && let Some(f) = GetProcAddress(u32_dll, s!("EnableWindow"))
        {
            let enable: FnEnableWindow = std::mem::transmute(f);
            let _ = enable(hwnd, i32::from(activo));
        }
    }
}

/// Abre el asistente nativo de Discord en un hilo propio (sin trabar la bandeja).
pub fn abrir(carpeta: PathBuf, comandos_discord: Sender<ComandoDiscord>) {
    if ABIERTA.swap(true, Ordering::SeqCst) {
        return;
    }
    let _ = std::thread::Builder::new()
        .name("discord-ui".into())
        .spawn(move || {
            correr_ventana(carpeta, comandos_discord);
            ABIERTA.store(false, Ordering::SeqCst);
        });
}

fn correr_ventana(carpeta: PathBuf, comandos_discord: Sender<ComandoDiscord>) {
    unsafe {
        let instancia = GetModuleHandleW(None).unwrap_or_default();
        let clase = w!("MezcladoraDiscordConfig");
        let registro = WNDCLASSW {
            lpfnWndProc: Some(procedimiento),
            hInstance: instancia.into(),
            hbrBackground: HBRUSH((COLOR_BTNFACE_INDEX + 1) as *mut _),
            lpszClassName: clase,
            ..Default::default()
        };
        RegisterClassW(&registro);

        let ancho = 490;
        let alto = 415;
        let x = (GetSystemMetrics(SM_CXSCREEN) - ancho).max(0) / 2;
        let y = (GetSystemMetrics(SM_CYSCREEN) - alto).max(0) / 2;

        let Ok(ventana) = CreateWindowExW(
            WINDOW_EX_STYLE::default(),
            clase,
            w!("Mezcladora — Conectar con Discord"),
            WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU,
            x,
            y,
            ancho,
            alto,
            None,
            None,
            Some(instancia.into()),
            None,
        ) else {
            return;
        };

        let fuente = CreateFontW(
            -13,
            0,
            0,
            0,
            400, // FW_NORMAL
            0,
            0,
            0,
            FONT_CHARSET(1),          // DEFAULT_CHARSET
            FONT_OUTPUT_PRECISION(0), // OUT_DEFAULT_PRECIS
            FONT_CLIP_PRECISION(0),   // CLIP_DEFAULT_PRECIS
            FONT_QUALITY(5),          // CLEARTYPE_QUALITY
            0,                        // DEFAULT_PITCH | FF_DONTCARE
            w!("Segoe UI"),
        );
        let fuente_negrita = CreateFontW(
            -14,
            0,
            0,
            0,
            600, // FW_SEMIBOLD
            0,
            0,
            0,
            FONT_CHARSET(1), // DEFAULT_CHARSET
            FONT_OUTPUT_PRECISION(0),
            FONT_CLIP_PRECISION(0),
            FONT_QUALITY(5), // CLEARTYPE_QUALITY
            0,
            w!("Segoe UI"),
        );

        let existente = cuenta::Config::cargar(&carpeta);

        let crear = |clase_ctrl: PCWSTR,
                     texto: &str,
                     estilo: u32,
                     ex: u32,
                     cx: i32,
                     cy: i32,
                     cw: i32,
                     ch: i32,
                     id: usize,
                     f: HFONT|
         -> HWND {
            let h = CreateWindowExW(
                WINDOW_EX_STYLE(ex),
                clase_ctrl,
                &HSTRING::from(texto),
                WINDOW_STYLE(WS_CHILD.0 | WS_VISIBLE.0 | estilo),
                cx,
                cy,
                cw,
                ch,
                Some(ventana),
                Some(HMENU(id as *mut _)),
                Some(instancia.into()),
                None,
            )
            .unwrap_or_default();
            if !h.0.is_null() && !f.0.is_null() {
                let _ = SendMessageW(h, WM_SETFONT, Some(WPARAM(f.0 as usize)), Some(LPARAM(1)));
            }
            h
        };

        crear(
            w!("STATIC"),
            "Controlá el volumen de cada persona en tu canal de voz de Discord",
            0,
            0,
            20,
            16,
            435,
            22,
            0,
            fuente_negrita,
        );
        crear(
            w!("STATIC"),
            "1. Abrí el portal de Discord y tocá «New Application» (nombre: Mezcladora).\n\
             2. En el menú izquierdo entrá a «OAuth2» → «Redirects» → «Add Redirect»,\n\
                escribí http://localhost y tocá «Save Changes».\n\
             3. Copiá tu Client ID y Client Secret (Reset Secret) y pegalos abajo.\n\
                Se guardan solo en esta PC.",
            0,
            0,
            20,
            44,
            435,
            88,
            0,
            fuente,
        );
        crear(
            w!("BUTTON"),
            "Abrir portal de desarrolladores de Discord",
            WS_TABSTOP.0,
            0,
            20,
            138,
            270,
            28,
            ID_PORTAL,
            fuente,
        );

        crear(w!("STATIC"), "Client ID:", 0, 0, 20, 180, 120, 20, 0, fuente);
        let campo_id = crear(
            w!("EDIT"),
            existente.as_ref().map_or("", |c| c.client_id.as_str()),
            WS_TABSTOP.0 | ES_AUTOHSCROLL,
            WS_EX_CLIENTEDGE,
            20,
            200,
            435,
            25,
            ID_CLIENT_ID,
            fuente,
        );

        crear(
            w!("STATIC"),
            "Client Secret (no se muestra al escribir):",
            0,
            0,
            20,
            234,
            300,
            20,
            0,
            fuente,
        );
        let campo_secret = crear(
            w!("EDIT"),
            "",
            WS_TABSTOP.0 | ES_AUTOHSCROLL | ES_PASSWORD,
            WS_EX_CLIENTEDGE,
            20,
            254,
            435,
            25,
            ID_CLIENT_SECRET,
            fuente,
        );

        let aviso_inicial = if existente.is_some() {
            "Ya hay una conexión guardada. Pegá nuevas claves para reemplazarla o tocá Desconectar."
        } else {
            "Necesitás Discord de escritorio abierto para autorizar la primera vez."
        };
        let etiqueta_estado = crear(
            w!("STATIC"),
            aviso_inicial,
            0,
            0,
            20,
            288,
            435,
            36,
            ID_ESTADO,
            fuente,
        );

        let boton_borrar = existente.is_some().then(|| {
            crear(
                w!("BUTTON"),
                "Desconectar",
                WS_TABSTOP.0,
                0,
                20,
                336,
                105,
                30,
                ID_BORRAR,
                fuente,
            )
        });
        let boton_guardar = crear(
            w!("BUTTON"),
            "Guardar y comprobar",
            WS_TABSTOP.0 | BS_DEFPUSHBUTTON,
            0,
            205,
            336,
            150,
            30,
            ID_GUARDAR,
            fuente,
        );
        crear(
            w!("BUTTON"),
            "Cancelar",
            WS_TABSTOP.0,
            0,
            365,
            336,
            90,
            30,
            ID_CANCELAR,
            fuente,
        );

        DIALOGO.with(|celda| {
            *celda.borrow_mut() = Some(EstadoDialogo {
                carpeta,
                comandos_discord,
                campo_id,
                campo_secret,
                etiqueta_estado,
                boton_guardar,
                boton_borrar,
                fuente,
                fuente_negrita,
                verificando: false,
            });
        });

        let _ = ShowWindow(ventana, SW_SHOWNORMAL);
        let _ = SetForegroundWindow(ventana);

        let mut msg = MSG::default();
        while GetMessageW(&mut msg, None, 0, 0).as_bool() {
            if !IsDialogMessageW(ventana, &msg).as_bool() {
                let _ = TranslateMessage(&msg);
                DispatchMessageW(&msg);
            }
        }

        DIALOGO.with(|celda| {
            if let Some(estado) = celda.borrow_mut().take() {
                if !estado.fuente.0.is_null() {
                    let _ = DeleteObject(estado.fuente.into());
                }
                if !estado.fuente_negrita.0.is_null() {
                    let _ = DeleteObject(estado.fuente_negrita.into());
                }
            }
        });
    }
}

fn leer_campo(hwnd: HWND) -> String {
    unsafe {
        let largo = GetWindowTextLengthW(hwnd);
        if largo <= 0 {
            return String::new();
        }
        let mut buffer = vec![0u16; (largo + 1) as usize];
        let copiados = GetWindowTextW(hwnd, &mut buffer);
        String::from_utf16_lossy(&buffer[..copiados.max(0) as usize])
    }
}

fn poner_texto(hwnd: HWND, texto: &str) {
    unsafe {
        let _ = SetWindowTextW(hwnd, &HSTRING::from(texto));
    }
}

unsafe extern "system" fn procedimiento(
    ventana: HWND,
    mensaje: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    match mensaje {
        WM_COMMAND => {
            let id = wparam.0 & 0xffff;
            let notificacion = ((wparam.0 >> 16) & 0xffff) as u32;
            if notificacion == BN_CLICKED {
                match id {
                    ID_PORTAL => unsafe {
                        let _ = ShellExecuteW(
                            Some(ventana),
                            w!("open"),
                            w!("https://discord.com/developers/applications"),
                            PCWSTR::null(),
                            PCWSTR::null(),
                            SW_SHOWNORMAL,
                        );
                    },
                    ID_GUARDAR => iniciar_verificacion(ventana),
                    ID_BORRAR => desconectar_discord(ventana),
                    ID_CANCELAR => unsafe {
                        let _ = DestroyWindow(ventana);
                    },
                    _ => {}
                }
            }
            LRESULT(0)
        }
        WM_VERIFICACION_LISTA => {
            // `lparam` trae un puntero `Box<Result<String, String>>` creado por el hilo de red.
            let resultado = if lparam.0 != 0 {
                Some(unsafe { *Box::from_raw(lparam.0 as *mut Result<String, String>) })
            } else {
                None
            };
            let mut cerrar = false;
            let mut mensaje_ok: Option<String> = None;
            DIALOGO.with(|celda| {
                if let Some(estado) = celda.borrow_mut().as_mut() {
                    estado.verificando = false;
                    habilitar_control(estado.boton_guardar, true);
                    if let Some(b) = estado.boton_borrar {
                        habilitar_control(b, true);
                    }
                    match resultado {
                        Some(Ok(nombre)) => {
                            let _ = estado.comandos_discord.send(ComandoDiscord::Reintentar);
                            mensaje_ok = Some(format!(
                                "Listo: Discord quedó conectado con la app «{nombre}».\n\n\
                                 Tené abierto Discord de escritorio: la primera vez te va a pedir aceptar un cartel de autorización."
                            ));
                            cerrar = true;
                        }
                        Some(Err(err)) => {
                            poner_texto(estado.etiqueta_estado, &err);
                        }
                        None => {}
                    }
                }
            });
            if let Some(texto) = mensaje_ok {
                sistema::mensaje(&texto);
            }
            if cerrar {
                unsafe {
                    let _ = DestroyWindow(ventana);
                }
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
            unsafe { PostQuitMessage(0) };
            LRESULT(0)
        }
        _ => unsafe { DefWindowProcW(ventana, mensaje, wparam, lparam) },
    }
}

fn iniciar_verificacion(ventana: HWND) {
    let datos = DIALOGO.with(|celda| {
        let mut guard = celda.borrow_mut();
        let estado = guard.as_mut()?;
        if estado.verificando {
            return None;
        }
        let id = leer_campo(estado.campo_id);
        let secret = leer_campo(estado.campo_secret);
        estado.verificando = true;
        habilitar_control(estado.boton_guardar, false);
        if let Some(b) = estado.boton_borrar {
            habilitar_control(b, false);
        }
        poner_texto(estado.etiqueta_estado, "Comprobando con Discord…");
        Some((estado.carpeta.clone(), id, secret))
    });
    let Some((carpeta, id, secret)) = datos else {
        return;
    };
    let ventana_raw = ventana.0 as usize;
    let _ = std::thread::Builder::new()
        .name("discord-verificar".into())
        .spawn(move || {
            let resultado = Box::new(cuenta::verificar_y_guardar(&carpeta, &id, &secret));
            let ptr = Box::into_raw(resultado) as isize;
            let destino = HWND(ventana_raw as *mut _);
            let enviado = unsafe {
                PostMessageW(
                    Some(destino),
                    WM_VERIFICACION_LISTA,
                    WPARAM(0),
                    LPARAM(ptr),
                )
            };
            if enviado.is_err() {
                // La ventana se cerró antes de recibir el resultado: liberamos la memoria.
                let _ = unsafe { Box::from_raw(ptr as *mut Result<String, String>) };
            }
        });
}

fn desconectar_discord(ventana: HWND) {
    let confirmado = unsafe {
        MessageBoxW(
            Some(ventana),
            w!("¿Borrar la conexión con Discord de esta PC?"),
            w!("Mezcladora"),
            MB_YESNO | MB_ICONQUESTION,
        ) == IDYES
    };
    if !confirmado {
        return;
    }
    let resultado = DIALOGO.with(|celda| {
        let guard = celda.borrow();
        let estado = guard.as_ref()?;
        let r = cuenta::borrar_config(&estado.carpeta);
        if r.is_ok() {
            let _ = estado.comandos_discord.send(ComandoDiscord::Reintentar);
        }
        Some(r)
    });
    match resultado {
        Some(Ok(())) => unsafe {
            let _ = DestroyWindow(ventana);
        },
        Some(Err(_)) => sistema::error("No se pudo borrar la configuración de Discord."),
        None => {}
    }
}
