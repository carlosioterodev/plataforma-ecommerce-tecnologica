#!/usr/bin/env python3
"""Verifica que el storefront actual use SIEMPRE el mismo origen.

Uso (desde cualquier directorio):
    python scripts/preparar-entrega.py --local     # backend de pruebas en :8085
    python scripts/preparar-entrega.py --entrega   # puerto contratado :8081

Las capas de API de apps/storefront usan fetch('/api/...') directamente: no
hay API_BASE que reescribir después del build. Este script comprueba que no
aparezcan URLs absolutas y mantiene el paso explícito del arranque y del
guion de defensa.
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
FETCH = re.compile(r"fetch\(\s*['\"`]([^'\"`]+)['\"`]")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    grupo = ap.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--local", action="store_true", help="backend de pruebas en :8085")
    grupo.add_argument("--entrega", action="store_true", help="puerto contratado :8081")
    args = ap.parse_args()

    modo = "ENTREGA (:8081)" if args.entrega else "LOCAL (:8085)"
    fallos = []
    total = 0

    for archivo in CAPAS:
        if not archivo.exists():
            fallos.append(f"No encontrado: {archivo.relative_to(RAIZ)}")
            continue
        texto = archivo.read_text(encoding="utf-8")
        rutas = FETCH.findall(texto)
        if not rutas:
            fallos.append(f"Sin peticiones same-origin en {archivo.relative_to(RAIZ)}")
            continue
        total += len(rutas)
        for ruta in rutas:
            if not ruta.startswith("/") or ruta.startswith("//"):
                fallos.append(f"URL no relativa en {archivo.relative_to(RAIZ)}: {ruta}")

    if fallos:
        for fallo in fallos:
            print(fallo)
        return 1

    print(f"{total} llamadas same-origin verificadas en apps/storefront/lib ({modo})")
    print("Recuerda: pagaya.url y la API Key se configuran en apps/backend/tienda-g6.properties.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
