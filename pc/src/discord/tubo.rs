//! La conexión local con la app de Discord: una tubería con nombre en Windows
//! (`\\.\pipe\discord-ipc-N`) o un socket Unix en Linux (solo para las pruebas).
//!
//! Cada mensaje va como opcode (u32), largo (u32), los dos en little endian, y JSON.

use serde_json::Value;

pub const SALUDO: u32 = 0;
pub const TRAMA: u32 = 1;
pub const CIERRE: u32 = 2;
pub const PING: u32 = 3;
pub const PONG: u32 = 4;

/// Ningún mensaje válido de Discord RPC pasa de esto.
const TRAMA_MAXIMA: usize = 2 * 1024 * 1024;

/// Un mensaje con su encabezado, listo para mandar.
pub fn trama(opcode: u32, mensaje: &Value) -> Vec<u8> {
    let json = mensaje.to_string();
    let mut datos = Vec::with_capacity(8 + json.len());
    datos.extend_from_slice(&opcode.to_le_bytes());
    datos.extend_from_slice(&(json.len() as u32).to_le_bytes());
    datos.extend_from_slice(json.as_bytes());
    datos
}

/// Saca del buffer el primer mensaje completo, si ya llegó entero.
/// Devuelve `Err(())` si el encabezado declara un tamaño inválido.
pub fn sacar_trama(buffer: &mut Vec<u8>) -> Result<Option<(u32, Value)>, ()> {
    if buffer.len() < 8 {
        return Ok(None);
    }
    let opcode = u32::from_le_bytes(buffer[0..4].try_into().unwrap());
    let largo = u32::from_le_bytes(buffer[4..8].try_into().unwrap()) as usize;
    if largo > TRAMA_MAXIMA {
        return Err(());
    }
    let Some(total) = 8usize.checked_add(largo) else {
        return Err(());
    };
    if buffer.len() < total {
        return Ok(None);
    }
    let mensaje = serde_json::from_slice(&buffer[8..total]).unwrap_or(Value::Null);
    buffer.drain(..total);
    Ok(Some((opcode, mensaje)))
}

#[cfg(any(windows, chequeo_windows))]
pub use windows::Tubo;

#[cfg(not(any(windows, chequeo_windows)))]
pub use unix::Tubo;

#[cfg(any(windows, chequeo_windows))]
mod windows {
    use std::io;

    use windows::Win32::Foundation::{CloseHandle, GENERIC_READ, GENERIC_WRITE, HANDLE};
    use windows::Win32::Storage::FileSystem::{
        CreateFileW, FILE_FLAGS_AND_ATTRIBUTES, FILE_SHARE_MODE, OPEN_EXISTING, ReadFile, WriteFile,
    };
    use windows::Win32::System::Pipes::PeekNamedPipe;
    use windows::core::HSTRING;

    pub struct Tubo(HANDLE);

    impl Tubo {
        /// Discord abre la primera libre entre discord-ipc-0 y discord-ipc-9.
        pub fn conectar() -> Option<Self> {
            (0..10).find_map(|n| unsafe {
                let ruta = HSTRING::from(format!(r"\\.\pipe\discord-ipc-{n}"));
                CreateFileW(
                    &ruta,
                    (GENERIC_READ | GENERIC_WRITE).0,
                    FILE_SHARE_MODE(0),
                    None,
                    OPEN_EXISTING,
                    FILE_FLAGS_AND_ATTRIBUTES(0),
                    None,
                )
                .ok()
                .map(Tubo)
            })
        }

        pub fn enviar(&mut self, datos: &[u8]) -> io::Result<()> {
            let mut enviado = 0;
            while enviado < datos.len() {
                let mut escritos = 0u32;
                unsafe { WriteFile(self.0, Some(&datos[enviado..]), Some(&mut escritos), None) }
                    .map_err(io::Error::other)?;
                if escritos == 0 {
                    return Err(io::Error::new(
                        io::ErrorKind::WriteZero,
                        "Discord no recibió nada",
                    ));
                }
                enviado += escritos as usize;
            }
            Ok(())
        }

        /// Agrega al buffer lo que ya llegó, sin quedarse esperando. `false` si Discord cerró.
        pub fn leer_disponible(&mut self, buffer: &mut Vec<u8>) -> io::Result<bool> {
            let mut disponible = 0u32;
            if unsafe { PeekNamedPipe(self.0, None, 0, None, Some(&mut disponible), None) }.is_err()
            {
                return Ok(false);
            }
            if disponible == 0 {
                return Ok(true);
            }
            let mut pedazo = vec![0u8; disponible as usize];
            let mut leidos = 0u32;
            unsafe { ReadFile(self.0, Some(&mut pedazo), Some(&mut leidos), None) }
                .map_err(io::Error::other)?;
            buffer.extend_from_slice(&pedazo[..leidos as usize]);
            Ok(true)
        }
    }

    impl Drop for Tubo {
        fn drop(&mut self) {
            let _ = unsafe { CloseHandle(self.0) };
        }
    }
}

#[cfg(not(any(windows, chequeo_windows)))]
mod unix {
    use std::io::{self, Read, Write};
    use std::os::unix::net::UnixStream;
    use std::path::PathBuf;

    pub struct Tubo(UnixStream);

    impl Tubo {
        pub fn conectar() -> Option<Self> {
            let carpeta = ["XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"]
                .iter()
                .find_map(|v| std::env::var(v).ok())
                .map(PathBuf::from)
                .unwrap_or_else(|| PathBuf::from("/tmp"));
            (0..10).find_map(|n| {
                let s = UnixStream::connect(carpeta.join(format!("discord-ipc-{n}"))).ok()?;
                s.set_nonblocking(true).ok()?;
                Some(Tubo(s))
            })
        }

        pub fn enviar(&mut self, datos: &[u8]) -> io::Result<()> {
            self.0.set_nonblocking(false)?;
            let resultado = self.0.write_all(datos);
            self.0.set_nonblocking(true)?;
            resultado
        }

        pub fn leer_disponible(&mut self, buffer: &mut Vec<u8>) -> io::Result<bool> {
            let mut pedazo = [0u8; 8192];
            loop {
                match self.0.read(&mut pedazo) {
                    Ok(0) => return Ok(false),
                    Ok(n) => buffer.extend_from_slice(&pedazo[..n]),
                    Err(e) if e.kind() == io::ErrorKind::WouldBlock => return Ok(true),
                    Err(e) => return Err(e),
                }
            }
        }
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;
    use serde_json::json;

    #[test]
    fn arma_y_desarma_tramas() {
        let mut buffer = trama(TRAMA, &json!({ "cmd": "X" }));
        buffer.extend(trama(PING, &json!({})));
        let mitad = buffer.split_off(5);
        let mut b = buffer;
        assert_eq!(
            sacar_trama(&mut b),
            Ok(None),
            "todavía no llegó el encabezado entero"
        );
        b.extend(mitad);
        assert_eq!(
            sacar_trama(&mut b),
            Ok(Some((TRAMA, json!({ "cmd": "X" }))))
        );
        assert_eq!(sacar_trama(&mut b), Ok(Some((PING, json!({})))));
        assert!(b.is_empty());

        let mut gigante = Vec::new();
        gigante.extend_from_slice(&TRAMA.to_le_bytes());
        gigante.extend_from_slice(&(u32::MAX).to_le_bytes());
        assert_eq!(sacar_trama(&mut gigante), Err(()));
    }
}
