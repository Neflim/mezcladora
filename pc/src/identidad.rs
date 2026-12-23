//! Con qué nombres y en qué lugares vive este programa en la PC.
//!
//! La versión de prueba (`cargo build --features prueba`) usa otros para todo: así corre al lado de
//! la de verdad sin tocar su configuración, sus celus emparejados, su puerto ni su inicio con Windows.

#![cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]

pub const ES_PRUEBA: bool = cfg!(feature = "prueba");

/// Para los títulos y los carteles.
pub const NOMBRE: &str = if ES_PRUEBA {
    "Mezcladora prueba"
} else {
    "Mezcladora"
};

/// La carpeta dentro de los datos del usuario (`%APPDATA%`).
pub const CARPETA: &str = if ES_PRUEBA {
    "mezcladora-prueba"
} else {
    "mezcladora"
};

/// Puerto TCP donde escucha la PC. El celu lo saca del anuncio en el Wi-Fi.
pub const PUERTO: u16 = if ES_PRUEBA { 47810 } else { 47800 };

/// Para que no se abra dos veces.
pub const MUTEX: &str = if ES_PRUEBA {
    "Local\\MezcladoraNeflimPrueba"
} else {
    "Local\\MezcladoraNeflim"
};

/// El valor en el registro para arrancar con Windows.
pub const INICIO: &str = if ES_PRUEBA {
    "MezcladoraPrueba"
} else {
    "Mezcladora"
};

/// La sesión de Windows que mide los FPS: abrir una con el mismo nombre cierra la otra.
pub const SESION_FPS: &str = if ES_PRUEBA {
    "MezcladoraFPSPrueba"
} else {
    "MezcladoraFPS"
};

/// Lo que hay que escribir en el celu si la PC no aparece sola.
pub fn direccion(ip: &str) -> String {
    if ES_PRUEBA {
        format!("{ip}:{PUERTO}")
    } else {
        ip.to_string()
    }
}
