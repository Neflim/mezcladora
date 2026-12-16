#!/usr/bin/env python3
"""Un Discord de mentira para probar la Mezcladora sin Discord.

Atiende la conexión local (socket Unix discord-ipc-0, como Discord en Linux) y el
canje de tokens por HTTP. Hay un canal «General» con Ana y Beto; Ana habla cada tanto.

Uso: discord_falso.py <carpeta-del-socket> [puerto-http]
Escribe en la salida cada cambio que recibe, por ejemplo «SET 2 volumen=150 silencio=None».
"""

import json
import os
import socket
import struct
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import parse_qs

carpeta = sys.argv[1]
puerto = int(sys.argv[2]) if len(sys.argv) > 2 else 47900
TOKEN = "token-falso"
YO = {"id": "1", "username": "yo", "avatar": None}

personas = {
    "1": {"user": YO, "nick": None, "volume": 100, "mute": False},
    "2": {"user": {"id": "2", "username": "ana", "global_name": "Ana", "avatar": None}, "nick": "Anita", "volume": 100, "mute": False},
    "3": {"user": {"id": "3", "username": "beto", "avatar": None}, "nick": None, "volume": 100, "mute": False},
}
voz_propia = {"mute": False, "deaf": False}
cuenta = {"authorize": 0}


def decir(texto):
    print(texto, flush=True)


class Tokens(BaseHTTPRequestHandler):
    def do_POST(self):
        largo = int(self.headers.get("Content-Length", 0))
        campos = {k: v[0] for k, v in parse_qs(self.rfile.read(largo).decode()).items()}
        ok = campos.get("client_secret") == "secreto" and (
            campos.get("code") == "codigo-falso" or campos.get("grant_type") == "refresh_token"
        )
        cuerpo = {"access_token": TOKEN, "refresh_token": "r", "expires_in": 604800, "token_type": "Bearer"} if ok \
            else {"error": "invalid_grant"}
        datos = json.dumps(cuerpo).encode()
        self.send_response(200 if ok else 400)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(datos)))
        self.end_headers()
        self.wfile.write(datos)
        decir(f"TOKEN {campos.get('grant_type')} {'ok' if ok else 'mal'}")

    def log_message(self, *args):
        pass


def trama(op, datos):
    j = json.dumps(datos).encode()
    return struct.pack("<II", op, len(j)) + j


def leer(conexion, n):
    datos = b""
    while len(datos) < n:
        pedazo = conexion.recv(n - len(datos))
        if not pedazo:
            raise ConnectionError
        datos += pedazo
    return datos


def atender(conexion):
    bloqueo = threading.Lock()
    suscripto = threading.Event()

    def mandar(op, datos):
        with bloqueo:
            conexion.sendall(trama(op, datos))

    def hablar():
        while True:
            time.sleep(0.7)
            if not suscripto.is_set():
                continue
            for evt in ("SPEAKING_START", "SPEAKING_STOP"):
                try:
                    mandar(1, {"cmd": "DISPATCH", "evt": evt, "data": {"user_id": "2", "channel_id": "500"}})
                except OSError:
                    return
                time.sleep(0.7)

    threading.Thread(target=hablar, daemon=True).start()
    try:
        while True:
            op, largo = struct.unpack("<II", leer(conexion, 8))
            msg = json.loads(leer(conexion, largo))
            if op == 0:
                mandar(1, {"cmd": "DISPATCH", "evt": "READY", "data": {"v": 1, "user": YO}})
                continue
            cmd, nonce, args = msg.get("cmd"), msg.get("nonce"), msg.get("args", {})
            if cmd == "AUTHORIZE":
                cuenta["authorize"] += 1
                decir(f"AUTHORIZE {args.get('scopes')}")
                mandar(1, {"cmd": cmd, "nonce": nonce, "data": {"code": "codigo-falso"}})
            elif cmd == "AUTHENTICATE":
                if args.get("access_token") == TOKEN:
                    decir("AUTHENTICATE ok")
                    mandar(1, {"cmd": cmd, "nonce": nonce, "data": {"user": YO, "scopes": ["rpc"]}})
                else:
                    mandar(1, {"cmd": cmd, "evt": "ERROR", "nonce": nonce, "data": {"code": 4009, "message": "Invalid token"}})
            elif cmd in ("SUBSCRIBE", "UNSUBSCRIBE"):
                if msg.get("evt") == "SPEAKING_START":
                    (suscripto.set if cmd == "SUBSCRIBE" else suscripto.clear)()
                mandar(1, {"cmd": cmd, "nonce": nonce, "data": {"evt": msg.get("evt")}})
            elif cmd == "GET_SELECTED_VOICE_CHANNEL":
                canal = {"id": "500", "name": "General", "type": 2, "voice_states": list(personas.values())}
                mandar(1, {"cmd": cmd, "nonce": nonce, "data": canal})
            elif cmd == "GET_VOICE_SETTINGS":
                mandar(1, {"cmd": cmd, "nonce": nonce, "data": dict(voz_propia)})
            elif cmd == "SET_VOICE_SETTINGS":
                if "deaf" in args:
                    voz_propia["deaf"] = bool(args["deaf"])
                    if voz_propia["deaf"]:
                        voz_propia["mute"] = True
                if "mute" in args:
                    voz_propia["mute"] = bool(args["mute"])
                    if not voz_propia["mute"]:
                        voz_propia["deaf"] = False
                decir(f"YO mute={voz_propia['mute']} deaf={voz_propia['deaf']}")
                mandar(1, {"cmd": cmd, "nonce": nonce, "data": dict(voz_propia)})
                mandar(1, {"cmd": "DISPATCH", "evt": "VOICE_SETTINGS_UPDATE", "data": dict(voz_propia)})
            elif cmd == "SET_USER_VOICE_SETTINGS":
                p = personas[args["user_id"]]
                if "volume" in args:
                    p["volume"] = args["volume"]
                if "mute" in args:
                    p["mute"] = args["mute"]
                decir(f"SET {args['user_id']} volumen={args.get('volume')} silencio={args.get('mute')}")
                mandar(1, {"cmd": cmd, "nonce": nonce, "data": {"user_id": args["user_id"], "volume": p["volume"], "mute": p["mute"]}})
                mandar(1, {"cmd": "DISPATCH", "evt": "VOICE_STATE_UPDATE", "data": p})
    except (ConnectionError, OSError, struct.error):
        decir("DESCONECTADO")


def main():
    threading.Thread(target=HTTPServer(("127.0.0.1", puerto), Tokens).serve_forever, daemon=True).start()
    ruta = os.path.join(carpeta, "discord-ipc-0")
    if os.path.exists(ruta):
        os.remove(ruta)
    servidor = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    servidor.bind(ruta)
    servidor.listen()
    decir(f"Discord falso en {ruta}, tokens en http://127.0.0.1:{puerto}")
    while True:
        conexion, _ = servidor.accept()
        decir("CONECTADO")
        threading.Thread(target=atender, args=(conexion,), daemon=True).start()


if __name__ == "__main__":
    main()
