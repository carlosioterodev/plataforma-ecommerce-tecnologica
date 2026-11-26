#!/usr/bin/env python3
"""Ajusta el frontend G6 para usar SIEMPRE el mismo origen.

Uso (desde la raíz del kit):
    python scripts/preparar-entrega.py --local     # backend de pruebas en :8085
    python scripts/preparar-entrega.py --entrega   # puerto contratado :8081

API_BASE queda vacío: el navegador llama al mismo host y puerto desde el que
cargó la página. Así funciona sin reeditar nada en localhost, en la IP de la
red, con ngrok o en la entrega. La URL de PagaYa y la API Key se configuran
en g6-backend/tienda-g6.properties (nunca se versionan).
"""
import argparse
import re
from pathlib import Path

ARCHIVOS = [
    Path("g6-backend/web/js/pagaya.js"),
    Path("g6-frontend/js/pagaya.js"),
]

API_BASE_NUEVA = "const API_BASE = '';   // mismo origen: localhost, IP de red o ngrok"


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    grupo = ap.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--local", action="store_true", help="backend de pruebas en :8085")
    grupo.add_argument("--entrega", action="store_true", help="puerto contratado :8081")
    args = ap.parse_args()

    modo = "ENTREGA (:8081)" if args.entrega else "LOCAL (:8085)"

    for ruta in ARCHIVOS:
        if not ruta.exists():
            print("No encontrado: %s" % ruta)
            continue
        texto = ruta.read_text(encoding="utf-8")
        texto, n_api = re.subn(
            r"const API_BASE = '[^']*';(?:[ \t]*//[^\n]*)?",
            API_BASE_NUEVA,
            texto,
            count=1,
        )
        texto, n_demo = re.subn(
            r"const DEMO_SIN_BACKEND = (?:true|false);",
            "const DEMO_SIN_BACKEND = false;",
            texto,
            count=1,
        )
        if n_api != 1 or n_demo != 1:
            print("No se pudo actualizar %s (API_BASE=%d, DEMO=%d)" % (ruta, n_api, n_demo))
            continue
        ruta.write_text(texto, encoding="utf-8")
        print("%s -> API_BASE mismo origen (%s)" % (ruta, modo))

    print("\nRecuerda: en tienda-g6.properties usa pagaya.url=http://IP-DOCENTE:8080 "
          "y la API Key que te entregue el docente.")


if __name__ == "__main__":
    main()
