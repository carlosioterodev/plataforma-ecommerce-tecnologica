#!/usr/bin/env bash
# =====================================================================
# G6 TechStore · arranque automático completo
#
#   ./scripts/arrancar-todo.sh              → modo LOCAL (8085 + PagaYa 8090)
#   ./scripts/arrancar-todo.sh --entrega    → modo ENTREGA (8081 + PagaYa del docente)
#   ./scripts/arrancar-todo.sh --pagaya-url https://SERVIDOR:8443
#                                 → cambia pagaya.url y reinicia SOLO Java (~2 s en la demo)
#   ./scripts/arrancar-todo.sh --pagaya-url URL --pagaya-key KEY
#                                 → además rota la API Key si el docente la entrega
#   ./scripts/arrancar-todo.sh status       → ver estado y URLs
#   ./scripts/arrancar-todo.sh reset        → limpiar datos de prueba
#   ./scripts/arrancar-todo.sh stop         → apagar backend y Docker
#
# Opciones:
#   --ip IP       IP/host de la PagaYa del docente (modo entrega)
#   --api-key KEY API Key del comercio (modo entrega; si no, se pide oculta)
#   --pagaya-url URL  cambia pagaya.url; NO toca Docker/frontend ni la BD
#   --pagaya-key KEY  con --pagaya-url: actualiza la API Key (nunca se imprime)
#   G6_ADMIN_PIN  PIN del CRM /admin/ (si no, se pide oculta la primera vez)
#   G6_SMTP_HABILITADO=true  activa el correo OTP (host/clave en tienda-g6.properties;
#                 si falla, el código se imprime en consola y la demo sigue)
#   --no-compile  reutilizar el jar existente
#   --no-build-frontend  reutilizar apps/storefront/out/ existente
# =====================================================================
set -euo pipefail

KIT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
INFRA="$KIT/infra"
BACKEND="$KIT/apps/backend"
PROPS="$BACKEND/tienda-g6.properties"

# .env es opcional: si existe, aporta variables a Compose y a este script.
if [ -f "$KIT/.env" ]; then
  set -a
  # shellcheck disable=SC1091
  . "$KIT/.env"
  set +a
fi

COMPOSE_ARGS=(-f docker-compose.yml)
[ -f "$KIT/.env" ] && COMPOSE_ARGS+=(--env-file "$KIT/.env")
RUN_DIR="$HOME/.cache/g6-run"
BACKUP="$RUN_DIR/tienda-g6.properties.backup"
PIDFILE="$RUN_DIR/g6-backend.pid"
LOG="$RUN_DIR/g6-backend.log"

CMD="start"
MODE="local"
IP=""
API_KEY=""
URL_NUEVA=""
CLAVE_NUEVA=""
SKIP_COMPILE=0
SKIP_FRONTEND_BUILD=0

say() { printf '\033[1;36m[G6]\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m[G6]\033[0m %s\n' "$*" >&2; }
die() { printf '\033[1;31m[G6]\033[0m %s\n' "$*" >&2; exit 1; }

# Lee una clave de un properties sin imprimir nunca el valor.
leer_propiedad() {
  local archivo="$1" clave="$2" valor
  [ -f "$archivo" ] || return 0
  valor="$(grep -m1 "^${clave}=" "$archivo" | cut -d= -f2- | tr -d '\r')" || true
  [ -n "$valor" ] && printf '%s' "$valor"
}

usage() {
  sed -n '2,/^set -euo pipefail/p' "${BASH_SOURCE[0]}" | sed '$d' | sed 's/^# \{0,1\}//'
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    start|stop|reset|status) CMD="$1"; shift ;;
    --local) MODE="local"; shift ;;
    --entrega) MODE="entrega"; shift ;;
    --ip) [ "$#" -ge 2 ] || die "--ip necesita un valor"; IP="$2"; shift 2 ;;
    --api-key) [ "$#" -ge 2 ] || die "--api-key necesita un valor"; API_KEY="$2"; shift 2 ;;
    --pagaya-url)
      [ "$#" -ge 2 ] || die "--pagaya-url necesita una URL (http://... o https://...)"
      URL_NUEVA="$2"
      # Funciona solo o junto a start; con stop/status/reset es ambiguo.
      [ "$CMD" = "start" ] && CMD="cambiar-url"
      shift 2 ;;
    --pagaya-key)
      [ "$#" -ge 2 ] || die "--pagaya-key necesita una KEY"
      CLAVE_NUEVA="$2"
      [ "$CMD" = "start" ] && CMD="cambiar-url"
      shift 2 ;;
    --no-compile) SKIP_COMPILE=1; shift ;;
    --no-build-frontend) SKIP_FRONTEND_BUILD=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) die "Opción desconocida: $1" ;;
  esac
done

if [ -n "$URL_NUEVA" ] && [ "$CMD" != "cambiar-url" ]; then
  die "--pagaya-url solo se usa con start (o solo); no con $CMD"
fi
if [ -n "$CLAVE_NUEVA" ] && [ "$CMD" != "cambiar-url" ]; then
  die "--pagaya-key solo se usa junto a --pagaya-url"
fi
if [ "$CMD" = "cambiar-url" ] && [ -z "$URL_NUEVA" ]; then
  die "--pagaya-key requiere --pagaya-url"
fi

mkdir -p "$RUN_DIR"

# ---------------------------------------------------------------- helpers
backup_properties() {
  if [ -f "$PROPS" ] && [ ! -f "$BACKUP" ]; then
    cp "$PROPS" "$BACKUP"
    say "Guardada copia de seguridad de tienda-g6.properties"
  fi
}

# Reescribe puerto / URL / API Key (canónica y alias) / PIN / OTP / SMTP conservando el resto.
# El único valor SMTP que puede forzarse desde aquí es el flag booleano (env);
# host, puerto, usuario, clave y remitente se leen del properties ignorado por Git.
write_properties() {
  local puerto="$1" url="$2" key="${3:-}" pin="${4:-}" otpdev="${5:-false}" smtphab="${6:-}"
  python3 - "$PROPS" "$puerto" "$url" "$key" "$pin" "$otpdev" "$smtphab" <<'PY'
import pathlib, re, sys
ruta, puerto, url, clave, pin, otpdev, smtphab = sys.argv[1:8]
url = url.strip().rstrip('/')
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
        if k == "pagaya.api_key" and clave:
            salida.append("pagaya.api_key=" + clave); vistos.add(k); continue
        if k == "pagaya.apiKey" and clave:
            salida.append("pagaya.apiKey=" + clave); vistos.add(k); continue
        if k == "admin.pin" and pin:
            salida.append("admin.pin=" + pin); vistos.add(k); continue
        if k == "otp.dev":
            salida.append("otp.dev=" + otpdev); vistos.add(k); continue
        if k == "smtp.habilitado" and smtphab:
            salida.append("smtp.habilitado=" + smtphab); vistos.add(k); continue
    salida.append(linea)
for k, v in [("puerto", puerto), ("pagaya.url", url)]:
    if k not in vistos:
        salida.append(k + "=" + v)
for k, v in [("pagaya.api_key", clave), ("pagaya.apiKey", clave), ("admin.pin", pin)]:
    if v and k not in vistos:
        salida.append(k + "=" + v)
if "otp.dev" not in vistos:
    salida.append("otp.dev=" + otpdev)
if smtphab and "smtp.habilitado" not in vistos:
    salida.append("smtp.habilitado=" + smtphab)
p.write_text("\n".join(salida) + "\n", encoding="utf-8")
PY
}

# Reescribe pagaya.url y, si se entrega, la API Key (canónica + alias).
# Ni el PIN, ni el puerto, ni SMTP, ni la BD. Las barras finales se quitan aquí
# y también en PagaYaCliente (doble seguridad). La clave NUNCA se imprime.
escribir_url_pagaya() {
  python3 - "$PROPS" "$1" "${2:-}" <<'PY'
import pathlib, re, sys
from urllib.parse import urlparse

ruta, url, clave = sys.argv[1], sys.argv[2].strip().rstrip('/'), sys.argv[3].strip()
parsed = urlparse(url)
if parsed.scheme not in ('http', 'https') or not parsed.netloc:
    raise SystemExit('URL de PagaYa inválida: usa http://host:puerto o https://host')
if any(c.isspace() for c in clave):
    raise SystemExit('La API Key no puede contener espacios')
p = pathlib.Path(ruta)
if not p.exists():
    raise SystemExit('No existe ' + ruta + '; arranca primero en modo local')
lineas = p.read_text(encoding='utf-8').splitlines()
salida, vistos = [], set()
for linea in lineas:
    m = re.match(r'^\s*([A-Za-z0-9._-]+)\s*=', linea)
    k = m.group(1) if m else None
    if k == 'pagaya.url':
        salida.append('pagaya.url=' + url); vistos.add(k); continue
    if clave and k in ('pagaya.api_key', 'pagaya.apiKey'):
        salida.append(k + '=' + clave); vistos.add(k); continue
    salida.append(linea)
if 'pagaya.url' not in vistos:
    salida.append('pagaya.url=' + url)
if clave:
    for k in ('pagaya.api_key', 'pagaya.apiKey'):
        if k not in vistos:
            salida.append(k + '=' + clave)
p.write_text('\n'.join(salida) + '\n', encoding='utf-8')
PY
}

# Comprobación acotada antes de conmutar: tunnel lento o URL mal escrita se
# detecta en segundos, sin dejar la tienda apuntando a un servidor inexistente.
verificar_pagaya_url() {
  local url="$1" i
  for i in $(seq 1 6); do
    if curl -fsS --max-time 2 "$url/api/salud" >/dev/null 2>&1; then
      say "PagaYa responde: $url/api/salud"
      return 0
    fi
    sleep 1
  done
  die "No respondió $url/api/salud. Revisa la URL del profesor y vuelve a intentar."
}

# En el switch exprés solo compilamos si cambió algún .java desde el último jar.
compilar_si_cambio() {
  if [ "$SKIP_COMPILE" -eq 1 ]; then
    warn "Compilación omitida (--no-compile)"
    return
  fi
  if [ -f "$BACKEND/tienda-g6.jar" ] \
     && [ -z "$(find "$BACKEND/src" -name '*.java' -newer "$BACKEND/tienda-g6.jar" -print -quit)" ]; then
    say "Jar al día; compilación omitida"
    return
  fi
  compile_backend
}

# El PIN se toma de G6_ADMIN_PIN, del properties ya configurado o se pide oculto.
pin_configurado() {
  [ -f "$PROPS" ] || return 1
  local valor
  valor="$(grep -E '^[[:space:]]*admin\.pin[[:space:]]*=' "$PROPS" | tail -n 1 | cut -d= -f2- | tr -d '[:space:]')"
  [ -n "$valor" ] && [ "$valor" != "CAMBIAR-PIN-ADMIN" ]
}

obtener_pin_admin() {
  local pin="${G6_ADMIN_PIN:-}"
  if [ -z "$pin" ] && ! pin_configurado; then
    read -rsp "PIN del CRM G6 (solo servidor, no se mostrará): " pin
    printf '\n'
    [ -n "$pin" ] || die "El PIN del CRM no puede estar vacío"
  fi
  printf '%s' "$pin"
}

configure_local() {
  backup_properties
  if [ -f "$BACKUP" ]; then
    cp "$BACKUP" "$PROPS"
  elif [ ! -f "$PROPS" ]; then
    die "No existe tienda-g6.properties. Cópialo de tienda-g6.properties.example y pon la API Key local."
  fi
  local pin
  pin="$(obtener_pin_admin)"
  write_properties "8085" "http://localhost:8090" "" "$pin" "true" "${G6_SMTP_HABILITADO:-}"
  cp "$PROPS" "$BACKUP"   # conserva el PIN elegido para futuros arranques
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
  local pin
  pin="$(obtener_pin_admin)"
  write_properties "8081" "$PAGA_BASE" "$API_KEY" "$pin" "false" "${G6_SMTP_HABILITADO:-}"
  cp "$PROPS" "$BACKUP"   # conserva el PIN elegido para futuros arranques
  (cd "$KIT" && python3 scripts/preparar-entrega.py --entrega >/dev/null)
  PUERTO=8081
  say "API Key configurada en el servidor (oculta, no se imprime)"
  if [ "$(leer_propiedad "$PROPS" smtp.habilitado)" != "true" ]; then
    warn "OTP por consola: configura smtp.* (o G6_SMTP_HABILITADO=true) para envío real"
  fi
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
  (cd "$INFRA" && docker compose "${COMPOSE_ARGS[@]}" up -d >/dev/null)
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

ejecutar_pnpm() {
  # pnpm 12 usa un bin ESM que el corepack del sistema no sabe invocar;
  # usamos el módulo descargado directamente cuando no hay ejecutable global.
  if command -v pnpm >/dev/null 2>&1; then
    pnpm "$@"
  elif [ -f "$HOME/.cache/node/corepack/pnpm/12.3.4/bin/pnpm.mjs" ]; then
    node "$HOME/.cache/node/corepack/pnpm/12.3.4/bin/pnpm.mjs" "$@"
  else
    die "No hay pnpm disponible. Instala pnpm 12.3.4 con: corepack prepare pnpm@12.3.4 --activate"
  fi
}

sincronizar_frontend() {
  # La fuente es el repo Next.js (apps/storefront). Se genera un export
  # estático y el backend Java sirve out/ desde apps/backend/web/ en :8085.
  local proyecto="$KIT/apps/storefront" origen="$KIT/apps/storefront/out" destino="$BACKEND/web"
  [ -d "$proyecto" ] || die "Falta $proyecto (clonar https://github.com/carlosioterodev/plataforma-ecommerce-tecnologica)"
  if [ "$SKIP_FRONTEND_BUILD" -eq 0 ]; then
    if [ ! -d "$proyecto/node_modules" ]; then
      say "Instalando dependencias del frontend Next.js..."
      (cd "$proyecto" && ejecutar_pnpm install --frozen-lockfile)
    fi
    say "Generando export estático del frontend (pnpm build)..."
    (cd "$proyecto" && ejecutar_pnpm build)
  else
    warn "Build del frontend omitido (--no-build-frontend)"
  fi
  [ -f "$origen/index.html" ] || die "No existe $origen/index.html; ejecuta el build del frontend"
  say "Sincronizando frontend estático en $destino..."
  mkdir -p "$destino"
  find "$destino" -mindepth 1 -maxdepth 1 -exec rm -rf {} +
  cp -R "$origen"/. "$destino"/
  say "Frontend listo: $(find "$destino" -type f | wc -l) archivos servidos por el backend"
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
    sleep 0.2
  fi
  say "Arrancando backend en puerto $PUERTO..."
  (cd "$BACKEND" && nohup ./iniciar.sh > "$LOG" 2>&1 & echo $! > "$PIDFILE")
  # /api/productos no llama a PagaYa: si el docente no responde, el backend
  # queda listo en ~1 s y /api/salud tarda 5 s en informar SIN CONEXIÓN.
  wait_http "Backend G6" "http://localhost:$PUERTO/api/productos" 30
  say "PID del backend guardado en $PIDFILE · log: $LOG"
}

show_urls() {
  local otp_entrega
  if [ "$(leer_propiedad "$PROPS" smtp.habilitado)" = "true" ]; then
    otp_entrega="correo SMTP (consola si falla)"
  else
    otp_entrega="log del servidor"
  fi
  cat <<EOF

  URL útiles
  ----------
  Tienda G6             http://localhost:$PUERTO/
  CRM (alta clientes)   http://localhost:$PUERTO/admin/   [PIN configurado en el servidor]
  Salud backend         http://localhost:$PUERTO/api/salud
  Catálogo              http://localhost:$PUERTO/api/productos
  Pedidos (admin)       http://localhost:$PUERTO/api/pedidos
  PagaYa (API)          $PAGA_BASE/api/salud
  Billetera             $PAGA_BASE/billetera
  BD propia             localhost:5433 / tienda_g6 (pagaya / pagaya2026)

  Cuenta de prueba: 60000001 · PIN 1234 · ana.perez@test.pa
  Código OTP:       $otp_entrega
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

do_cambiar_url() {
  [ -f "$PROPS" ] || die "No existe $PROPS; arranca primero en modo local"
  case "$URL_NUEVA" in
    http://*|https://*) ;;
    *) die "--pagaya-url debe empezar por http:// o https://" ;;
  esac
  while [ "${URL_NUEVA%/}" != "$URL_NUEVA" ]; do URL_NUEVA="${URL_NUEVA%/}"; done

  verificar_pagaya_url "$URL_NUEVA"

  local inicio=$SECONDS puerto salud
  backup_properties
  puerto="$(leer_propiedad "$PROPS" puerto)"
  [ -n "$puerto" ] || puerto="8081"
  escribir_url_pagaya "$URL_NUEVA" "$CLAVE_NUEVA"
  if [ -n "$CLAVE_NUEVA" ]; then
    say "pagaya.url y API Key actualizados (PIN, puerto y BD intactos)"
  else
    say "pagaya.url actualizado (API Key, PIN, puerto y BD intactos)"
  fi
  compilar_si_cambio
  PUERTO="$puerto"
  PAGA_BASE="$URL_NUEVA"
  start_backend

  # La comprobación definitiva la hace el propio backend: /api/salud informa
  # la URL normalizada y si realmente pudo conectar con PagaYa.
  wait_http "Salud G6" "http://localhost:$PUERTO/api/salud" 15
  salud="$(curl -fsS --max-time 12 "http://localhost:$PUERTO/api/salud")" \
    || die "No se pudo leer /api/salud del backend en :$PUERTO"
  python3 - "$salud" "$URL_NUEVA" <<'PY'
import json, sys
datos = json.loads(sys.argv[1])
esperada = sys.argv[2].rstrip('/')
url = str(datos.get('pagayaUrl', '')).rstrip('/')
estado = datos.get('pagaYa')
print('[G6] /api/salud -> pagayaUrl=%s · pagaYa=%s · apiKeyConfigurada=%s'
      % (url, estado, datos.get('apiKeyConfigurada')))
if url != esperada:
    raise SystemExit('El backend no apunta a la URL solicitada')
if estado != 'OK':
    raise SystemExit('El backend no pudo conectar con PagaYa (pagaYa=SIN CONEXIÓN)')
PY

  say "Backend :$puerto reiniciado en $((SECONDS - inicio)) s apuntando a $URL_NUEVA"
  say "Sin Docker, sin build de frontend. Volver: cp '$BACKUP' '$PROPS' && $0 --pagaya-url http://localhost:8090"
}

do_status() {
  if [ -f "$PROPS" ]; then
    grep -E '^(puerto|pagaya\.url|db\.url|smtp\.habilitado)=' "$PROPS" || true
  else
    warn "No existe $PROPS"
  fi
  printf '\nContenedores:\n'
  (cd "$INFRA" && docker compose "${COMPOSE_ARGS[@]}" ps) || true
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
  (cd "$INFRA" && docker compose "${COMPOSE_ARGS[@]}" down >/dev/null)
  say "Detenido. Para borrar también la BD usa: docker compose down -v"
}

do_reset() {
  say "Reseteando datos de prueba..."
  local admin_key
  admin_key="$(leer_propiedad "$INFRA/docker/pagaya.properties" admin.clave)"
  [ -n "$admin_key" ] || die "Falta admin.clave en infra/docker/pagaya.properties"
  docker exec -i pagaya-db psql -U pagaya -d pagaya -f - < "$INFRA/docker/sql/03-reset-postgresql.sql" >/dev/null
  curl -fsS -X POST http://localhost:8090/api/admin/usuarios/60000001/recarga \
    -H "X-Admin-Key: $admin_key" -H 'Content-Type: application/json' \
    -d '{"monto":500.00}' >/dev/null
  docker exec pagaya-db psql -U pagaya -d tienda_g6 -c \
    'TRUNCATE pedido RESTART IDENTITY CASCADE; TRUNCATE producto RESTART IDENTITY CASCADE; TRUNCATE otp_codigo, cliente;' >/dev/null
  docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < "$BACKEND/sql/02-inventario.sql" >/dev/null
  # El TRUNCATE también limpió clientes: sembramos la cuenta de prueba por SQL
  # (POST /api/clientes ya es solo de administrador). pin_hash = PBKDF2-HMAC-SHA256
  # de "1234" con esta sal, 120000 iteraciones y 32 bytes, igual que ClienteService.
  docker exec pagaya-db psql -U pagaya -d tienda_g6 -c \
    "INSERT INTO cliente (telefono, nombre, email, pin_hash, salt) VALUES ('60000001', 'Ana Perez', 'ana.perez@test.pa', 'a54b0c29c56dbd6c0a196aa4f530a814debb04a7777488fe9cda9873ab4f0cb7', '0f1e2d3c4b5a69788796a5b4c3d2e1f0') ON CONFLICT (telefono) DO NOTHING;" >/dev/null
  docker exec pagaya-db psql -U pagaya -d tienda_g6 -c \
    'SELECT count(*) AS pedidos FROM pedido; SELECT count(*) AS productos, sum(reservado) AS reservado FROM producto; SELECT count(*) AS clientes FROM cliente;'
  say "Listo: Ana 60000001 con B/. 600.00 · 18 productos · reservado 0"
}

case "$CMD" in
  start)  do_start ;;
  cambiar-url) do_cambiar_url ;;
  status) do_status ;;
  stop)   do_stop ;;
  reset)  do_reset ;;
esac
