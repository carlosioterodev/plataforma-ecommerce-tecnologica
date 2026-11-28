@echo off
REM Devuelve cobros/saldos al estado inicial sin reiniciar nada.
"%~dp0pgsql\bin\psql.exe" -h localhost -U pagaya -d pagaya -f "%~dp0..\docker\sql\03-reset-postgresql.sql"
pause
