//! Los controles multimedia de Windows (GlobalSystemMediaTransportControls).

use windows::Media::Control::{
    GlobalSystemMediaTransportControlsSessionManager as Gestor,
    GlobalSystemMediaTransportControlsSessionMediaProperties as Propiedades,
    GlobalSystemMediaTransportControlsSessionPlaybackStatus as EstadoReproduccion,
};
use windows::Storage::Streams::DataReader;
use windows::Win32::System::Com::{COINIT_MULTITHREADED, CoInitializeEx};

use super::{AccionMedios, Fuente, InfoMedios, nombre_de_app};
use crate::audio::base64;

/// Las tapas más grandes que esto no se mandan.
const TAPA_MAXIMA: u64 = 1_500_000;

pub struct Gsmtc {
    gestor: Gestor,
    /// La tapa ya leída para «título + artista», para no leerla en cada vuelta.
    tapa: Option<(String, String)>,
}

impl Gsmtc {
    pub fn new() -> windows::core::Result<Self> {
        unsafe { CoInitializeEx(None, COINIT_MULTITHREADED).ok()? };
        let gestor = Gestor::RequestAsync()?.join()?;
        Ok(Self { gestor, tapa: None })
    }

    fn tapa(&mut self, clave: &str, propiedades: &Propiedades) -> Option<String> {
        if let Some((guardada, tapa)) = &self.tapa
            && guardada == clave
        {
            return Some(tapa.clone());
        }
        let tapa = leer_tapa(propiedades)?;
        self.tapa = Some((clave.to_string(), tapa.clone()));
        Some(tapa)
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
        let sesion = self.gestor.GetCurrentSession().ok()?;
        let propiedades = sesion.TryGetMediaPropertiesAsync().ok()?.join().ok()?;
        let titulo = propiedades.Title().ok()?.to_string_lossy();
        if titulo.trim().is_empty() {
            return None;
        }
        let artista = propiedades
            .Artist()
            .map(|a| a.to_string_lossy())
            .unwrap_or_default();
        let app = nombre_de_app(
            &sesion
                .SourceAppUserModelId()
                .map(|a| a.to_string_lossy())
                .unwrap_or_default(),
        );
        let reproduciendo = sesion
            .GetPlaybackInfo()
            .and_then(|info| info.PlaybackStatus())
            .is_ok_and(|estado| estado == EstadoReproduccion::Playing);
        let tapa = self.tapa(&format!("{titulo}\u{1}{artista}"), &propiedades);
        Some(InfoMedios {
            titulo,
            artista,
            app,
            reproduciendo,
            tapa,
        })
    }

    fn hacer(&mut self, accion: AccionMedios) {
        let Ok(sesion) = self.gestor.GetCurrentSession() else {
            return;
        };
        let pedido = match accion {
            AccionMedios::PlayPausa => sesion.TryTogglePlayPauseAsync(),
            AccionMedios::Siguiente => sesion.TrySkipNextAsync(),
            AccionMedios::Anterior => sesion.TrySkipPreviousAsync(),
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
