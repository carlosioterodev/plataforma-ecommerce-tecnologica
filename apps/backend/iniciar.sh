#!/bin/sh
# Enciende el backend de G6 TechStore (puerto 8081)
cd "$(dirname "$0")" || exit 1
exec java -jar tienda-g6.jar
