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


def subir_del_todo():
    for _ in range(3):
        shell("input swipe 540 700 540 2000 200")
    time.sleep(1)


def centro_y(nodo):
    _, y1, _, y2 = map(int, re.findall(r"\d+", nodo.get("bounds")))
    return (y1 + y2) // 2


def a_la_vista(id_):
    """Sube al principio de la lista y baja de a poco hasta que el elemento quede lejos de los bordes,
    para que el toque no caiga en la barra de arriba o en la de navegación."""
    subir_del_todo()
    alto = int(re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1][1])
    for _ in range(10):
        for n in nodos():
            if n.get("resource-id") == id_ and 150 < centro_y(n) < alto - 250:
                return n
        shell(f"input swipe 540 {alto * 2 // 3} 540 {alto // 3} 400")
        time.sleep(1)
    return None


def exigir(nodo, que):
    if nodo is None:
        captura("falla")
        for n in nodos():
            datos = [n.get("resource-id"), n.get("content-desc"), n.get("text")]
            if any(datos):
                print(" | ".join(d or "-" for d in datos), n.get("bounds"))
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
time.sleep(0.5)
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
exigir(buscar("app-general"), "el volumen general")
exigir(a_la_vista("app-discord.exe"), "Discord en la lista")
captura("3-mezcla")

print("4. Silenciar Discord: tiene que ir a la PC y volver")
tocar(exigir(a_la_vista("silencio-discord.exe"), "el botón de silencio de Discord"))
exigir(buscar(descripcion="Activar el sonido de Discord"), "Discord en silencio")
captura("4-silencio")

print("5. Discord: ver a cada persona del canal, silenciarme y silenciar a una")
tocar(exigir(a_la_vista("discord"), "la tarjeta de Discord"))
exigir(buscar("discord-mi-silencio"), "el botón de silenciarme en Discord")
tocar(exigir(buscar("discord-mi-silencio"), "el botón de silenciarme"))
exigir(buscar_texto("Silenciado"), "mi silencio activo en Discord")
exigir(buscar("persona-2"), "Anita en el canal de Discord")
exigir(buscar("persona-3"), "beto en el canal de Discord")
captura("5-discord")
tocar(exigir(buscar("silencio-discord-2"), "el botón de silencio de Anita"))
exigir(buscar(descripcion="Activar el sonido de Anita"), "Anita en silencio")
captura("6-discord-silencio")
shell("input keyevent 4")  # Atrás: vuelve a la mezcladora
exigir(buscar("app-general"), "la mezcladora después de Discord")

print("6. Música: lo que suena, cambiar de reproductor y pasar a la siguiente")
exigir(a_la_vista("medios"), "la tarjeta de lo que suena")
exigir(buscar_texto("Canción de prueba 1"), "la canción de prueba")
tocar(exigir(buscar("medios-siguiente"), "el botón Siguiente"))
exigir(buscar_texto("Canción de prueba 2"), "la canción siguiente")
tocar(exigir(buscar("medios-fuente-1"), "el selector de Chrome en Medios"))
exigir(buscar_texto("Video de prueba"), "el video al cambiar de reproductor")
tocar(exigir(buscar("medios-fuente-0"), "el selector de Spotify en Medios"))
exigir(buscar_texto("Canción de prueba 2"), "la canción de Spotify al volver")
tocar(exigir(buscar(descripcion="Pausar"), "el botón Pausar"))
exigir(buscar(descripcion="Reproducir"), "la música en pausa")
captura("8-musica")

print("7. Micrófono: apagarlo desde el celu")
tocar(exigir(a_la_vista("silencio-microfono"), "el botón del micrófono"))
exigir(buscar(descripcion="Activar el sonido de Micrófono"), "el micrófono apagado")

print("8. Escenas: guardar «Juego» y aplicarla")
tocar(exigir(a_la_vista("nueva-escena"), "el botón para guardar una escena"))
tocar(exigir(buscar("nombre-escena"), "el campo del nombre de la escena"))
shell("input text Juego")
shell("input keyevent 66")  # Enter: guarda
boton = buscar("guardar-escena", segundos=2)
if boton is not None:
    tocar(boton)
exigir(a_la_vista("escena-0"), "la escena guardada")
# La escena guardó el micrófono apagado: se prende y, al aplicarla, se tiene que volver a apagar.
tocar(exigir(a_la_vista("silencio-microfono"), "el botón del micrófono"))
exigir(buscar(descripcion="Silenciar Micrófono"), "el micrófono prendido")
tocar(exigir(a_la_vista("escena-0"), "la escena guardada"))
exigir(buscar(descripcion="Activar el sonido de Micrófono"), "el micrófono apagado por la escena")
captura("9-escena")

print("9. Rendimiento: FPS, placa de video, CPU, RAM y tabla de procesos")
tocar(exigir(a_la_vista("rendimiento"), "la tarjeta de rendimiento"))
exigir(buscar("fps"), "los FPS")
exigir(buscar_texto("Juego de prueba"), "el juego que mide los FPS")
exigir(buscar("gpu"), "la placa de video")
exigir(a_la_vista("cpu"), "la tarjeta de CPU")
exigir(buscar_texto("AMD Ryzen 5 5600X (de prueba)"), "el nombre de la CPU")
exigir(a_la_vista("procesos-ram"), "la columna RAM de la tabla de procesos")
exigir(buscar("proceso-0"), "el primer proceso en la tabla")
tocar(exigir(buscar("procesos-ram"), "la columna RAM de la tabla de procesos"))
captura("10-rendimiento")
shell("input keyevent 4")  # Atrás
exigir(buscar("app-general"), "la mezcladora después de rendimiento")

print("9b. Modo claro / oscuro desde la cabecera")
tocar(exigir(a_la_vista("tema"), "el botón de tema claro/oscuro"))
exigir(buscar(descripcion="Cambiar a modo oscuro"), "modo claro activado")
captura("10b-modo-claro")
tocar(exigir(buscar("tema"), "el botón de tema para volver a oscuro"))
exigir(buscar(descripcion="Cambiar a modo claro"), "modo oscuro restaurado")

print("10. Ordenar: ocultar Spotify")
tocar(exigir(a_la_vista("editar"), "el botón para ordenar"))
tocar(exigir(a_la_vista("ocultar-spotify.exe"), "el botón para ocultar Spotify"))
tocar(exigir(a_la_vista("editar"), "el botón para terminar de ordenar"))
exigir(a_la_vista("app-chrome.exe"), "Chrome en la lista")
for _ in range(4):
    shell("input swipe 540 1700 540 700 200")  # hasta el final de la lista
time.sleep(1)
exigir(buscar("ocultas"), "el botón de las apps ocultas")
exigir(buscar_texto("Ocultas (1)"), "Spotify entre las ocultas")
if buscar("app-spotify.exe", segundos=1) is not None:
    raise SystemExit("Spotify sigue en la lista")
captura("11-ocultas")

print("11. Cerrar y volver a abrir: entra sin pedir código")
shell("input keyevent 3")  # Inicio
time.sleep(2)
shell(f"am start -W -n {ACTIVIDAD}")
exigir(a_la_vista("app-discord.exe"), "la mezcladora al volver")
if buscar("codigo", segundos=1) is not None:
    raise SystemExit("Volvió a pedir el código")
captura("7-vuelta")

print("Todo bien.")
