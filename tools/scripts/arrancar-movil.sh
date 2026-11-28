#!/usr/bin/env bash
# =====================================================================
# G6 TechStore · acceso desde el móvil
#
#   ./tools/scripts/arrancar-movil.sh                  → ngrok + QR (URL pública HTTPS)
#   ./tools/scripts/arrancar-movil.sh --lan            → IP del Wi-Fi + QR (sin túnel)
#   ./tools/scripts/arrancar-movil.sh status           → ver URL del túnel
#   ./tools/scripts/arrancar-movil.sh stop             → detener ngrok
#   ./tools/scripts/arrancar-movil.sh --auth-token T   → guardar token de ngrok y arrancar
#
# El authtoken se guarda en ~/.config/ngrok/ngrok.yml (nunca en el repo).
# El QR se guarda en assets/capturas/QR_Tienda_G6.png y se regenera en cada arranque
# porque la URL gratuita de ngrok cambia al abrir el túnel.
# =====================================================================
set -euo pipefail

KIT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
RUN_DIR="$HOME/.cache/g6-run"
PIDFILE="$RUN_DIR/ngrok.pid"
URLFILE="$RUN_DIR/ngrok-url.txt"
LOG="$RUN_DIR/ngrok.log"
NGROK="$HOME/.local/bin/ngrok"
NGROK_CFG="$HOME/.config/ngrok/ngrok.yml"
QR_PREFIX="$HOME/.local/share/g6-movil"
QR_BIN="$QR_PREFIX/node_modules/qrcode/bin/qrcode"
QR_PNG="$KIT/assets/capturas/QR_Tienda_G6.png"
PROPS="$KIT/apps/backend/tienda-g6.properties"

CMD="start"
MODE="ngrok"
TOKEN=""
URL=""

say()  { printf '\033[1;36m[G6]\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m[G6]\033[0m %s\n' "$*" >&2; }
die()  { printf '\033[1;31m[G6]\033[0m %s\n' "$*" >&2; exit 1; }

usage() { sed -n '2,12p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }

while [ "$#" -gt 0 ]; do
  case "$1" in
    start|stop|status) CMD="$1"; shift ;;
    --ngrok) MODE="ngrok"; shift ;;
    --lan) MODE="lan"; shift ;;
    --auth-token) [ "$#" -ge 2 ] || die "--auth-token necesita un valor"; TOKEN="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) die "Opción desconocida: $1" ;;
  esac
done

mkdir -p "$RUN_DIR"

# ---------------------------------------------------------------- helpers
puerto_backend() {
  local p="8085"
  if [ -f "$PROPS" ]; then
    p="$(sed -n 's/^puerto=//p' "$PROPS" | head -1)"
  fi
  echo "${p:-8085}"
}

verificar_backend() {
  local p="$1"
  curl -fsS --max-time 3 "http://localhost:$p/api/salud" >/dev/null 2>&1 || \
    die "El backend no responde en :$p. Arráncalo antes: ./tools/scripts/arrancar-todo.sh"
}

ip_lan() {
  local ip=""
  if command -v ip >/dev/null 2>&1; then
    ip="$(ip -4 -o addr show scope global 2>/dev/null | \
      awk '$2 !~ /^(docker|virbr|br-)/ {split($4,a,"/"); print a[1]; exit}')"
  fi
  [ -n "$ip" ] || ip="$(hostname -I 2>/dev/null | awk '{print $1}')"
  echo "$ip"
}

instalar_ngrok() {
  [ -x "$NGROK" ] && return 0
  say "Instalando ngrok en ~/.local/bin..."
  local arch
  case "$(uname -m)" in
    x86_64|amd64) arch="amd64" ;;
    aarch64|arm64) arch="arm64" ;;
    *) die "Arquitectura no soportada para ngrok: $(uname -m)" ;;
  esac
  mkdir -p "$(dirname "$NGROK")"
  curl -fsSL "https://bin.equinox.io/c/bNyj1mQVY4c/ngrok-v3-stable-linux-${arch}.tgz" \
    -o "$RUN_DIR/ngrok.tgz"
  tar -xzf "$RUN_DIR/ngrok.tgz" -C "$RUN_DIR"
  install -m 755 "$RUN_DIR/ngrok" "$NGROK"
}

token_listo() {
  [ -n "${NGROK_AUTHTOKEN:-}" ] && return 0
  [ -f "$NGROK_CFG" ] && grep -qi 'authtoken' "$NGROK_CFG" && return 0
  return 1
}

configurar_token() {
  if [ -n "$TOKEN" ]; then
    "$NGROK" config add-authtoken "$TOKEN" >/dev/null
    TOKEN=""
    say "Authtoken guardado en $NGROK_CFG"
  fi
  if ! token_listo; then
    if [ -t 0 ]; then
      read -rsp "Authtoken de ngrok (no se verá; se guarda fuera del repo): " TOKEN
      printf '\n'
      [ -n "$TOKEN" ] || die "Falta el authtoken"
      "$NGROK" config add-authtoken "$TOKEN" >/dev/null
      TOKEN=""
      say "Authtoken guardado en $NGROK_CFG"
    else
      die "Falta el authtoken de ngrok. Consíguelo en https://dashboard.ngrok.com/get-started/your-authtoken y ejecuta: $0 --auth-token TU_TOKEN"
    fi
  fi
}

# Solo aceptamos URLs públicas reales de ngrok. El log contiene líneas como
# "https://update.ngrok-agent.com/check\":/" que NO son el túnel.
url_valida() {
  # Los túneles gratuitos actuales terminan en ngrok-free.dev; los antiguos,
  # en ngrok-free.app o ngrok.app. Nunca aceptar update.ngrok-agent.com.
  case "$1" in
    https://*.ngrok.app|https://*.ngrok.app/*|https://*.ngrok.dev|https://*.ngrok.dev/*|\
    https://*.ngrok-free.app|https://*.ngrok-free.app/*|https://*.ngrok-free.dev|https://*.ngrok-free.dev/*) return 0 ;;
    *) return 1 ;;
  esac
}

url_ngrok() {
  local url="" i
  for i in $(seq 1 40); do
    if [ -s "$URLFILE" ]; then
      url="$(cat "$URLFILE")"
      if url_valida "$url"; then echo "$url"; return 0; fi
    fi
    # 1) Fuente preferida: API local del agente ngrok (:4040).
    url="$(curl -fsS --max-time 2 http://127.0.0.1:4040/api/tunnels 2>/dev/null | \
      python3 -c 'import json,sys,re
try:
    d=json.load(sys.stdin)
except Exception:
    sys.exit(0)
for t in d.get("tunnels",[]):
    u=t.get("public_url","")
    if t.get("proto")=="https" and re.match(r"^https://[A-Za-z0-9-]+\.ngrok(-free)?\.(app|dev)/?$", u):
        print(u.rstrip("/")); break' 2>/dev/null || true)"
    # 2) Respaldo: línea "started tunnel ... url=https://..." del log.
    if [ -z "$url" ]; then
      url="$(python3 - "$LOG" <<'PY' 2>/dev/null || true
import re, sys
try:
    texto = open(sys.argv[1], encoding='utf-8', errors='replace').read()
except OSError:
    sys.exit(0)
for u in re.findall(r'(?:msg="started tunnel"|url=)([^\s"]+)', texto):
    u = u.rstrip('"')
    if re.match(r'^https://[A-Za-z0-9-]+\.ngrok(-free)?\.(app|dev)/?$', u):
        print(u.rstrip('/')); break
PY
)"
    fi
    if url_valida "$url"; then
      printf '%s\n' "$url" > "$URLFILE"
      echo "$url"
      return 0
    fi
    sleep 1
  done
  return 1
}

arrancar_ngrok() {
  local p="$1"
  rm -f "$URLFILE"
  pkill -f 'ngrok http' >/dev/null 2>&1 || true
  say "Abriendo túnel ngrok hacia el puerto $p..."
  nohup "$NGROK" http "$p" --log=stdout > "$LOG" 2>&1 & echo $! > "$PIDFILE"
  say "Esperando la URL pública..."
  URL="$(url_ngrok)" || {
    tail -n 20 "$LOG" >&2 || true
    die "ngrok no entregó URL. Revisa el log: $LOG"
  }
  say "Túnel listo: $URL"
}

generar_qr() {
  local destino="$1" url="$2"
  mkdir -p "$(dirname "$destino")"
  if [ -f "$QR_BIN" ] || command -v node >/dev/null 2>&1; then
    [ -f "$QR_BIN" ] || npm install --silent --prefix "$QR_PREFIX" qrcode
    node "$QR_BIN" -o "$destino" -w 512 "$url"
  elif command -v qrencode >/dev/null 2>&1; then
    qrencode -s 8 -o "$destino" "$url"
  else
    die "No hay generador de QR (instala node o qrencode)"
  fi
  [ -f "$destino" ] || die "No se pudo generar el QR en $destino"
}

avisar_firewall() {
  local p="$1"
  if command -v ufw >/dev/null 2>&1 && ufw status 2>/dev/null | grep -q 'Status: active'; then
    if ! ufw status 2>/dev/null | grep -q "${p}/tcp"; then
      warn "UFW está activo: ejecuta 'sudo ufw allow $p/tcp' si el móvil no conecta"
    fi
  fi
}

mostrar() {
  case "$URL" in
    */) ;;
    *) URL="$URL/" ;;
  esac
  generar_qr "$QR_PNG" "$URL"
  cat <<EOF

  Acceso móvil listo
  ------------------
  URL:  $URL
  QR:   $QR_PNG

  Escanea el QR con la cámara del teléfono. Para pagar, abre también la
  billetera de PagaYa en el móvil con la cuenta 60000001 y PIN 1234.

  Para detener el túnel: $0 stop
EOF
  say "TODO LISTO ✅"
}

do_start() {
  local p
  p="$(puerto_backend)"
  verificar_backend "$p"

  case "$MODE" in
    ngrok)
      instalar_ngrok
      configurar_token
      arrancar_ngrok "$p"
      ;;
    lan)
      local ip
      ip="$(ip_lan)"
      [ -n "$ip" ] || die "No se detectó IP de red. Conecta el PC al Wi-Fi."
      URL="http://$ip:$p"
      avisar_firewall "$p"
      say "Modo red local: $URL"
      ;;
  esac
  mostrar
}

do_status() {
  if pgrep -f 'ngrok http' >/dev/null 2>&1; then
    url_ngrok || warn "ngrok está corriendo pero aún no publica URL"
  else
    echo "Túnel ngrok: detenido"
  fi
  [ -f "$QR_PNG" ] && echo "QR: $QR_PNG"
  echo "Backend: http://localhost:$(puerto_backend)/api/salud"
}

do_stop() {
  if [ -f "$PIDFILE" ]; then
    say "Deteniendo ngrok (PID $(cat "$PIDFILE"))"
    kill "$(cat "$PIDFILE")" 2>/dev/null || true
  fi
  pkill -f 'ngrok http' >/dev/null 2>&1 || true
  rm -f "$PIDFILE" "$URLFILE"
  say "Túnel detenido. El backend sigue corriendo."
}

case "$CMD" in
  start)  do_start ;;
  status) do_status ;;
  stop)   do_stop ;;
esac
