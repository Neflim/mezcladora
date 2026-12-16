//! Permiso nativo de Windows para medir FPS sin usar scripts `.cmd` ni PowerShell.
//!
//! Suma al usuario al grupo local `S-1-5-32-559` («Usuarios del registro de rendimiento») usando
//! directamente las APIs de Windows (`advapi32.dll` + `netapi32.dll`). Si el programa corre sin
//! permisos de administrador, relanza solo `mezcladora.exe --habilitar-fps <SID>` pidiendo UAC.

use std::ffi::c_void;

use windows::Win32::Foundation::{CloseHandle, HANDLE, HWND};
use windows::Win32::Security::{GetTokenInformation, TOKEN_QUERY, TOKEN_USER, TokenUser};
use windows::Win32::System::LibraryLoader::{GetProcAddress, LoadLibraryW};
use windows::Win32::System::Threading::{GetCurrentProcess, OpenProcessToken};
use windows::Win32::UI::Shell::ShellExecuteW;
use windows::Win32::UI::WindowsAndMessaging::{
    IDYES, MB_ICONINFORMATION, MB_YESNO, MessageBoxW, SW_SHOWNORMAL,
};
use windows::core::{HSTRING, PCWSTR, s, w};

use crate::sistema;

/// SID bien conocido del grupo local «Usuarios del registro de rendimiento».
const SID_GRUPO_FPS: &str = "S-1-5-32-559";
/// SID bien conocido del grupo local «Administradores».
const SID_GRUPO_ADMIN: &str = "S-1-5-32-544";
/// `ERROR_MEMBER_IN_ALIAS`: el usuario ya pertenece al grupo (cuenta como éxito).
const ERROR_MEMBER_IN_ALIAS: u32 = 1378;
/// `ERROR_ACCESS_DENIED`.
const ERROR_ACCESS_DENIED: u32 = 5;

type FnConvertStringSidToSidW = unsafe extern "system" fn(PCWSTR, *mut *mut c_void) -> i32;
type FnConvertSidToStringSidW = unsafe extern "system" fn(*const c_void, *mut *mut u16) -> i32;
type FnCheckTokenMembership = unsafe extern "system" fn(HANDLE, *const c_void, *mut i32) -> i32;
type FnLookupAccountSidW = unsafe extern "system" fn(
    PCWSTR,
    *const c_void,
    *mut u16,
    *mut u32,
    *mut u16,
    *mut u32,
    *mut u32,
) -> i32;
type FnLocalFree = unsafe extern "system" fn(*mut c_void) -> *mut c_void;
type FnNetLocalGroupAddMembers =
    unsafe extern "system" fn(PCWSTR, PCWSTR, u32, *const c_void, u32) -> u32;

#[repr(C)]
struct LocalGroupMembersInfo0 {
    sid: *mut c_void,
}

fn local_free(ptr: *mut c_void) {
    if ptr.is_null() {
        return;
    }
    unsafe {
        if let Ok(k32) = LoadLibraryW(w!("kernel32.dll"))
            && let Some(f) = GetProcAddress(k32, s!("LocalFree"))
        {
            let free: FnLocalFree = std::mem::transmute(f);
            let _ = free(ptr);
        }
    }
}

/// Comprueba si el token actual del proceso es miembro habilitado de ese grupo (por SID).
pub fn es_miembro_de_grupo(sid_texto: &str) -> bool {
    unsafe {
        let Ok(adv) = LoadLibraryW(w!("advapi32.dll")) else {
            return false;
        };
        let Some(f_conv) = GetProcAddress(adv, s!("ConvertStringSidToSidW")) else {
            return false;
        };
        let Some(f_check) = GetProcAddress(adv, s!("CheckTokenMembership")) else {
            return false;
        };
        let convertir: FnConvertStringSidToSidW = std::mem::transmute(f_conv);
        let chequear: FnCheckTokenMembership = std::mem::transmute(f_check);

        let mut sid: *mut c_void = std::ptr::null_mut();
        let texto = HSTRING::from(sid_texto);
        if convertir(PCWSTR(texto.as_ptr()), &mut sid) == 0 || sid.is_null() {
            return false;
        }
        let mut miembro = 0i32;
        let ok = chequear(HANDLE::default(), sid, &mut miembro) != 0;
        local_free(sid);
        ok && miembro != 0
    }
}

pub fn es_administrador() -> bool {
    es_miembro_de_grupo(SID_GRUPO_ADMIN)
}

/// `true` si el proceso actual ya puede abrir la sesión ETW de FPS.
pub fn tiene_permiso_fps() -> bool {
    es_miembro_de_grupo(SID_GRUPO_FPS) || es_administrador()
}

/// `true` si el usuario ya está en el grupo permanente de FPS (no solo por ser admin ahora).
pub fn esta_en_grupo_fps() -> bool {
    es_miembro_de_grupo(SID_GRUPO_FPS)
}

/// El SID del usuario que abrió la Mezcladora (ej. `S-1-5-21-...`), para pasarlo al elevar por UAC.
pub fn sid_usuario_actual() -> Option<String> {
    unsafe {
        let mut token = HANDLE::default();
        OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY, &mut token).ok()?;
        let mut tamano = 0u32;
        let _ = GetTokenInformation(token, TokenUser, None, 0, &mut tamano);
        if tamano == 0 {
            let _ = CloseHandle(token);
            return None;
        }
        let mut buffer = vec![0u64; (tamano as usize).div_ceil(8)];
        let ok = GetTokenInformation(
            token,
            TokenUser,
            Some(buffer.as_mut_ptr() as *mut c_void),
            tamano,
            &mut tamano,
        )
        .is_ok();
        let _ = CloseHandle(token);
        if !ok {
            return None;
        }
        let usuario = &*(buffer.as_ptr() as *const TOKEN_USER);
        let sid_ptr = usuario.User.Sid.0;
        if sid_ptr.is_null() {
            return None;
        }

        let adv = LoadLibraryW(w!("advapi32.dll")).ok()?;
        let convertir: FnConvertSidToStringSidW =
            std::mem::transmute(GetProcAddress(adv, s!("ConvertSidToStringSidW"))?);
        let mut cadena: *mut u16 = std::ptr::null_mut();
        if convertir(sid_ptr, &mut cadena) == 0 || cadena.is_null() {
            return None;
        }
        let mut len = 0usize;
        while len < 256 && *cadena.add(len) != 0 {
            len += 1;
        }
        let resultado = String::from_utf16_lossy(std::slice::from_raw_parts(cadena, len));
        local_free(cadena as *mut c_void);
        (!resultado.is_empty()).then_some(resultado)
    }
}

/// Resuelve el nombre localizado del grupo local `S-1-5-32-559` (en español, inglés, etc.).
fn nombre_grupo_fps() -> Result<String, String> {
    unsafe {
        let adv = LoadLibraryW(w!("advapi32.dll"))
            .map_err(|_| "No se pudo abrir advapi32.dll".to_string())?;
        let convertir: FnConvertStringSidToSidW = std::mem::transmute(
            GetProcAddress(adv, s!("ConvertStringSidToSidW"))
                .ok_or("Falta ConvertStringSidToSidW")?,
        );
        let buscar: FnLookupAccountSidW = std::mem::transmute(
            GetProcAddress(adv, s!("LookupAccountSidW")).ok_or("Falta LookupAccountSidW")?,
        );

        let mut sid: *mut c_void = std::ptr::null_mut();
        let texto = HSTRING::from(SID_GRUPO_FPS);
        if convertir(PCWSTR(texto.as_ptr()), &mut sid) == 0 || sid.is_null() {
            return Err("No se pudo leer el identificador del grupo de rendimiento.".into());
        }
        let mut nombre = [0u16; 256];
        let mut largo_nombre = nombre.len() as u32;
        let mut dominio = [0u16; 256];
        let mut largo_dominio = dominio.len() as u32;
        let mut uso = 0u32;
        let ok = buscar(
            PCWSTR::null(),
            sid,
            nombre.as_mut_ptr(),
            &mut largo_nombre,
            dominio.as_mut_ptr(),
            &mut largo_dominio,
            &mut uso,
        ) != 0;
        local_free(sid);
        if !ok || largo_nombre == 0 {
            return Err("No se encontró el grupo local de rendimiento de Windows.".into());
        }
        Ok(String::from_utf16_lossy(&nombre[..largo_nombre as usize]))
    }
}

/// Suma el usuario (dado por su SID en texto, ej. `S-1-5-21-...`) al grupo local de FPS.
/// Necesita permisos de administrador. Es idempotente si el usuario ya estaba en el grupo.
pub fn sumar_a_grupo_fps(usuario_sid: &str) -> Result<(), String> {
    let usuario_sid = usuario_sid.trim();
    if !usuario_sid.starts_with("S-1-") || usuario_sid.len() > 180 {
        return Err("El identificador de usuario de Windows no es válido.".into());
    }
    let grupo = nombre_grupo_fps()?;
    unsafe {
        let adv = LoadLibraryW(w!("advapi32.dll"))
            .map_err(|_| "No se pudo abrir advapi32.dll".to_string())?;
        let convertir: FnConvertStringSidToSidW = std::mem::transmute(
            GetProcAddress(adv, s!("ConvertStringSidToSidW"))
                .ok_or("Falta ConvertStringSidToSidW")?,
        );
        let netapi = LoadLibraryW(w!("netapi32.dll"))
            .map_err(|_| "No se pudo abrir netapi32.dll".to_string())?;
        let agregar: FnNetLocalGroupAddMembers = std::mem::transmute(
            GetProcAddress(netapi, s!("NetLocalGroupAddMembers"))
                .ok_or("Falta NetLocalGroupAddMembers")?,
        );

        let mut sid: *mut c_void = std::ptr::null_mut();
        let sid_w = HSTRING::from(usuario_sid);
        if convertir(PCWSTR(sid_w.as_ptr()), &mut sid) == 0 || sid.is_null() {
            return Err("No se pudo convertir el SID del usuario.".into());
        }
        let info = LocalGroupMembersInfo0 { sid };
        let grupo_w = HSTRING::from(grupo);
        let codigo = agregar(
            PCWSTR::null(),
            PCWSTR(grupo_w.as_ptr()),
            0,
            &info as *const LocalGroupMembersInfo0 as *const c_void,
            1,
        );
        local_free(sid);

        match codigo {
            0 | ERROR_MEMBER_IN_ALIAS => Ok(()),
            ERROR_ACCESS_DENIED => {
                Err("Faltan permisos de administrador para dar el permiso de FPS.".into())
            }
            otro => Err(format!(
                "Windows no dejó sumar tu usuario al grupo de rendimiento (código {otro})."
            )),
        }
    }
}

/// Flujo desde el menú de la bandeja: explica, pide UAC si hace falta y otorga el permiso.
pub fn habilitar_fps_interactivo(ventana: HWND) {
    if esta_en_grupo_fps() {
        sistema::mensaje(
            "Tu usuario ya tiene el permiso para medir los FPS.\n\n\
             Si todavía no aparecen en el celu, cerrá sesión en Windows (o reiniciá) una vez.",
        );
        return;
    }
    let Some(sid) = sid_usuario_actual() else {
        sistema::error("No se pudo identificar tu usuario de Windows.");
        return;
    };
    if es_administrador() {
        match sumar_a_grupo_fps(&sid) {
            Ok(()) => sistema::mensaje(
                "Listo: permiso dado.\n\n\
                 Los FPS ya funcionan (y la próxima vez que abras la Mezcladora sin administrador también van a andar después de cerrar sesión una vez).",
            ),
            Err(e) => sistema::error(&e),
        }
        return;
    }

    let pregunta = HSTRING::from(
        "Para medir los FPS de los juegos, Windows pide sumar tu usuario al grupo \
         «Usuarios del registro de rendimiento» (se hace una sola vez).\n\n\
         ¿Querés dar el permiso ahora? Windows te va a pedir confirmación de administrador.",
    );
    let acepto = unsafe {
        MessageBoxW(
            Some(ventana),
            &pregunta,
            w!("Mezcladora: habilitar FPS"),
            MB_YESNO | MB_ICONINFORMATION,
        ) == IDYES
    };
    if !acepto {
        return;
    }

    let Ok(exe) = std::env::current_exe() else {
        sistema::error("No se encontró el programa de la Mezcladora.");
        return;
    };
    let exe_w = HSTRING::from(exe.as_os_str());
    let args_w = HSTRING::from(format!("--habilitar-fps {sid}"));
    let resultado = unsafe {
        ShellExecuteW(
            Some(ventana),
            w!("runas"),
            &exe_w,
            &args_w,
            PCWSTR::null(),
            SW_SHOWNORMAL,
        )
    };
    if (resultado.0 as isize) <= 32 {
        sistema::mensaje("No se dio el permiso de administrador, así que no se cambió nada.");
    }
}

/// Si la Mezcladora se abrió directamente «Como administrador», aprovecha y suma al usuario
/// al grupo de FPS en silencio para que las próximas veces ande también sin administrador.
pub fn asegurar_si_es_admin() {
    if es_administrador()
        && !esta_en_grupo_fps()
        && let Some(sid) = sid_usuario_actual()
    {
        let _ = sumar_a_grupo_fps(&sid);
    }
}

/// Modo de línea de comandos (`mezcladora.exe --habilitar-fps <SID> [--sin-cartel]`).
/// Devuelve `Some(codigo_salida)` si se invocó en este modo.
pub fn manejar_linea_de_comandos() -> Option<i32> {
    let mut args = std::env::args().skip(1);
    let mut sid: Option<String> = None;
    let mut sin_cartel = false;
    while let Some(arg) = args.next() {
        match arg.as_str() {
            "--habilitar-fps" => {
                sid = args.next();
            }
            "--sin-cartel" => {
                sin_cartel = true;
            }
            _ => {}
        }
    }
    let sid = sid?;
    match sumar_a_grupo_fps(&sid) {
        Ok(()) => {
            if !sin_cartel {
                sistema::mensaje(
                    "Permiso dado.\n\n\
                     Cerrá sesión en Windows (o reiniciá la PC) una vez y los FPS aparecen en el celu.",
                );
            }
            Some(0)
        }
        Err(e) => {
            if !sin_cartel {
                sistema::error(&e);
            }
            Some(1)
        }
    }
}
