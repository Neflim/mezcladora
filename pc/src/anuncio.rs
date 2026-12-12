//! Avisa en el Wi-Fi que esta PC tiene la Mezcladora (mDNS), así el celu la encuentra solo.

use std::net::{IpAddr, UdpSocket};

use mdns_sd::{ServiceDaemon, ServiceInfo};

pub const SERVICIO: &str = "_mezcladora._tcp.local.";

/// Hay que guardar lo que devuelve: al soltarlo se deja de anunciar.
pub fn anunciar(pc: &str, puerto: u16) -> Option<ServiceDaemon> {
    let daemon = ServiceDaemon::new().ok()?;
    // Un nombre propio, para no pisar el que Windows ya anuncia para la PC.
    let host = format!("mezcladora-{}.local.", nombre_de_host(pc));
    let info = ServiceInfo::new(SERVICIO, pc, &host, "", puerto, &[("v", "1")][..])
        .ok()?
        .enable_addr_auto();
    daemon.register(info).ok()?;
    Some(daemon)
}

/// Letras, números y guiones: lo único que acepta un nombre de host.
fn nombre_de_host(pc: &str) -> String {
    let limpio: String = pc
        .to_lowercase()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '-' })
        .collect();
    let limpio = limpio.trim_matches('-');
    if limpio.is_empty() {
        "pc".to_string()
    } else {
        limpio.to_string()
    }
}

/// La IP de la PC en la red de la casa. No manda nada: solo pregunta por dónde saldría.
pub fn ip_local() -> Option<IpAddr> {
    let socket = UdpSocket::bind("0.0.0.0:0").ok()?;
    socket.connect("8.8.8.8:80").ok()?;
    Some(socket.local_addr().ok()?.ip())
}

pub fn nombre_pc() -> String {
    std::env::var("COMPUTERNAME")
        .or_else(|_| std::env::var("HOSTNAME"))
        .ok()
        .or_else(|| std::fs::read_to_string("/etc/hostname").ok())
        .map(|n| n.trim().to_string())
        .filter(|n| !n.is_empty())
        .unwrap_or_else(|| "PC".to_string())
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn nombres_de_host_validos() {
        assert_eq!(nombre_de_host("ESCRITORIO-JOSUÉ"), "escritorio-josu");
        assert_eq!(nombre_de_host("Mi PC"), "mi-pc");
        assert_eq!(nombre_de_host("ñ"), "pc");
    }
}
