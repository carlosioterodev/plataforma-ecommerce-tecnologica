#!/bin/sh
# Compila el backend G6 y genera tienda-g6.jar (requiere JDK 8 o superior)
cd "$(dirname "$0")" || exit 1
rm -rf bin && mkdir bin
javac -encoding UTF-8 -cp lib/postgresql-42.7.14.jar -d bin $(find src -name "*.java") || exit 1
printf "Main-Class: pa.ac.unachi.g6.TiendaG6\nClass-Path: lib/postgresql-42.7.14.jar\n" > bin/MANIFEST.MF
jar cfm tienda-g6.jar bin/MANIFEST.MF -C bin pa
rm -rf bin
echo "Listo: tienda-g6.jar   Ejecutar: ./iniciar.sh  (o java -jar tienda-g6.jar)"
