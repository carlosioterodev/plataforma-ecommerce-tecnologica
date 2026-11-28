@echo off
REM Compila la Tienda Modelo y genera tienda-modelo.jar (requiere JDK 8 o superior)
if exist bin rmdir /s /q bin
mkdir bin
dir /s /b src\*.java > fuentes.txt
javac -encoding UTF-8 -d bin @fuentes.txt
if errorlevel 1 goto error
del fuentes.txt
(echo Main-Class: pa.ac.unachi.tienda.TiendaModelo)> bin\MANIFEST.MF
jar cfm tienda-modelo.jar bin\MANIFEST.MF -C bin pa
rmdir /s /q bin
echo Listo: tienda-modelo.jar   Ejecutar: java -jar tienda-modelo.jar
goto fin
:error
del fuentes.txt
echo Error de compilacion
:fin
