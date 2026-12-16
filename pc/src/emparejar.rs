//! Los celus que pueden controlar esta PC.
//!
//! Cada celu emparejado tiene un token que la PC inventa al emparejar; se guarda
//! en `emparejados.json` en la carpeta de datos.

use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};

/// Cuántas veces se puede errar el código antes de tener que empezar de nuevo.
pub const INTENTOS: u32 = 3;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Celu {
    pub equipo: String,
    pub nombre: String,
    pub token: String,
}

pub struct Emparejados {
    archivo: PathBuf,
    celus: Vec<Celu>,
}

impl Emparejados {
    /// Si el archivo no está o está dañado, arranca sin celus: lo peor que pasa es volver a emparejar.
    pub fn cargar(carpeta: &Path) -> Self {
        let archivo = carpeta.join("emparejados.json");
        let celus = fs::read_to_string(&archivo)
            .ok()
            .and_then(|texto| serde_json::from_str(&texto).ok())
            .unwrap_or_default();
        Self { archivo, celus }
    }

    pub fn valido(&self, equipo: &str, token: &str) -> bool {
        !token.is_empty()
            && self.celus.iter().any(|c| {
                c.equipo == equipo && igual_constante(c.token.as_bytes(), token.as_bytes())
            })
    }

    /// Empareja un celu (o lo vuelve a emparejar) y devuelve su token nuevo.
    pub fn agregar(&mut self, equipo: &str, nombre: &str) -> io::Result<String> {
        let token = aleatorio_hex(16);
        self.celus.retain(|c| c.equipo != equipo);
        self.celus.push(Celu {
            equipo: equipo.to_string(),
            nombre: nombre.to_string(),
            token: token.clone(),
        });
        self.guardar()?;
        Ok(token)
    }

    // Los usa el menú de la bandeja, que solo existe en Windows.
    #[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
    pub fn olvidar_todos(&mut self) -> io::Result<()> {
        self.celus.clear();
        self.guardar()
    }

    #[cfg_attr(not(any(windows, chequeo_windows)), allow(dead_code))]
    pub fn cantidad(&self) -> usize {
        self.celus.len()
    }

    fn guardar(&self) -> io::Result<()> {
        if let Some(carpeta) = self.archivo.parent() {
            fs::create_dir_all(carpeta)?;
        }
        let temporal = self.archivo.with_extension("json.tmp");
        fs::write(&temporal, serde_json::to_string_pretty(&self.celus)?)?;
        fs::rename(temporal, &self.archivo)
    }
}

fn igual_constante(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diferencia = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diferencia |= x ^ y;
    }
    diferencia == 0
}

/// Un código de 4 números, con ceros adelante si hace falta: «0427».
pub fn codigo_nuevo() -> String {
    let numero = getrandom::u32().expect("el sistema no dio números al azar");
    format!("{:04}", numero % 10_000)
}

fn aleatorio_hex(bytes: usize) -> String {
    let mut buffer = vec![0u8; bytes];
    getrandom::fill(&mut buffer).expect("el sistema no dio números al azar");
    buffer.iter().map(|b| format!("{b:02x}")).collect()
}

/// Deja un nombre de celu presentable: sin saltos de línea y no muy largo.
pub fn limpiar_nombre(nombre: &str) -> String {
    let limpio: String = nombre
        .chars()
        .filter(|c| !c.is_control())
        .take(40)
        .collect();
    let limpio = limpio.trim();
    if limpio.is_empty() {
        "Un celu".to_string()
    } else {
        limpio.to_string()
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    fn carpeta_temporal(nombre: &str) -> PathBuf {
        let carpeta =
            std::env::temp_dir().join(format!("mezcladora-prueba-{nombre}-{}", aleatorio_hex(4)));
        fs::create_dir_all(&carpeta).unwrap();
        carpeta
    }

    #[test]
    fn empareja_y_recuerda() {
        let carpeta = carpeta_temporal("recuerda");
        let mut e = Emparejados::cargar(&carpeta);
        assert_eq!(e.cantidad(), 0);
        let token = e.agregar("celu-1", "Pixel").unwrap();
        assert_eq!(token.len(), 32);
        assert!(e.valido("celu-1", &token));
        assert!(!e.valido("celu-2", &token));
        assert!(!e.valido("celu-1", "otro"));
        assert!(!e.valido("celu-1", ""));

        // Volver a emparejar el mismo celu reemplaza el token anterior.
        let nuevo = e.agregar("celu-1", "Pixel").unwrap();
        assert!(!e.valido("celu-1", &token));
        assert!(e.valido("celu-1", &nuevo));
        assert_eq!(e.cantidad(), 1);

        let leido = Emparejados::cargar(&carpeta);
        assert!(leido.valido("celu-1", &nuevo));

        e.olvidar_todos().unwrap();
        assert!(!Emparejados::cargar(&carpeta).valido("celu-1", &nuevo));
        fs::remove_dir_all(carpeta).unwrap();
    }

    #[test]
    fn un_archivo_danado_no_rompe_nada() {
        let carpeta = carpeta_temporal("danado");
        fs::write(carpeta.join("emparejados.json"), "{esto no es json").unwrap();
        assert_eq!(Emparejados::cargar(&carpeta).cantidad(), 0);
        fs::remove_dir_all(carpeta).unwrap();
    }

    #[test]
    fn codigos_de_cuatro_numeros() {
        for _ in 0..200 {
            let c = codigo_nuevo();
            assert_eq!(c.len(), 4);
            assert!(c.chars().all(|x| x.is_ascii_digit()));
        }
    }

    #[test]
    fn nombres_limpios() {
        assert_eq!(limpiar_nombre("  Pixel\n7  "), "Pixel7");
        assert_eq!(limpiar_nombre(""), "Un celu");
        assert_eq!(limpiar_nombre(&"a".repeat(100)).len(), 40);
    }
}
