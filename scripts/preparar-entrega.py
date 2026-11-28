#!/usr/bin/env python3
"""Verifica que el storefront (fuente y export servido) sea 100% same-origin.

Uso (desde cualquier directorio):
    python scripts/preparar-entrega.py --local     # backend de pruebas en :8085
    python scripts/preparar-entrega.py --entrega   # puerto contratado :8081

Las capas de API usan urlApi('/api/...'), que devuelve rutas relativas al
mismo origen. Así funciona igual en http://localhost, en la IP del Wi-Fi y
detrás de un túnel HTTPS (ngrok): nunca se pide http:// desde una página https.
Este script comprueba la fuente y el export que sirve Java, para detectar
regresiones con URLs absolutas antes de la entrega.
"""
import argparse
import re
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[1]
CAPAS = (
    RAIZ / "apps/storefront/lib/g6-api.ts",
    RAIZ / "apps/storefront/lib/g6-admin-api.ts",
)
WEB = RAIZ / "apps/backend/web"
LLAMADA = re.compile(r"urlApi\(\s*(['\"`])([^'\"`]*)\1")
ABSOLUTA = re.compile(r"^(?:https?:)?//", re.IGNORECASE)
HOST_DURO = re.compile(r"https?://(?:localhost|127\.0\.0\.1)(?::\d+)?/api", re.IGNORECASE)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    grupo = ap.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--local", action="store_true", help="backend de pruebas en :8085")
    grupo.add_argument("--entrega", action="store_true", help="puerto contratado :8081")
    args = ap.parse_args()

    modo = "ENTREGA (:8081)" if args.entrega else "LOCAL (:8085)"
    fallos, total = [], 0

    for archivo in CAPAS:
        if not archivo.exists():
            fallos.append(f"No encontrado: {archivo.relative_to(RAIZ)}")
            continue
        texto = archivo.read_text(encoding="utf-8")
        if "function urlApi(" not in texto:
            fallos.append(f"Sin urlApi() en {archivo.relative_to(RAIZ)}")
            continue
        rutas = [ruta for _, ruta in LLAMADA.findall(texto)]
        if not rutas:
            fallos.append(f"Sin peticiones same-origin en {archivo.relative_to(RAIZ)}")
            continue
        total += len(rutas)
        for ruta in rutas:
            if ABSOLUTA.match(ruta) or not ruta.startswith("/api/"):
                fallos.append(f"Ruta no same-origin en {archivo.relative_to(RAIZ)}: {ruta}")

    # El export que sirve Java también debe estar libre de API URLs absolutas.
    if WEB.is_dir():
        for patron in ("*.js", "*.html", "*.txt"):
            for archivo in WEB.rglob(patron):
                if HOST_DURO.search(archivo.read_text(encoding="utf-8", errors="ignore")):
                    fallos.append(f"URL absoluta al backend en el export: {archivo.relative_to(RAIZ)}")

    if fallos:
        for fallo in fallos:
            print(fallo)
        return 1

    print(f"{total} llamadas same-origin verificadas en apps/storefront/lib ({modo})")
    print("Export servido sin URLs http://localhost/.../api: seguro detrás de HTTPS.")
    print("Recuerda: pagaya.url y la API Key se configuran en apps/backend/tienda-g6.properties.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
