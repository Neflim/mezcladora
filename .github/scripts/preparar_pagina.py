"""Arma la carpeta que se publica en Cloudflare Pages.

Copia «pagina», le suma la versión más nueva de cada parte (bajada de los
releases de este repositorio) y escribe versiones.json, que la página lee
para mostrar el número de versión y el tamaño.

Cloudflare Pages no acepta archivos de más de 25 MiB; el .exe va comprimido.
"""

import json
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

REPO = os.environ["GITHUB_REPOSITORY"]
SALIDA = Path("dist")
DESCARGAS = SALIDA / "descargas"
LIMITE = 25 * 1024 * 1024

# clave: (archivo del release, archivo que se publica)
APPS = {
    "android": ("mezcladora.apk", "mezcladora.apk"),
    "pc": ("mezcladora.exe", "mezcladora-pc.zip"),
}


def gh(*args):
    return subprocess.run(["gh", *args], check=True, capture_output=True, text=True).stdout


def main():
    shutil.rmtree(SALIDA, ignore_errors=True)
    shutil.copytree("pagina", SALIDA)
    DESCARGAS.mkdir()
    # Vienen del más nuevo al más viejo; paginamos para no perder releases después de 100.
    paginas = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    releases = [r for pagina in paginas for r in pagina]

    versiones = {}
    for clave, (original, publicado) in APPS.items():
        rel = next(
            (r for r in releases if not r["draft"] and any(a["name"] == original for a in r["assets"])),
            None,
        )
        if rel is None:
            sys.exit(f"No hay ningún release publicado con {original}")
        tag = rel["tag_name"]
        gh("release", "download", tag, "--repo", REPO, "--pattern", original, "--dir", "bajado", "--clobber")
        bajado = Path("bajado") / original
        destino = DESCARGAS / publicado
        if publicado.endswith(".zip"):
            with zipfile.ZipFile(destino, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
                z.write(bajado, original)
                # Los asistentes para FPS y Discord van junto con el programa de la PC.
                if clave == "pc":
                    for extra in (
                        "habilitar-fps.cmd",
                        "habilitar-fps.ps1",
                        "conectar-discord.cmd",
                        "conectar-discord.ps1",
                    ):
                        z.write(Path("herramientas") / extra, extra)
        else:
            shutil.copy(bajado, destino)
        tamano = destino.stat().st_size
        if tamano > LIMITE:
            sys.exit(f"{publicado} pesa {tamano} bytes: Cloudflare Pages acepta hasta 25 MiB")
        versiones[clave] = {
            "archivo": f"descargas/{publicado}",
            # v0.1.0-build.3 → 0.1.0
            "version": tag.lstrip("v").split("-build.")[0],
            "tamano": tamano,
        }
        print(f"{clave}: {tag} → {publicado} ({tamano / 1048576:.1f} MB)")

    (SALIDA / "versiones.json").write_text(json.dumps(versiones, indent=2))


if __name__ == "__main__":
    main()
