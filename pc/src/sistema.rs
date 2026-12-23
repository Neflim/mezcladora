//! Cosas de Windows que no son audio: carteles, una sola copia abierta e inicio con Windows.

use std::time::Duration;

use windows::Win32::Foundation::{
    CloseHandle, ERROR_ALREADY_EXISTS, ERROR_FILE_NOT_FOUND, GetLastError,
};
use windows::Win32::System::Registry::{
    HKEY_CURRENT_USER, REG_SZ, RegDeleteKeyValueW, RegSetKeyValueW,
};
use windows::Win32::System::Threading::CreateMutexW;
use windows::Win32::UI::Shell::ShellExecuteW;
use windows::Win32::UI::WindowsAndMessaging::{
    MB_ICONERROR, MB_ICONINFORMATION, MB_OK, MB_SETFOREGROUND, MESSAGEBOX_STYLE, MessageBoxW,
    SW_SHOWNORMAL,
};
use windows::core::{HSTRING, PCWSTR, w};

use crate::identidad;

/// `false` si ya hay otra Mezcladora abierta.
/// Si `esperar_cierre` es `true` (tras una auto-actualización), espera unos segundos a que la
/// versión anterior termine de cerrarse y libere el mutex.
pub fn instancia_unica(esperar_cierre: bool) -> bool {
    let intentos = if esperar_cierre { 25 } else { 1 };
    for i in 0..intentos {
        unsafe {
            match CreateMutexW(None, true, &HSTRING::from(identidad::MUTEX)) {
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
    cartel(texto, identidad::NOMBRE, MB_ICONINFORMATION);
}

pub fn error(texto: &str) {
    cartel(texto, identidad::NOMBRE, MB_ICONERROR);
}

/// Agrega o saca la Mezcladora de los programas que arrancan con Windows (solo para este usuario).
pub fn iniciar_con_windows(activar: bool) -> bool {
    let clave = w!("Software\\Microsoft\\Windows\\CurrentVersion\\Run");
    let valor = &HSTRING::from(identidad::INICIO);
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
