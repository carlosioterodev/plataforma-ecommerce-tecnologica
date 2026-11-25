#!/usr/bin/env python3
"""Alterna la configuración del frontend G6 entre pruebas locales y entrega.

Uso (desde la raíz del kit):
    python scripts/preparar-entrega.py --local     # backend en :8085
    python scripts/preparar-entrega.py --entrega   # backend en :8081 (contrato del taller)

Solo cambia dos líneas en los dos pagaya.js. La URL de PagaYa y la API Key se
configuran a mano en g6-backend/tienda-g6.properties (nunca se versionan).
"""
import argparse
import re
from pathlib import Path

ARCHIVOS = [
    Path("g6-backend/web/js/pagaya.js"),
    Path("g6-frontend/js/pagaya.js"),
]

PUERTO_LOCAL = "http://localhost:8085"
PUERTO_ENTREGA = "http://localhost:8081"


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    grupo = ap.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--local", action="store_true", help="usa el backend de pruebas en :8085")
    grupo.add_argument("--entrega", action="store_true", help="usa el puerto contratado :8081")
    args = ap.parse_args()

    base = PUERTO_ENTREGA if args.entrega else PUERTO_LOCAL
    modo = "ENTREGA (:8081)" if args.entrega else "LOCAL (:8085)"

    for ruta in ARCHIVOS:
        if not ruta.exists():
            print("No encontrado: %s" % ruta)
            continue
        texto = ruta.read_text(encoding="utf-8")
        texto, n_api = re.subn(
            r"const API_BASE = 'http://localhost:\d+';",
            "const API_BASE = '%s';" % base,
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
        print("%s -> %s" % (ruta, modo))

    print("\nRecuerda: en tienda-g6.properties usa pagaya.url=http://IP-DOCENTE:8080 "
          "y la API Key que te entregue el docente.")


if __name__ == "__main__":
    main()
