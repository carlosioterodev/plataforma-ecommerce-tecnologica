#!/usr/bin/env bash
# =====================================================================
# G6 TechStore · arranque automático completo
#
#   ./scripts/arrancar-todo.sh              → modo LOCAL (8085 + PagaYa 8090)
#   ./scripts/arrancar-todo.sh --entrega    → modo ENTREGA (8081 + PagaYa del docente)
#   ./scripts/arrancar-todo.sh status       → ver estado y URLs
#   ./scripts/arrancar-todo.sh reset        → limpiar datos de prueba
#   ./scripts/arrancar-todo.sh stop         → apagar backend y Docker
#
# Opciones:
#   --ip IP       IP/host de la PagaYa del docente (modo entrega)
#   --api-key KEY API Key del comercio (modo entrega; si no, se pide oculta)
#   --no-compile  reutilizar el jar existente
# =====================================================================
set -euo pipefail

KIT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROY="$(cd "$KIT/../.." && pwd)"
DOCKER_DIR="$PROY/pagaya-docker"
BACKEND="$KIT/g6-backend"
PROPS="$BACKEND/tienda-g6.properties"
RUN_DIR="$HOME/.cache/g6-run"
BACKUP="$RUN_DIR/tienda-g6.properties.backup"
PIDFILE="$RUN_DIR/g6-backend.pid"
LOG="$RUN_DIR/g6-backend.log"

CMD="start"
MODE="local"
IP=""
API_KEY=""
SKIP_COMPILE=0

say() { printf '\033[1;36m[G6]\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m[G6]\033[0m %s\n' "$*" >&2; }
die() { printf '\033[1;31m[G6]\033[0m %s\n' "$*" >&2; exit 1; }

usage() {
  sed -n '2,16p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    start|stop|reset|status) CMD="$1"; shift ;;
    --local) MODE="local"; shift ;;
    --entrega) MODE="entrega"; shift ;;
    --ip) [ "$#" -ge 2 ] || die "--ip necesita un valor"; IP="$2"; shift 2 ;;
    --api-key) [ "$#" -ge 2 ] || die "--api-key necesita un valor"; API_KEY="$2"; shift 2 ;;
    --no-compile) SKIP_COMPILE=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) die "Opción desconocida: $1" ;;
  esac
done

mkdir -p "$RUN_DIR"

# ---------------------------------------------------------------- helpers
backup_properties() {
  if [ -f "$PROPS" ] && [ ! -f "$BACKUP" ]; then
    cp "$PROPS" "$BACKUP"
    say "Guardada copia de seguridad de tienda-g6.properties"
  fi
}

# Reescribe puerto / URL / API Key conservando el resto del archivo.
write_properties() {
  local puerto="$1" url="$2" key="${3:-}"
  python3 - "$PROPS" "$puerto" "$url" "$key" <<'PY'
import pathlib, re, sys
ruta, puerto, url, clave = sys.argv[1:5]
p = pathlib.Path(ruta)
lineas = p.read_text(encoding="utf-8").splitlines()
salida, vistos = [], set()
for linea in lineas:
    m = re.match(r'^\s*([A-Za-z0-9._-]+)\s*=', linea)
    if m:
        k = m.group(1)
        if k == "puerto":
            salida.append("puerto=" + puerto); vistos.add(k); continue
        if k == "pagaya.url":
            salida.append("pagaya.url=" + url); vistos.add(k); continue
        if k == "pagaya.apiKey" and clave:
            salida.append("pagaya.apiKey=" + clave); vistos.add(k); continue
    salida.append(linea)
for k, v in [("puerto", puerto), ("pagaya.url", url)] + ([("pagaya.apiKey", clave)] if clave else []):
    if k not in vistos:
        salida.append(k + "=" + v)
p.write_text("\n".join(salida) + "\n", encoding="utf-8")
PY
}

configure_local() {
  backup_properties
  if [ -f "$BACKUP" ]; then
    cp "$BACKUP" "$PROPS"
  elif [ ! -f "$PROPS" ]; then
    die "No existe tienda-g6.properties. Cópialo de tienda-g6.properties.example y pon la API Key local."
  fi
  write_properties "8085" "http://localhost:8090"
  (cd "$KIT" && python3 scripts/preparar-entrega.py --local >/dev/null)
  PUERTO=8085
  PAGA_BASE="http://localhost:8090"
}

configure_entrega() {
  backup_properties
  if [ -z "$IP" ]; then
    read -rp "IP o host de la PagaYa del docente (ej. 192.168.1.10): " IP
  fi
  [ -n "$IP" ] || die "Falta la IP del docente"
  case "$IP" in
    http://*|https://*) PAGA_BASE="$IP" ;;
    *) PAGA_BASE="http://$IP:8080" ;;
  esac
  if [ -z "$API_KEY" ]; then
    read -rsp "API Key del comercio G6 (no se mostrará): " API_KEY
    printf '\n'
  fi
  [ -n "$API_KEY" ] || die "Falta la API Key"
  write_properties "8081" "$PAGA_BASE" "$API_KEY"
  (cd "$KIT" && python3 scripts/preparar-entrega.py --entrega >/dev/null)
  PUERTO=8081
  say "API Key configurada en el servidor (oculta, no se imprime)"
}

wait_http() {
  local nombre="$1" url="$2" intentos="${3:-60}" i
  for i in $(seq 1 "$intentos"); do
    if curl -fsS --max-time 2 "$url" >/dev/null 2>&1; then
      say "$nombre listo: $url"
      return 0
    fi
    sleep 1
  done
  die "No respondió $nombre en $intentos s: $url"
}

start_docker() {
  say "Levantando PostgreSQL + PagaYa local (Docker)..."
  (cd "$DOCKER_DIR" && docker compose up -d >/dev/null)
  say "Esperando a PostgreSQL..."
  for i in $(seq 1 60); do
    if docker exec pagaya-db pg_isready -U pagaya -d pagaya >/dev/null 2>&1; then
      say "PostgreSQL listo en localhost:5433"
      return 0
    fi
    sleep 1
  done
  die "PostgreSQL no quedó listo. Revisa: docker compose logs pagaya-db"
}

prepare_db() {
  say "Preparando base tienda_g6..."
  if ! docker exec pagaya-db psql -U pagaya -d pagaya -tAc \
      "SELECT 1 FROM pg_database WHERE datname='tienda_g6'" | grep -q 1; then
    docker exec -i pagaya-db psql -U pagaya -d pagaya -f - < "$BACKEND/sql/00-crear-base.sql" >/dev/null
  fi
  docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < "$BACKEND/sql/01-esquema.sql" >/dev/null
  docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < "$BACKEND/sql/02-inventario.sql" >/dev/null
  local n
  n="$(docker exec pagaya-db psql -U pagaya -d tienda_g6 -tAc 'SELECT count(*) FROM producto')"
  say "Inventario listo: $n productos"
}

sincronizar_frontend() {
  # g6-frontend/ es la fuente; g6-backend/web/ es la copia que sirve el jar.
  # Copiar en cada arranque evita que se sirva un index.html/JS antiguo.
  local origen="$KIT/g6-frontend" destino="$BACKEND/web"
  [ -d "$origen" ] || return 0
  say "Sincronizando frontend en $destino..."
  mkdir -p "$destino"
  cp "$origen/index.html" "$destino/index.html"
  for d in css js img; do
    if [ -d "$origen/$d" ]; then
      mkdir -p "$destino/$d"
      cp -R "$origen/$d/." "$destino/$d/"
    fi
  done
}

compile_backend() {
  if [ "$SKIP_COMPILE" -eq 1 ]; then
    warn "Compilación omitida (--no-compile)"
    return
  fi
  say "Compilando backend para Java 8..."
  (cd "$BACKEND" && ./compilar.sh)
}

start_backend() {
  local pids
  pids="$(pgrep -f '[j]ava -jar tienda-g6.jar' || true)"
  if [ -n "$pids" ]; then
    say "Deteniendo backend anterior (PID $pids)"
    pkill -9 -f '[j]ava -jar tienda-g6.jar' >/dev/null 2>&1 || true
    sleep 1
  fi
  say "Arrancando backend en puerto $PUERTO..."
  (cd "$BACKEND" && nohup ./iniciar.sh > "$LOG" 2>&1 & echo $! > "$PIDFILE")
  wait_http "Backend G6" "http://localhost:$PUERTO/api/salud" 30
  say "PID del backend guardado en $PIDFILE · log: $LOG"
}

show_urls() {
  cat <<EOF

  URL útiles
  ----------
  Tienda G6             http://localhost:$PUERTO/
  Salud backend         http://localhost:$PUERTO/api/salud
  Catálogo              http://localhost:$PUERTO/api/productos
  Pedidos               http://localhost:$PUERTO/api/pedidos
  PagaYa (API)          $PAGA_BASE/api/salud
  Billetera             $PAGA_BASE/billetera
  BD propia             localhost:5433 / tienda_g6 (pagaya / pagaya2026)

  Cuenta de prueba: 60000001 · PIN 1234
  Para detener:     $0 stop
  Para limpiar:     $0 reset
EOF
}

do_start() {
  if [ "$MODE" = "entrega" ]; then
    configure_entrega
    say "Modo ENTREGA: verificando PagaYa del docente"
  else
    configure_local
    say "Modo LOCAL"
  fi

  start_docker
  prepare_db
  sincronizar_frontend
  compile_backend

  if [ "$MODE" = "entrega" ]; then
    wait_http "PagaYa del docente" "$PAGA_BASE/api/salud" 20
  else
    wait_http "PagaYa local" "$PAGA_BASE/api/salud" 60
  fi

  start_backend
  show_urls
  say "TODO LISTO ✅"
}

do_status() {
  if [ -f "$PROPS" ]; then
    grep -E '^(puerto|pagaya\.url|db\.url)=' "$PROPS" || true
  else
    warn "No existe $PROPS"
  fi
  printf '\nContenedores:\n'
  (cd "$DOCKER_DIR" && docker compose ps) || true
  printf '\nEndpoints:\n'
  for u in http://localhost:8085/api/salud http://localhost:8081/api/salud \
           http://localhost:8090/api/salud; do
    printf '  %-40s ' "$u"
    curl -fsS --max-time 2 "$u" >/dev/null 2>&1 && echo "OK" || echo "sin respuesta"
  done
  printf '\nBackend activo: '
  pgrep -af 'java -jar tienda-g6.jar' || echo "ninguno"
}

do_stop() {
  local pids
  pids="$(pgrep -f 'java -jar tienda-g6.jar' || true)"
  if [ -n "$pids" ]; then
    say "Deteniendo backend (PID $pids)"
    kill $pids 2>/dev/null || true
  fi
  rm -f "$PIDFILE"
  say "Apagando contenedores (los datos se conservan)..."
  (cd "$DOCKER_DIR" && docker compose down >/dev/null)
  say "Detenido. Para borrar también la BD usa: docker compose down -v"
}

do_reset() {
  say "Reseteando datos de prueba..."
  docker exec -i pagaya-db psql -U pagaya -d pagaya -f - < "$PROY/pagaya-docker/sql/03-reset-postgresql.sql" >/dev/null
  curl -fsS -X POST http://localhost:8090/api/admin/usuarios/60000001/recarga \
    -H 'X-Admin-Key: admin-pagaya-2026' -H 'Content-Type: application/json' \
    -d '{"monto":500.00}' >/dev/null
  docker exec pagaya-db psql -U pagaya -d tienda_g6 -c \
    'TRUNCATE pedido RESTART IDENTITY CASCADE; TRUNCATE producto RESTART IDENTITY CASCADE; TRUNCATE cliente;' >/dev/null
  docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < "$BACKEND/sql/02-inventario.sql" >/dev/null
  docker exec pagaya-db psql -U pagaya -d tienda_g6 -c \
    'SELECT count(*) AS pedidos FROM pedido; SELECT count(*) AS productos, sum(reservado) AS reservado FROM producto;'
  say "Listo: Ana 60000001 con B/. 600.00 · 18 productos · reservado 0"
}

case "$CMD" in
  start)  do_start ;;
  status) do_status ;;
  stop)   do_stop ;;
  reset)  do_reset ;;
esac
