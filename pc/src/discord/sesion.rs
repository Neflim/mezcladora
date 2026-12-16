//! Qué se le manda a Discord y cómo queda el estado según lo que contesta.
//! No toca la red: recibe mensajes y devuelve qué hacer, así se puede probar.

use std::collections::BTreeSet;

use serde::Serialize;
use serde_json::{Value, json};

/// Permisos que se piden al autorizar. Si Discord no acepta los de voz, se prueba solo con `rpc`.
const ALCANCES: [&[&str]; 2] = [&["rpc", "rpc.voice.read", "rpc.voice.write"], &["rpc"]];

/// Eventos del canal de voz a los que se suscribe la sesión.
const EVENTOS_CANAL: [&str; 5] = [
    "VOICE_STATE_CREATE",
    "VOICE_STATE_UPDATE",
    "VOICE_STATE_DELETE",
    "SPEAKING_START",
    "SPEAKING_STOP",
];

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Persona {
    pub id: String,
    pub nombre: String,
    pub avatar: Option<String>,
    /// De 0 a 200, como en Discord (100 es normal).
    pub volumen: u32,
    pub silencio: bool,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Situacion {
    /// Falta `discord.json` (todavía no se conectó Discord en la PC).
    #[default]
    SinConfigurar,
    /// Discord de escritorio no está abierto.
    Cerrado,
    /// Esperando que se acepte el cartel en Discord.
    Autorizando,
    SinCanal,
    Conectado,
    Error,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize)]
pub struct EstadoDiscord {
    pub situacion: Situacion,
    /// Explicación para la persona cuando algo no anda.
    pub mensaje: String,
    pub canal: Option<String>,
    pub personas: Vec<Persona>,
    /// Si tu propio micrófono está silenciado en Discord.
    pub mi_silencio: bool,
    /// Si estás ensordecido (no escuchás el canal) en Discord.
    pub ensordecido: bool,
}

impl EstadoDiscord {
    pub fn con(situacion: Situacion, mensaje: &str) -> Self {
        Self {
            situacion,
            mensaje: mensaje.to_string(),
            ..Default::default()
        }
    }
}

/// Lo que la sesión pide hacer después de leer un mensaje.
#[derive(Debug, PartialEq)]
pub enum Salida {
    /// Mandar este comando a Discord.
    Enviar(Value),
    /// Canjear este código de autorización por un token (por HTTPS) y después autenticar.
    Canjear(String),
    /// El token guardado ya no sirve: hay que borrarlo.
    OlvidarToken,
}

pub struct Sesion {
    client_id: String,
    token: Option<String>,
    alcances: usize,
    nonce: u64,
    yo: Option<String>,
    canal_id: Option<String>,
    canal_nombre: Option<String>,
    personas: Vec<Persona>,
    hablando: BTreeSet<String>,
    mi_silencio: bool,
    ensordecido: bool,
    situacion: Situacion,
    mensaje: String,
}

impl Sesion {
    /// `token` es el guardado de una vez anterior, si hay uno.
    pub fn new(client_id: &str, token: Option<String>) -> Self {
        Self {
            client_id: client_id.to_string(),
            token,
            alcances: 0,
            nonce: 0,
            yo: None,
            canal_id: None,
            canal_nombre: None,
            personas: Vec::new(),
            hablando: BTreeSet::new(),
            mi_silencio: false,
            ensordecido: false,
            situacion: Situacion::Autorizando,
            mensaje: String::new(),
        }
    }

    /// El primer mensaje (opcode 0).
    pub fn saludo(&self) -> Value {
        json!({ "v": 1, "client_id": self.client_id })
    }

    pub fn estado(&self) -> EstadoDiscord {
        let mensaje = match self.situacion {
            Situacion::Autorizando if self.token.is_none() => {
                "Aceptá el cartel de la Mezcladora en Discord.".to_string()
            }
            Situacion::SinCanal => "Entrá a un canal de voz en Discord.".to_string(),
            _ => self.mensaje.clone(),
        };
        EstadoDiscord {
            situacion: self.situacion,
            mensaje,
            canal: self.canal_nombre.clone(),
            personas: if self.situacion == Situacion::Conectado {
                self.personas.clone()
            } else {
                Vec::new()
            },
            mi_silencio: self.mi_silencio,
            ensordecido: self.ensordecido,
        }
    }

    /// Ids de las personas del canal que están hablando ahora.
    pub fn hablando(&self) -> Vec<String> {
        self.hablando.iter().cloned().collect()
    }

    pub fn en_canal(&self) -> bool {
        self.situacion == Situacion::Conectado
    }

    pub fn fallar(&mut self, mensaje: &str) {
        self.situacion = Situacion::Error;
        self.mensaje = mensaje.to_string();
    }

    fn comando(&mut self, cmd: &str, args: Value) -> Value {
        self.nonce += 1;
        json!({ "cmd": cmd, "args": args, "nonce": self.nonce.to_string() })
    }

    fn suscripcion(&mut self, cmd: &str, evt: &str, args: Value) -> Value {
        self.nonce += 1;
        json!({ "cmd": cmd, "evt": evt, "args": args, "nonce": self.nonce.to_string() })
    }

    fn autorizar(&mut self) -> Salida {
        self.situacion = Situacion::Autorizando;
        let args = json!({ "client_id": self.client_id, "scopes": ALCANCES[self.alcances] });
        Salida::Enviar(self.comando("AUTHORIZE", args))
    }

    /// Después de canjear el código (o con el token guardado).
    pub fn autenticar(&mut self, token: &str) -> Salida {
        self.token = Some(token.to_string());
        Salida::Enviar(self.comando("AUTHENTICATE", json!({ "access_token": token })))
    }

    pub fn volumen(&mut self, id: &str, volumen: u32) -> Option<Value> {
        self.puede_cambiar(id)?;
        Some(self.comando(
            "SET_USER_VOICE_SETTINGS",
            json!({ "user_id": id, "volume": volumen.min(200) }),
        ))
    }

    pub fn silencio(&mut self, id: &str, silencio: bool) -> Option<Value> {
        self.puede_cambiar(id)?;
        Some(self.comando(
            "SET_USER_VOICE_SETTINGS",
            json!({ "user_id": id, "mute": silencio }),
        ))
    }

    /// Cambia tu propio estado de silencio o ensordecido en Discord.
    pub fn mi_voz(&mut self, silencio: Option<bool>, ensordecido: Option<bool>) -> Option<Value> {
        if !matches!(self.situacion, Situacion::Conectado | Situacion::SinCanal) {
            return None;
        }
        let mut args = serde_json::Map::new();
        if let Some(s) = silencio {
            args.insert("mute".into(), Value::Bool(s));
        }
        if let Some(d) = ensordecido {
            args.insert("deaf".into(), Value::Bool(d));
        }
        if args.is_empty() {
            return None;
        }
        Some(self.comando("SET_VOICE_SETTINGS", Value::Object(args)))
    }

    fn puede_cambiar(&self, id: &str) -> Option<()> {
        (self.situacion == Situacion::Conectado && self.personas.iter().any(|p| p.id == id))
            .then_some(())
    }

    /// Un mensaje de Discord (opcode 1).
    pub fn manejar(&mut self, mensaje: &Value) -> Vec<Salida> {
        let cmd = mensaje["cmd"].as_str().unwrap_or_default();
        let evt = mensaje["evt"].as_str().unwrap_or_default();
        let datos = &mensaje["data"];

        if evt == "ERROR" {
            return self.error(cmd, datos);
        }
        match (cmd, evt) {
            ("DISPATCH", "READY") => match self.token.clone() {
                Some(token) => vec![self.autenticar(&token)],
                None => vec![self.autorizar()],
            },
            ("AUTHORIZE", _) => match datos["code"].as_str() {
                Some(codigo) => vec![Salida::Canjear(codigo.to_string())],
                None => {
                    self.fallar("Discord no devolvió la autorización.");
                    Vec::new()
                }
            },
            ("AUTHENTICATE", _) => {
                self.yo = datos["user"]["id"].as_str().map(str::to_string);
                self.situacion = Situacion::SinCanal;
                let suscribir_canal =
                    self.suscripcion("SUBSCRIBE", "VOICE_CHANNEL_SELECT", json!({}));
                let suscribir_voz =
                    self.suscripcion("SUBSCRIBE", "VOICE_SETTINGS_UPDATE", json!({}));
                let pedir_canal = self.comando("GET_SELECTED_VOICE_CHANNEL", json!({}));
                let pedir_voz = self.comando("GET_VOICE_SETTINGS", json!({}));
                vec![
                    Salida::Enviar(suscribir_canal),
                    Salida::Enviar(suscribir_voz),
                    Salida::Enviar(pedir_canal),
                    Salida::Enviar(pedir_voz),
                ]
            }
            ("GET_VOICE_SETTINGS" | "SET_VOICE_SETTINGS", _)
            | ("DISPATCH", "VOICE_SETTINGS_UPDATE") => {
                if let Some(m) = datos["mute"].as_bool() {
                    self.mi_silencio = m;
                }
                if let Some(d) = datos["deaf"].as_bool() {
                    self.ensordecido = d;
                }
                Vec::new()
            }
            ("GET_SELECTED_VOICE_CHANNEL", _) => self.cargar_canal(datos),
            ("DISPATCH", "VOICE_CHANNEL_SELECT") => {
                if datos["channel_id"].is_string() {
                    vec![Salida::Enviar(
                        self.comando("GET_SELECTED_VOICE_CHANNEL", json!({})),
                    )]
                } else {
                    self.cargar_canal(&Value::Null)
                }
            }
            ("DISPATCH", "VOICE_STATE_CREATE" | "VOICE_STATE_UPDATE") => {
                if let Some(persona) = self.persona(datos) {
                    match self.personas.iter_mut().find(|p| p.id == persona.id) {
                        Some(p) => *p = persona,
                        None => self.personas.push(persona),
                    }
                }
                Vec::new()
            }
            ("DISPATCH", "VOICE_STATE_DELETE") => {
                if let Some(id) = datos["user"]["id"].as_str() {
                    self.personas.retain(|p| p.id != id);
                    self.hablando.remove(id);
                }
                Vec::new()
            }
            ("DISPATCH", "SPEAKING_START") => {
                if let Some(id) = datos["user_id"].as_str()
                    && self.personas.iter().any(|p| p.id == id)
                {
                    self.hablando.insert(id.to_string());
                }
                Vec::new()
            }
            ("DISPATCH", "SPEAKING_STOP") => {
                if let Some(id) = datos["user_id"].as_str() {
                    self.hablando.remove(id);
                }
                Vec::new()
            }
            ("SET_USER_VOICE_SETTINGS", _) => {
                if let Some(p) = self
                    .personas
                    .iter_mut()
                    .find(|p| Some(p.id.as_str()) == datos["user_id"].as_str())
                {
                    if let Some(v) = datos["volume"].as_f64() {
                        p.volumen = (v.round() as u32).min(200);
                    }
                    if let Some(m) = datos["mute"].as_bool() {
                        p.silencio = m;
                    }
                }
                Vec::new()
            }
            _ => Vec::new(),
        }
    }

    fn error(&mut self, cmd: &str, datos: &Value) -> Vec<Salida> {
        let texto = datos["message"].as_str().unwrap_or("error desconocido");
        match cmd {
            "AUTHORIZE"
                if texto.to_lowercase().contains("scope") && self.alcances + 1 < ALCANCES.len() =>
            {
                self.alcances += 1;
                vec![self.autorizar()]
            }
            "AUTHORIZE" => {
                self.fallar(&format!(
                    "Discord no autorizó a la Mezcladora ({texto}). Si no apareció el cartel, revisá que tu usuario \
                     esté en App Testers del portal de Discord."
                ));
                Vec::new()
            }
            // El token guardado venció o lo revocaron: se borra y se vuelve a pedir permiso.
            "AUTHENTICATE" if self.token.is_some() => {
                self.token = None;
                vec![Salida::OlvidarToken, self.autorizar()]
            }
            "AUTHENTICATE" => {
                self.fallar(&format!("Discord no aceptó la autorización ({texto})."));
                Vec::new()
            }
            // Un cambio de volumen rechazado (por ejemplo, otra app maneja el audio de Discord): se ignora.
            _ => Vec::new(),
        }
    }

    fn cargar_canal(&mut self, canal: &Value) -> Vec<Salida> {
        let nuevo = canal["id"].as_str().map(str::to_string);
        let mut salidas = Vec::new();
        if nuevo != self.canal_id {
            if let Some(viejo) = self.canal_id.take() {
                for evt in EVENTOS_CANAL {
                    let s = self.suscripcion("UNSUBSCRIBE", evt, json!({ "channel_id": viejo }));
                    salidas.push(Salida::Enviar(s));
                }
            }
            if let Some(id) = &nuevo {
                for evt in EVENTOS_CANAL {
                    let s = self.suscripcion("SUBSCRIBE", evt, json!({ "channel_id": id }));
                    salidas.push(Salida::Enviar(s));
                }
            }
            self.canal_id = nuevo.clone();
        }
        self.hablando.clear();
        match nuevo {
            Some(_) => {
                let nombre = canal["name"]
                    .as_str()
                    .filter(|n| !n.is_empty())
                    .unwrap_or("Llamada");
                self.canal_nombre = Some(nombre.to_string());
                self.personas = canal["voice_states"]
                    .as_array()
                    .map(|lista| lista.iter().filter_map(|v| self.persona(v)).collect())
                    .unwrap_or_default();
                self.situacion = Situacion::Conectado;
            }
            None => {
                self.canal_nombre = None;
                self.personas.clear();
                self.situacion = Situacion::SinCanal;
            }
        }
        salidas
    }

    /// Una persona a partir de un «voice state». Uno mismo no aparece: no tiene sentido bajarse el volumen.
    fn persona(&self, v: &Value) -> Option<Persona> {
        let usuario = &v["user"];
        let id = usuario["id"].as_str()?;
        if Some(id) == self.yo.as_deref() {
            return None;
        }
        let nombre = [&v["nick"], &usuario["global_name"], &usuario["username"]]
            .into_iter()
            .filter_map(|n| n.as_str())
            .find(|n| !n.trim().is_empty())
            .unwrap_or("Alguien")
            .to_string();
        let avatar = usuario["avatar"]
            .as_str()
            .map(|hash| format!("https://cdn.discordapp.com/avatars/{id}/{hash}.png?size=64"));
        Some(Persona {
            id: id.to_string(),
            nombre,
            avatar,
            volumen: v["volume"]
                .as_f64()
                .map_or(100, |x| (x.round() as u32).min(200)),
            silencio: v["mute"].as_bool().unwrap_or(false),
        })
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    fn enviados(salidas: &[Salida]) -> Vec<String> {
        salidas
            .iter()
            .filter_map(|s| match s {
                Salida::Enviar(v) => Some(
                    format!(
                        "{} {}",
                        v["cmd"].as_str().unwrap(),
                        v["evt"].as_str().unwrap_or("")
                    )
                    .trim()
                    .to_string(),
                ),
                _ => None,
            })
            .collect()
    }

    fn voz(id: &str, usuario: &str, nick: Option<&str>, volumen: f64) -> Value {
        json!({ "user": { "id": id, "username": usuario, "avatar": "abc" }, "nick": nick, "volume": volumen, "mute": false })
    }

    fn canal() -> Value {
        json!({ "id": "500", "name": "General", "voice_states": [
            voz("1", "yo", None, 100.0), voz("2", "ana", Some("Anita"), 80.0), voz("3", "beto", None, 150.0)
        ]})
    }

    /// Una sesión ya autenticada, con el usuario propio = "1".
    fn autenticada() -> Sesion {
        let mut s = Sesion::new("123", Some("tok".into()));
        s.manejar(&json!({ "cmd": "DISPATCH", "evt": "READY", "data": {} }));
        s.manejar(&json!({ "cmd": "AUTHENTICATE", "data": { "user": { "id": "1" } } }));
        s
    }

    #[test]
    fn sin_token_pide_autorizacion_y_canjea_el_codigo() {
        let mut s = Sesion::new("123", None);
        let salidas = s.manejar(&json!({ "cmd": "DISPATCH", "evt": "READY", "data": {} }));
        assert_eq!(enviados(&salidas), ["AUTHORIZE"]);
        assert_eq!(s.estado().situacion, Situacion::Autorizando);
        assert!(s.estado().mensaje.contains("Aceptá"));
        let Salida::Enviar(auth) = &salidas[0] else {
            unreachable!()
        };
        assert_eq!(auth["args"]["scopes"][2], "rpc.voice.write");

        let salidas = s.manejar(&json!({ "cmd": "AUTHORIZE", "data": { "code": "xyz" } }));
        assert_eq!(salidas, [Salida::Canjear("xyz".into())]);
        assert_eq!(enviados(&[s.autenticar("tok")]), ["AUTHENTICATE"]);
    }

    #[test]
    fn si_no_acepta_los_permisos_de_voz_prueba_con_menos() {
        let mut s = Sesion::new("123", None);
        s.manejar(&json!({ "cmd": "DISPATCH", "evt": "READY", "data": {} }));
        let salidas = s.manejar(&json!({ "cmd": "AUTHORIZE", "evt": "ERROR", "data": { "code": 4002, "message": "Invalid scope" } }));
        let Salida::Enviar(auth) = &salidas[0] else {
            panic!()
        };
        assert_eq!(auth["args"]["scopes"], json!(["rpc"]));
    }

    #[test]
    fn si_rechaza_el_cartel_queda_en_error() {
        let mut s = Sesion::new("123", None);
        s.manejar(&json!({ "cmd": "DISPATCH", "evt": "READY", "data": {} }));
        let salidas = s.manejar(&json!({ "cmd": "AUTHORIZE", "evt": "ERROR", "data": { "code": 5000, "message": "User denied" } }));
        assert!(salidas.is_empty());
        assert_eq!(s.estado().situacion, Situacion::Error);
        assert!(s.estado().mensaje.contains("User denied"));
    }

    #[test]
    fn token_vencido_se_olvida_y_vuelve_a_pedir_permiso() {
        let mut s = Sesion::new("123", Some("viejo".into()));
        let salidas = s.manejar(&json!({ "cmd": "DISPATCH", "evt": "READY", "data": {} }));
        assert_eq!(enviados(&salidas), ["AUTHENTICATE"]);
        let salidas = s.manejar(&json!({ "cmd": "AUTHENTICATE", "evt": "ERROR", "data": { "code": 4009, "message": "Invalid token" } }));
        assert_eq!(salidas[0], Salida::OlvidarToken);
        assert_eq!(enviados(&salidas), ["AUTHORIZE"]);
    }

    #[test]
    fn carga_el_canal_sin_uno_mismo_y_se_suscribe() {
        let mut s = autenticada();
        assert_eq!(s.estado().situacion, Situacion::SinCanal);
        let salidas = s.manejar(&json!({ "cmd": "GET_SELECTED_VOICE_CHANNEL", "data": canal() }));
        assert_eq!(enviados(&salidas).len(), 5);
        assert!(
            enviados(&salidas)
                .iter()
                .all(|e| e.starts_with("SUBSCRIBE"))
        );
        let e = s.estado();
        assert_eq!(e.situacion, Situacion::Conectado);
        assert_eq!(e.canal.as_deref(), Some("General"));
        let nombres: Vec<_> = e
            .personas
            .iter()
            .map(|p| (p.nombre.as_str(), p.volumen))
            .collect();
        assert_eq!(nombres, [("Anita", 80), ("beto", 150)]);
        assert_eq!(
            e.personas[0].avatar.as_deref(),
            Some("https://cdn.discordapp.com/avatars/2/abc.png?size=64")
        );
    }

    #[test]
    fn sigue_lo_que_pasa_en_el_canal() {
        let mut s = autenticada();
        s.manejar(&json!({ "cmd": "GET_SELECTED_VOICE_CHANNEL", "data": canal() }));

        s.manejar(
            &json!({ "cmd": "DISPATCH", "evt": "SPEAKING_START", "data": { "user_id": "2" } }),
        );
        s.manejar(
            &json!({ "cmd": "DISPATCH", "evt": "SPEAKING_START", "data": { "user_id": "1" } }),
        );
        assert_eq!(s.hablando(), ["2"]);
        s.manejar(
            &json!({ "cmd": "DISPATCH", "evt": "SPEAKING_STOP", "data": { "user_id": "2" } }),
        );
        assert!(s.hablando().is_empty());

        s.manejar(&json!({ "cmd": "DISPATCH", "evt": "VOICE_STATE_CREATE", "data": voz("4", "caro", None, 100.0) }));
        s.manejar(&json!({ "cmd": "DISPATCH", "evt": "VOICE_STATE_DELETE", "data": voz("3", "beto", None, 100.0) }));
        let ids: Vec<_> = s.estado().personas.iter().map(|p| p.id.clone()).collect();
        assert_eq!(ids, ["2", "4"]);

        // Cambio pedido desde el celu y la respuesta de Discord.
        assert!(
            s.volumen("2", 250)
                .is_some_and(|v| v["args"]["volume"] == 200)
        );
        assert!(
            s.volumen("99", 50).is_none(),
            "alguien que no está en el canal"
        );
        s.manejar(&json!({ "cmd": "SET_USER_VOICE_SETTINGS", "data": { "user_id": "2", "volume": 40, "mute": true } }));
        let ana = &s.estado().personas[0];
        assert_eq!((ana.volumen, ana.silencio), (40, true));
    }

    #[test]
    fn al_salir_del_canal_se_desuscribe() {
        let mut s = autenticada();
        s.manejar(&json!({ "cmd": "GET_SELECTED_VOICE_CHANNEL", "data": canal() }));
        let salidas = s.manejar(&json!({ "cmd": "DISPATCH", "evt": "VOICE_CHANNEL_SELECT", "data": { "channel_id": null } }));
        assert!(
            enviados(&salidas)
                .iter()
                .all(|e| e.starts_with("UNSUBSCRIBE"))
        );
        assert_eq!(enviados(&salidas).len(), 5);
        assert_eq!(s.estado().situacion, Situacion::SinCanal);
        assert!(s.estado().personas.is_empty());
        assert!(s.volumen("2", 50).is_none());

        let salidas = s.manejar(&json!({ "cmd": "DISPATCH", "evt": "VOICE_CHANNEL_SELECT", "data": { "channel_id": "600" } }));
        assert_eq!(enviados(&salidas), ["GET_SELECTED_VOICE_CHANNEL"]);
    }

    #[test]
    fn sigue_y_cambia_tu_propio_silencio_y_ensordecido() {
        let mut s = autenticada();
        s.manejar(&json!({ "cmd": "GET_VOICE_SETTINGS", "data": { "mute": true, "deaf": false } }));
        assert!(s.estado().mi_silencio);
        assert!(!s.estado().ensordecido);

        let pedido = s.mi_voz(None, Some(true)).unwrap();
        assert_eq!(pedido["cmd"], "SET_VOICE_SETTINGS");
        assert_eq!(pedido["args"]["deaf"], true);

        s.manejar(&json!({
            "cmd": "DISPATCH",
            "evt": "VOICE_SETTINGS_UPDATE",
            "data": { "mute": true, "deaf": true }
        }));
        assert!(s.estado().mi_silencio);
        assert!(s.estado().ensordecido);
    }
}
