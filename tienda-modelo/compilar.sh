#!/bin/sh
# Compila la Tienda Modelo y genera tienda-modelo.jar (requiere JDK 8 o superior)
rm -rf bin && mkdir bin
javac -encoding UTF-8 -d bin $(find src -name "*.java") || exit 1
printf "Main-Class: pa.ac.unachi.tienda.TiendaModelo\n" > bin/MANIFEST.MF
jar cfm tienda-modelo.jar bin/MANIFEST.MF -C bin pa
rm -rf bin
echo "Listo: tienda-modelo.jar   Ejecutar: java -jar tienda-modelo.jar"
