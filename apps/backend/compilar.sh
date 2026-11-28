#!/bin/sh
# Compila el backend G6 y genera tienda-g6.jar (requiere JDK 8 o superior)
cd "$(dirname "$0")" || exit 1
rm -rf bin && mkdir bin

# Compilar SIEMPRE para Java 8. Si el javac es 9 o superior usa --release 8;
# si ya es JDK 8, esa opción no existe y se compila directamente.
OPCIONES=""
if javac -version 2>&1 | grep -Eq 'javac (9|1[0-9]|[2-9][0-9])'; then
  OPCIONES="--release 8 -Xlint:-options"
fi
javac -encoding UTF-8 $OPCIONES -cp lib/postgresql-42.7.14.jar -d bin $(find src -name "*.java") || exit 1
printf "Main-Class: pa.ac.unachi.g6.TiendaG6\nClass-Path: lib/postgresql-42.7.14.jar\n" > bin/MANIFEST.MF
jar cfm tienda-g6.jar bin/MANIFEST.MF -C bin pa
rm -rf bin
echo "Listo: tienda-g6.jar   Ejecutar: ./iniciar.sh  (o java -jar tienda-g6.jar)"
