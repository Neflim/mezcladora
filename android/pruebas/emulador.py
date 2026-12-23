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
            if n.get("resource-id") == id_ and 150 < centro_y(n) < alto - 330:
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


def al_costado(id_):
    """Corre las columnas de costado hasta que esa quede entera a la vista."""
    ancho = int(re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1][0])
    for hacia in (1, -1):
        for _ in range(6):
            for n in nodos():
                if n.get("resource-id") == id_:
                    x1, _, x2, _ = map(int, re.findall(r"\d+", n.get("bounds")))
                    if x2 - x1 > 150 and x1 >= 0 and x2 <= ancho:
                        return n
            desde, hasta = (ancho * 3 // 4, ancho // 4) if hacia == 1 else (ancho // 4, ancho * 3 // 4)
            shell(f"input swipe {desde} 900 {hasta} 900 300")
            time.sleep(0.7)
    return None


def arrastrar(nodo, cuanto):
    """Mueve una columna para arriba (negativo) o para abajo, en píxeles."""
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", nodo.get("bounds")))
    x, y = (x1 + x2) // 2, (y1 + y2) // 2
    shell(f"input swipe {x} {y} {x} {y + cuanto} 500")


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

print("1. La primera vez: el programa, y conectar escribiendo la IP")
tocar(exigir(buscar("programa-listo"), "el paso de bajar el programa"))
tocar(exigir(buscar("No aparece mi PC"), "el botón «No aparece mi PC»"))
campo = exigir(a_la_vista("ip"), "el campo de la IP")
tocar(campo)
time.sleep(0.5)
shell("input text 10.0.2.2")
captura("1-buscar")
shell("input keyevent 66")  # Enter: «Conectar» desde el teclado
if buscar("tecla-1", segundos=8) is None:
    tocar(exigir(a_la_vista("conectar"), "el botón Conectar"))

print("2. Emparejar con el número de la PC")
exigir(buscar("tecla-1"), "el teclado de números")
captura("2-codigo")
for numero in codigo_de_la_pc():
    tocar(exigir(buscar(f"tecla-{numero}"), f"la tecla {numero}"))

print("3. Ver la consola")
exigir(buscar("app-general"), "la columna de toda la PC")
exigir(al_costado("app-discord.exe"), "la columna de Discord")
captura("3-sonido")

print("4. Silenciar Discord: tiene que ir a la PC y volver")
tocar(exigir(al_costado("silencio-discord.exe"), "el botón de silencio de Discord"))
exigir(buscar(descripcion="Activar el sonido de Discord"), "Discord en silencio")
captura("4-silencio")

print("4b. Arrastrar «Toda la PC» para abajo")
arrastrar(exigir(al_costado("volumen-general"), "el deslizador de toda la PC"), 300)
time.sleep(1.5)
captura("4b-volumen")

print("5. Discord: cada persona del canal, silenciarme y silenciar a una")
tocar(exigir(buscar("ir-Discord"), "Discord en la barra de abajo"))
tocar(exigir(buscar("discord-mi-silencio"), "el botón de silenciarme"))
exigir(buscar_texto("Silenciado"), "mi silencio activo en Discord")
exigir(buscar("app-discord-2"), "Anita en el canal de Discord")
exigir(buscar("app-discord-3"), "beto en el canal de Discord")
captura("5-discord")
tocar(exigir(buscar("silencio-discord-2"), "el botón de silencio de Anita"))
exigir(buscar(descripcion="Activar el sonido de Anita"), "Anita en silencio")
captura("6-discord-silencio")
shell("input keyevent 4")  # Atrás: vuelve a Sonido
exigir(buscar("consola"), "la consola después de Discord")

print("6. Música: lo que suena, cambiar de reproductor y pasar a la siguiente")
exigir(buscar("medios"), "la fila de la música")
exigir(buscar_texto("Canción de prueba 1"), "la canción de prueba")
tocar(exigir(buscar("medios-siguiente"), "el botón Siguiente"))
exigir(buscar_texto("Canción de prueba 2"), "la canción siguiente")
tocar(exigir(buscar("medios-abrir"), "la fila de la música"))
tocar(exigir(a_la_vista("medios-fuente-1"), "el reproductor Chrome"))
exigir(buscar_texto("YouTube · Chrome"), "el video al cambiar de reproductor")
tocar(exigir(a_la_vista("medios-fuente-0"), "el reproductor Spotify"))
exigir(buscar_texto("La Banda de Mentira · Spotify"), "la canción de Spotify al volver")
captura("8-musica")
tocar(exigir(buscar(descripcion="Pausar"), "el botón Pausar"))
exigir(buscar(descripcion="Reproducir"), "la música en pausa")
shell("input keyevent 4")  # Atrás

print("7. Micrófono: silenciarlo desde el celu")
tocar(exigir(buscar("silencio-microfono"), "el botón del micrófono"))
exigir(buscar(descripcion="Activar el micrófono"), "el micrófono en silencio")

print("8. Modos: guardar «Juego» y ponerlo")
tocar(exigir(buscar("ir-Modos"), "Modos en la barra de abajo"))
tocar(exigir(buscar("nueva-escena"), "el botón para guardar un modo"))
tocar(exigir(buscar("nombre-escena"), "el campo del nombre del modo"))
shell("input text Juego")
shell("input keyevent 66")  # Enter: guarda
boton = buscar("guardar-escena", segundos=2)
if boton is not None:
    tocar(boton)
exigir(buscar("escena-0"), "el modo guardado")
# El modo guardó el micrófono en silencio: se prende y, al ponerlo, se tiene que volver a silenciar.
tocar(exigir(buscar("ir-Sonido"), "Sonido en la barra de abajo"))
tocar(exigir(buscar("silencio-microfono"), "el botón del micrófono"))
exigir(buscar(descripcion="Silenciar el micrófono"), "el micrófono prendido")
tocar(exigir(buscar("ir-Modos"), "Modos en la barra de abajo"))
tocar(exigir(buscar("escena-0"), "el modo guardado"))
captura("9-modo")
tocar(exigir(buscar("ir-Sonido"), "Sonido en la barra de abajo"))
exigir(buscar(descripcion="Activar el micrófono"), "el micrófono silenciado por el modo")

print("9. Rendimiento: FPS, placa de video, CPU, RAM y tabla de procesos")
tocar(exigir(buscar("ir-Más"), "Más en la barra de abajo"))
captura("10-mas")
tocar(exigir(a_la_vista("mas-rendimiento"), "Rendimiento en Más"))
exigir(buscar("fps"), "los FPS")
exigir(buscar_texto("Juego de prueba"), "el juego que mide los FPS")
exigir(buscar("gpu"), "la placa de video")
exigir(a_la_vista("cpu"), "la tarjeta de CPU")
exigir(buscar_texto("AMD Ryzen 5 5600X (de prueba)"), "el nombre de la CPU")
tocar(exigir(a_la_vista("procesos-ram"), "la columna RAM de la tabla de procesos"))
exigir(a_la_vista("proceso-0"), "el primer proceso en la tabla")
captura("10-rendimiento")
shell("input keyevent 4")  # Atrás

print("9b. Apariencia clara y oscura")
tocar(exigir(a_la_vista("apariencia-Clara"), "la apariencia clara"))
time.sleep(1)
captura("10b-clara")
tocar(exigir(a_la_vista("apariencia-Oscura"), "la apariencia oscura"))

print("10. Ordenar: ocultar Spotify")
tocar(exigir(a_la_vista("mas-ordenar"), "Ordenar la lista"))
tocar(exigir(a_la_vista("ocultar-spotify.exe"), "el botón para ocultar Spotify"))
captura("11-ordenar")
tocar(exigir(buscar("ir-Sonido"), "Sonido en la barra de abajo"))
exigir(al_costado("app-chrome.exe"), "la columna de Chrome")
if al_costado("app-spotify.exe") is not None:
    raise SystemExit("Spotify sigue en la consola")

print("11. Cerrar y volver a abrir: entra sin pedir el número")
shell("input keyevent 3")  # Inicio
time.sleep(2)
shell(f"am start -W -n {ACTIVIDAD}")
exigir(buscar("app-general"), "la consola al volver")
if buscar("tecla-1", segundos=1) is not None:
    raise SystemExit("Volvió a pedir el número")
captura("7-vuelta")

print("Todo bien.")
