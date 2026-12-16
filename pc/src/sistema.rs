//! Cosas de Windows que no son audio: carteles, una sola copia abierta e inicio con Windows.

use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Duration;

use windows::Win32::Foundation::{
    CloseHandle, ERROR_ALREADY_EXISTS, ERROR_FILE_NOT_FOUND, GetLastError, LPARAM, WPARAM,
};
use windows::Win32::System::Registry::{
    HKEY_CURRENT_USER, REG_SZ, RegDeleteKeyValueW, RegSetKeyValueW,
};
use windows::Win32::System::Threading::CreateMutexW;
use windows::Win32::UI::Shell::ShellExecuteW;
use windows::Win32::UI::WindowsAndMessaging::{
    FindWindowW, MB_ICONERROR, MB_ICONINFORMATION, MB_OK, MB_SETFOREGROUND, MB_TOPMOST,
    MESSAGEBOX_STYLE, MessageBoxW, PostMessageW, SW_SHOWNORMAL, WM_CLOSE,
};
use windows::core::{HSTRING, PCWSTR, w};

use crate::servidor::Avisos;

const TITULO_CODIGO: &str = "Mezcladora: emparejar celu";
/// Cuenta cada cartel de código abierto o cerrado para evitar que un cierre temprano deje el cartel colgado.
static TURNO_CODIGO: AtomicU64 = AtomicU64::new(0);

/// `false` si ya hay otra Mezcladora abierta.
/// Si `esperar_cierre` es `true` (tras una auto-actualización), espera unos segundos a que la
/// versión anterior termine de cerrarse y libere el mutex.
pub fn instancia_unica(esperar_cierre: bool) -> bool {
    let intentos = if esperar_cierre { 25 } else { 1 };
    for i in 0..intentos {
        unsafe {
            match CreateMutexW(None, true, w!("Local\\MezcladoraNeflim")) {
                Ok(handle) => {
                    if GetLastError() != ERROR_ALREADY_EXISTS {
                        // El mutex queda abierto hasta que el programa termina, que es lo que se busca.
                        return true;
                    }
                    let _ = CloseHandle(handle);
                }
                Err(_) => return true,
            }
        }
        if i + 1 < intentos {
            std::thread::sleep(Duration::from_millis(150));
        }
    }
    false
}

/// Abre una URL en el navegador predeterminado de Windows.
pub fn abrir_url(url: &str) {
    unsafe {
        let _ = ShellExecuteW(
            None,
            w!("open"),
            &HSTRING::from(url),
            PCWSTR::null(),
            PCWSTR::null(),
            SW_SHOWNORMAL,
        );
    }
}

fn cartel(texto: &str, titulo: &str, estilo: MESSAGEBOX_STYLE) {
    unsafe {
        MessageBoxW(
            None,
            &HSTRING::from(texto),
            &HSTRING::from(titulo),
            estilo | MB_OK | MB_SETFOREGROUND,
        );
    }
}

pub fn mensaje(texto: &str) {
    cartel(texto, "Mezcladora", MB_ICONINFORMATION);
}

pub fn error(texto: &str) {
    cartel(texto, "Mezcladora", MB_ICONERROR);
}

/// Muestra el código en un cartel que no frena al programa.
pub struct AvisosWindows;

impl Avisos for AvisosWindows {
    fn mostrar_codigo(&self, codigo: &str, celu: &str) {
        let mi_turno = TURNO_CODIGO.fetch_add(1, Ordering::SeqCst) + 1;
        let numeros: Vec<String> = codigo.chars().map(String::from).collect();
        let texto = format!(
            "{celu} quiere controlar el volumen de esta PC.\n\n\
             Escribí este código en el celu:\n\n        {}\n\n\
             Si no fuiste vos, no hagas nada: sin el código no se puede conectar.",
            numeros.join("  ")
        );
        std::thread::spawn(move || {
            if TURNO_CODIGO.load(Ordering::SeqCst) != mi_turno {
                return;
            }
            cartel(&texto, TITULO_CODIGO, MB_ICONINFORMATION | MB_TOPMOST);
        });
    }

    fn cerrar_codigo(&self) {
        let turno_cierre = TURNO_CODIGO.fetch_add(1, Ordering::SeqCst) + 1;
        if cerrar_ventana_codigo() {
            return;
        }
        // Si el cartel todavía se estaba creando cuando se cortó el emparejamiento, se reintenta un instante.
        std::thread::spawn(move || {
            for _ in 0..12 {
                std::thread::sleep(Duration::from_millis(25));
                if TURNO_CODIGO.load(Ordering::SeqCst) != turno_cierre {
                    return;
                }
                if cerrar_ventana_codigo() {
                    return;
                }
            }
        });
    }
}

fn cerrar_ventana_codigo() -> bool {
    unsafe {
        // «#32770» es la clase de los carteles de Windows.
        if let Ok(ventana) = FindWindowW(w!("#32770"), &HSTRING::from(TITULO_CODIGO)) {
            let _ = PostMessageW(Some(ventana), WM_CLOSE, WPARAM(0), LPARAM(0));
            return true;
        }
    }
    false
}

/// Agrega o saca la Mezcladora de los programas que arrancan con Windows (solo para este usuario).
pub fn iniciar_con_windows(activar: bool) -> bool {
    let clave = w!("Software\\Microsoft\\Windows\\CurrentVersion\\Run");
    let valor = w!("Mezcladora");
    unsafe {
        if activar {
            let Ok(exe) = std::env::current_exe() else {
                return false;
            };
            let comando: Vec<u16> = format!("\"{}\"", exe.display())
                .encode_utf16()
                .chain(Some(0))
                .collect();
            RegSetKeyValueW(
                HKEY_CURRENT_USER,
                clave,
                valor,
                REG_SZ.0,
                Some(comando.as_ptr() as *const _),
                (comando.len() * 2) as u32,
            )
            .is_ok()
        } else {
            let resultado = RegDeleteKeyValueW(HKEY_CURRENT_USER, clave, valor);
            resultado.is_ok() || resultado == ERROR_FILE_NOT_FOUND
        }
    }
}
