@echo off
REM ============================================
REM  PagaYa sobre PostgreSQL portable - arranque
REM  1) Enciende PostgreSQL si no esta corriendo
REM  2) Arranca pagaya-api.jar y abre la Billetera
REM  Rutas relativas al repositorio (infra/postgres).
REM ============================================
setlocal
set ROOT=%~dp0
set KIT=%~dp0..\..\apps\pagaya-api

if not exist "%ROOT%data\PG_VERSION" (
  echo [ERROR] No existe el cluster de PostgreSQL en %ROOT%data
  pause & exit /b 1
)

REM Intento de ping a PostgreSQL; si falla, lo inicio
"%ROOT%pgsql\bin\pg_isready.exe" -h localhost -p 5432 >nul 2>&1
if errorlevel 1 (
  echo Encendiendo PostgreSQL...
  "%ROOT%pgsql\bin\pg_ctl.exe" -D "%ROOT%data" -l "%ROOT%log.txt" -w start
) else (
  echo PostgreSQL ya estaba corriendo.
)

echo.
echo Arrancando PagaYa en el puerto 8090 (la consola muestra la API y cada peticion)...
start "PagaYa API" /D "%KIT%" java -jar pagaya-api.jar
start http://localhost:8090/billetera
echo.
echo  - API PagaYa:   http://localhost:8090
echo  - Billetera:    http://localhost:8090/billetera  (telefono 60000001 PIN 1234)
echo  - Reset datos:  infra\postgres\iniciar-reset.bat
echo.
endlocal
