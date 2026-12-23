//! Avisa en el Wi-Fi que esta PC tiene la Mezcladora (mDNS), así el celu la encuentra solo.

use std::net::{IpAddr, Ipv4Addr, UdpSocket};
use std::time::Duration;

use mdns_sd::{ServiceDaemon, ServiceInfo};

pub const SERVICIO: &str = "_mezcladora._tcp.local.";

/// Hay que guardar lo que devuelve: al soltarlo se deja de anunciar.
pub fn anunciar(pc: &str, puerto: u16) -> Option<ServiceDaemon> {
    let daemon = ServiceDaemon::new().ok()?;
    // Un nombre propio, para no pisar el que Windows ya anuncia para la PC.
    let host = format!("mezcladora-{}.local.", nombre_de_host(pc));
    let ip_inicial = ip_local_v4();
    let info = construir_info(pc, &host, puerto, ip_inicial)?;
    daemon.register(info).ok()?;

    // Si la PC arranca antes de tener Wi-Fi o cambia de IP más tarde, actualizamos el anuncio
    // para que el celu siempre reciba la IPv4 real de la red local (sin WSL/Hyper-V/VPN/IPv6).
    let vigilar = daemon.clone();
    let pc_propia = pc.to_string();
    let _ = std::thread::Builder::new()
        .name("mdns-ip".into())
        .spawn(move || {
            let mut ultima = ip_inicial;
            loop {
                std::thread::sleep(Duration::from_secs(10));
                let actual = ip_local_v4();
                if actual != ultima && actual.is_some() {
                    if let Some(nueva) = construir_info(&pc_propia, &host, puerto, actual) {
                        let _ = vigilar.register(nueva);
                        ultima = actual;
                    }
                }
            }
        });

    Some(daemon)
}

fn construir_info(pc: &str, host: &str, puerto: u16, ip: Option<Ipv4Addr>) -> Option<ServiceInfo> {
    if let Some(v4) = ip {
        let ip_texto = v4.to_string();
        // Publicamos solo la IPv4 de la red local (no `enable_addr_auto`, que mete
        // interfaces virtuales de WSL/Hyper-V/VPN e IPv6 donde el servidor no escucha).
        ServiceInfo::new(
            SERVICIO,
            pc,
            host,
            ip_texto.as_str(),
            puerto,
            &[("v", "2"), ("ip", ip_texto.as_str())][..],
        )
        .ok()
    } else {
        ServiceInfo::new(SERVICIO, pc, host, "", puerto, &[("v", "2")][..])
            .ok()
            .map(ServiceInfo::enable_addr_auto)
    }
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

/// La IPv4 de la PC en la red de la casa. No manda nada: solo pregunta por dónde saldría.
pub fn ip_local_v4() -> Option<Ipv4Addr> {
    let socket = UdpSocket::bind("0.0.0.0:0").ok()?;
    socket.connect("8.8.8.8:80").ok()?;
    match socket.local_addr().ok()?.ip() {
        IpAddr::V4(v4) if !v4.is_loopback() && !v4.is_unspecified() && !v4.is_link_local() => {
            Some(v4)
        }
        _ => None,
    }
}

/// La IP de la PC en la red de la casa.
pub fn ip_local() -> Option<IpAddr> {
    ip_local_v4().map(IpAddr::V4)
}

pub fn nombre_pc() -> String {
    std::env::var("COMPUTERNAME")
        .or_else(|_| std::env::var("HOSTNAME"))
        .ok()
        .or_else(|| std::fs::read_to_string("/etc/hostname").ok())
        .map(|n| n.trim().to_string())
        .filter(|n| !n.is_empty())
        .map(|n| {
            if crate::identidad::ES_PRUEBA {
                format!("{n} (prueba)")
            } else {
                n
            }
        })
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

    #[test]
    fn arma_anuncio_solo_con_ipv4_local() {
        let esperada = Ipv4Addr::new(192, 168, 0, 15);
        let info = construir_info(
            "ESCRITORIO",
            "mezcladora-escritorio.local.",
            47800,
            Some(esperada),
        )
        .expect("info válida");
        assert_eq!(
            info.get_property_val_str("ip"),
            Some("192.168.0.15"),
            "el TXT debe anunciar la IPv4 principal"
        );
        assert_eq!(info.get_addresses().len(), 1);
        assert!(info.get_addresses_v4().contains(&esperada));
    }
}
