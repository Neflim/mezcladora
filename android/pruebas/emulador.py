#!/usr/bin/env python3
"""Prueba la app entera en un emulador contra el programa de la PC (con audio y Discord de mentira).

Uso: emulador.py <apk> <carpeta-de-capturas> <log-del-programa-de-la-pc>. Lo corre GitHub Actions.
El emulador ve a la máquina que lo corre en 10.0.2.2.
"""

import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "io.github.neflim.mezcladora"
ACTIVIDAD = f"{PAQUETE}/.MainActivity"

apk, salida, log_pc = sys.argv[1], pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3])
salida.mkdir(parents=True, exist_ok=True)


def adb(*args):
    return subprocess.run(["adb", *args], check=True, capture_output=True, timeout=120).stdout


def shell(orden):
    return adb("shell", orden).decode(errors="replace")


def captura(nombre):
    (salida / f"{nombre}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def nodos():
    for _ in range(5):
        try:
            shell("uiautomator dump /sdcard/ui.xml")
            lista = list(ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml")).iter("node"))
        except (subprocess.CalledProcessError, ET.ParseError):
            time.sleep(1)
            continue
        # El emulador a veces muestra «… isn't responding» de otra app: se toca «Wait».
        espera = [n for n in lista if n.get("resource-id") == "android:id/aerr_wait"]
        if espera:
            tocar(espera[0])
            time.sleep(1)
            continue
        return lista
    raise SystemExit("No pude leer la pantalla")


def buscar(id_=None, descripcion=None, segundos=20):
    """Espera a que aparezca un elemento con ese id (testTag) o esa descripción."""
    limite = time.time() + segundos
    while time.time() < limite:
        for n in nodos():
            if id_ and n.get("resource-id") == id_:
                return n
            if descripcion and n.get("content-desc") == descripcion:
                return n
        time.sleep(0.5)
    return None


def buscar_texto(texto, segundos=20):
    """Espera a que aparezca un elemento que muestre exactamente ese texto."""
    limite = time.time() + segundos
    while time.time() < limite:
        for n in nodos():
            if n.get("text") == texto:
                return n
        time.sleep(0.5)
    return None


def bajando(id_):
    """Busca algo de la lista que puede estar más abajo: si no está, desliza hacia arriba."""
    for _ in range(4):
        nodo = buscar(id_, segundos=3)
        if nodo is not None:
            return nodo
        shell("input swipe 540 1700 540 900 300")
        time.sleep(1)
    return None


def subir_del_todo():
    for _ in range(3):
        shell("input swipe 540 700 540 2000 200")
    time.sleep(1)


def exigir(nodo, que):
    if nodo is None:
        captura("falla")
        print(shell("uiautomator dump /dev/tty")[:4000])
        raise SystemExit(f"No apareció: {que}")
    return nodo


def tocar(nodo):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", nodo.get("bounds")))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")


def codigo_de_la_pc():
    for _ in range(40):
        codigos = re.findall(r"Código: (\d{4})", log_pc.read_text(errors="replace"))
        if codigos:
            return codigos[-1]
        time.sleep(0.25)
    raise SystemExit("La PC no mostró ningún código:\n" + log_pc.read_text(errors="replace"))


print("Instalando…")
adb("install", "-r", apk)
shell(f"am start -W -n {ACTIVIDAD}")

print("1. Conectar escribiendo la IP")
campo = exigir(buscar("ip"), "el campo de la IP")
tocar(campo)
shell("input text 10.0.2.2")
captura("1-buscar")
shell("input keyevent 66")  # Enter: «Conectar» desde el teclado
if buscar("codigo", segundos=8) is None:
    tocar(exigir(buscar("conectar"), "el botón Conectar"))

print("2. Emparejar con el código de la PC")
exigir(buscar("codigo"), "la pantalla del código")
captura("2-codigo")
shell(f"input text {codigo_de_la_pc()}")

print("3. Ver la mezcladora")
exigir(buscar("app-discord.exe"), "Discord en la lista")
exigir(buscar("app-general"), "el volumen general")
captura("3-mezcla")

print("4. Silenciar Discord: tiene que ir a la PC y volver")
tocar(exigir(buscar("silencio-discord.exe"), "el botón de silencio de Discord"))
exigir(buscar(descripcion="Activar el sonido de Discord"), "Discord en silencio")
captura("4-silencio")

print("5. Discord: ver a cada persona del canal y silenciar a una")
tocar(exigir(buscar("discord"), "la tarjeta de Discord"))
exigir(buscar("persona-2"), "Anita en el canal de Discord")
exigir(buscar("persona-3"), "beto en el canal de Discord")
captura("5-discord")
tocar(exigir(buscar("silencio-discord-2"), "el botón de silencio de Anita"))
exigir(buscar(descripcion="Activar el sonido de Anita"), "Anita en silencio")
captura("6-discord-silencio")
shell("input keyevent 4")  # Atrás: vuelve a la mezcladora
exigir(buscar("app-discord.exe"), "la mezcladora después de Discord")

print("6. Música: lo que suena y pasar a la siguiente")
exigir(buscar("medios"), "la tarjeta de lo que suena")
exigir(buscar_texto("Canción de prueba 1"), "la canción de prueba")
tocar(exigir(buscar("medios-siguiente"), "el botón Siguiente"))
exigir(buscar_texto("Canción de prueba 2"), "la canción siguiente")
tocar(exigir(buscar(descripcion="Pausar"), "el botón Pausar"))
exigir(buscar(descripcion="Reproducir"), "la música en pausa")
captura("8-musica")

print("7. Micrófono: apagarlo desde el celu")
tocar(exigir(bajando("silencio-microfono"), "el botón del micrófono"))
exigir(buscar(descripcion="Activar el sonido de Micrófono"), "el micrófono apagado")

print("8. Escenas: guardar «Juego» y aplicarla")
tocar(exigir(bajando("nueva-escena"), "el botón para guardar una escena"))
tocar(exigir(buscar("nombre-escena"), "el campo del nombre de la escena"))
shell("input text Juego")
shell("input keyevent 66")  # Enter: guarda
boton = buscar("guardar-escena", segundos=2)
if boton is not None:
    tocar(boton)
tocar(exigir(buscar("escena-0"), "la escena guardada"))
exigir(buscar_texto("✓ Juego"), "la escena aplicada")
captura("9-escena")

print("9. Rendimiento: FPS, placa de video, CPU y RAM")
tocar(exigir(bajando("rendimiento"), "la tarjeta de rendimiento"))
exigir(buscar("fps"), "los FPS")
exigir(buscar_texto("Juego de prueba"), "el juego que mide los FPS")
exigir(buscar("gpu"), "la placa de video")
captura("10-rendimiento")
shell("input keyevent 4")  # Atrás
exigir(buscar("rendimiento"), "la mezcladora después de rendimiento")

print("10. Ordenar: ocultar Spotify")
subir_del_todo()
tocar(exigir(buscar("editar"), "el botón para ordenar"))
tocar(exigir(bajando("ocultar-spotify.exe"), "el botón para ocultar Spotify"))
subir_del_todo()
tocar(exigir(buscar("editar"), "el botón para terminar de ordenar"))
exigir(bajando("app-chrome.exe"), "Chrome en la lista")
exigir(bajando("ocultas"), "el botón de las apps ocultas")
exigir(buscar_texto("Ocultas (1)"), "Spotify entre las ocultas")
if buscar("app-spotify.exe", segundos=1) is not None:
    raise SystemExit("Spotify sigue en la lista")
captura("11-ocultas")

print("11. Cerrar y volver a abrir: entra sin pedir código")
shell("input keyevent 3")  # Inicio
time.sleep(2)
shell(f"am start -W -n {ACTIVIDAD}")
exigir(buscar("app-discord.exe"), "la mezcladora al volver")
if buscar("codigo", segundos=1) is not None:
    raise SystemExit("Volvió a pedir el código")
captura("7-vuelta")

print("Todo bien.")
