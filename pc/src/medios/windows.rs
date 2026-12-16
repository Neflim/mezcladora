//! Los controles multimedia de Windows (GlobalSystemMediaTransportControls).

use windows::Media::Control::{
    GlobalSystemMediaTransportControlsSession as Sesion,
    GlobalSystemMediaTransportControlsSessionManager as Gestor,
    GlobalSystemMediaTransportControlsSessionMediaProperties as Propiedades,
    GlobalSystemMediaTransportControlsSessionPlaybackStatus as EstadoReproduccion,
};
use windows::Storage::Streams::DataReader;
use windows::Win32::System::Com::{COINIT_MULTITHREADED, CoInitializeEx};

use super::{AccionMedios, Fuente, FuenteMedios, InfoMedios, nombre_de_app};
use crate::audio::base64;

/// Las tapas más grandes que esto no se mandan.
const TAPA_MAXIMA: u64 = 1_500_000;
const INTENTOS_TAPA: u8 = 3;

pub struct Gsmtc {
    gestor: Gestor,
    /// Si el usuario eligió un reproductor puntual (su `SourceAppUserModelId`).
    elegida: Option<String>,
    /// La tapa ya leída para «título + artista» (y cuántos intentos se hicieron si todavía no cargaba).
    tapa: Option<(String, Option<String>, u8)>,
}

impl Gsmtc {
    pub fn new() -> windows::core::Result<Self> {
        unsafe { CoInitializeEx(None, COINIT_MULTITHREADED).ok()? };
        let gestor = Gestor::RequestAsync()?.join()?;
        Ok(Self {
            gestor,
            elegida: None,
            tapa: None,
        })
    }

    fn sesiones_validas(&self) -> Vec<(String, Sesion, Propiedades, String)> {
        let mut salida = Vec::new();
        let Ok(lista) = self.gestor.GetSessions() else {
            return salida;
        };
        let cantidad = lista.Size().unwrap_or(0);
        for i in 0..cantidad {
            let Ok(sesion) = lista.GetAt(i) else {
                continue;
            };
            let Ok(propiedades) = sesion
                .TryGetMediaPropertiesAsync()
                .and_then(|p| p.join())
            else {
                continue;
            };
            let Ok(titulo) = propiedades.Title().map(|t| t.to_string_lossy()) else {
                continue;
            };
            if titulo.trim().is_empty() {
                continue;
            }
            let id = sesion
                .SourceAppUserModelId()
                .map(|a| a.to_string_lossy())
                .unwrap_or_default();
            if id.is_empty() || salida.iter().any(|(existente, _, _, _)| existente == &id) {
                continue;
            }
            salida.push((id, sesion, propiedades, titulo));
        }
        salida
    }

    fn sesion_objetivo(&self) -> Option<Sesion> {
        if let Some(elegida) = &self.elegida
            && let Ok(lista) = self.gestor.GetSessions()
        {
            let cantidad = lista.Size().unwrap_or(0);
            for i in 0..cantidad {
                if let Ok(sesion) = lista.GetAt(i)
                    && let Ok(id) = sesion.SourceAppUserModelId()
                    && id.to_string_lossy() == *elegida
                {
                    return Some(sesion);
                }
            }
        }
        self.gestor.GetCurrentSession().ok()
    }

    fn tapa(&mut self, clave: &str, propiedades: &Propiedades) -> Option<String> {
        if let Some((guardada, tapa, intentos)) = &self.tapa
            && guardada == clave
        {
            if tapa.is_some() || *intentos >= INTENTOS_TAPA {
                return tapa.clone();
            }
            let nueva = leer_tapa(propiedades);
            let siguiente = *intentos + 1;
            self.tapa = Some((clave.to_string(), nueva.clone(), siguiente));
            return nueva;
        }
        let nueva = leer_tapa(propiedades);
        self.tapa = Some((clave.to_string(), nueva.clone(), 1));
        nueva
    }
}

/// Lee la imagen entera. Si todavía no está (pasa justo al cambiar de canción), se intenta la próxima vez.
fn leer_tapa(propiedades: &Propiedades) -> Option<String> {
    let referencia = propiedades.Thumbnail().ok()?;
    let flujo = referencia.OpenReadAsync().ok()?.join().ok()?;
    let tamano = flujo.Size().ok()?;
    if tamano == 0 || tamano > TAPA_MAXIMA {
        return None;
    }
    let lector = DataReader::CreateDataReader(&flujo).ok()?;
    lector.LoadAsync(tamano as u32).ok()?.join().ok()?;
    let mut bytes = vec![0u8; tamano as usize];
    lector.ReadBytes(&mut bytes).ok()?;
    Some(base64(&bytes))
}

impl Fuente for Gsmtc {
    fn leer(&mut self) -> Option<InfoMedios> {
        let sesiones = self.sesiones_validas();
        if sesiones.is_empty() {
            self.elegida = None;
            self.tapa = None;
            return None;
        }
        let actual_windows = self
            .gestor
            .GetCurrentSession()
            .ok()
            .and_then(|s| s.SourceAppUserModelId().ok())
            .map(|a| a.to_string_lossy());
        let indice = self
            .elegida
            .as_ref()
            .and_then(|id| sesiones.iter().position(|(s_id, _, _, _)| s_id == id))
            .or_else(|| {
                self.elegida = None;
                actual_windows
                    .as_ref()
                    .and_then(|id| sesiones.iter().position(|(s_id, _, _, _)| s_id == id))
            })
            .unwrap_or(0);

        let fuentes: Vec<FuenteMedios> = sesiones
            .iter()
            .enumerate()
            .map(|(i, (id, _, _, titulo))| FuenteMedios {
                id: id.clone(),
                app: nombre_de_app(id),
                titulo: titulo.clone(),
                activa: i == indice,
            })
            .collect();

        let (id, sesion, propiedades, titulo) = &sesiones[indice];
        let artista = propiedades
            .Artist()
            .map(|a| a.to_string_lossy())
            .unwrap_or_default();
        let app = nombre_de_app(id);
        let reproduciendo = sesion
            .GetPlaybackInfo()
            .and_then(|info| info.PlaybackStatus())
            .is_ok_and(|estado| estado == EstadoReproduccion::Playing);
        let (posicion, duracion) = sesion
            .GetTimelineProperties()
            .ok()
            .and_then(|t| {
                let inicio = t.StartTime().ok()?.duration;
                let fin = t.EndTime().ok()?.duration;
                let pos = t.Position().ok()?.duration;
                let largo = fin.saturating_sub(inicio);
                if largo <= 0 {
                    return None;
                }
                let transcurrido = pos.saturating_sub(inicio).clamp(0, largo);
                Some((
                    (transcurrido / 10_000_000) as u32,
                    (largo / 10_000_000) as u32,
                ))
            })
            .map_or((None, None), |(p, d)| (Some(p), Some(d)));
        let clave_tapa = format!("{id}\u{1}{titulo}\u{1}{artista}");
        let tapa = self.tapa(&clave_tapa, propiedades);
        Some(InfoMedios {
            titulo: titulo.clone(),
            artista,
            app,
            reproduciendo,
            tapa,
            posicion,
            duracion,
            fuentes,
        })
    }

    fn hacer(&mut self, accion: AccionMedios) {
        if let AccionMedios::ElegirFuente(id) = accion {
            self.elegida = (!id.is_empty()).then_some(id);
            return;
        }
        let Some(sesion) = self.sesion_objetivo() else {
            return;
        };
        let pedido = match accion {
            AccionMedios::PlayPausa => sesion.TryTogglePlayPauseAsync(),
            AccionMedios::Siguiente => sesion.TrySkipNextAsync(),
            AccionMedios::Anterior => sesion.TrySkipPreviousAsync(),
            AccionMedios::ElegirFuente(_) | AccionMedios::Despertar => return,
        };
        if let Ok(pedido) = pedido {
            let _ = pedido.join();
        }
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    /// En Windows de verdad: los controles multimedia tienen que abrir (sin nada sonando da `None`).
    #[test]
    #[ignore = "necesita Windows: lo corre GitHub Actions"]
    fn abre_los_controles_multimedia() {
        let mut medios = Gsmtc::new().expect("no se pudieron abrir los controles multimedia");
        let _ = medios.leer();
    }
}
