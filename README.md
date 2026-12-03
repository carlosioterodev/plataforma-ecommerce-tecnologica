# G6 TechStore · Programación V (PROG 309)

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Proyecto MVP con pago externo **PagaYa** (billetera simulada del docente).

Monorepo de la tienda del Grupo 6: catálogo con carrito, cuenta de cliente,
inventario con stock reservado, portal del cliente, CRM de solo lectura y pagos
con PagaYa. **El navegador nunca llama a PagaYa**: solo habla con nuestro backend
Java, que es el único que conoce la API Key del comercio.

## Equipo

| Integrante | Rol en el proyecto |
| --- | --- |
| Carlos Otero | Backend/API, base de datos e integración con PagaYa |
| Enrique Lopez | Frontend (catálogo, carrito, cuenta y modal de pago) |
| Aaron Perez | Frontend (catálogo, carrito, cuenta y modal de pago) |

> Si el grupo tiene otro integrante, añadir su nombre a esta tabla antes de la
> defensa; el resto de la documentación usa estos mismos tres nombres.

## Arquitectura cliente-servidor (Eje 3) y capas (Eje 4)

```
  Navegador / celular
  ┌──────────────────────────────────────────────┐
  │ Next.js 16 · export estático (Storefront)    │
  │ catálogo · carrito · CUENTA G6 · Mi Cuenta   │
  │ CRM /admin/ · fetch same-origin a /api/*     │
  └──────────────────┬───────────────────────────┘
                     │ HTTP/JSON · /api/* (sin X-Api-Key)
                     ▼
  ┌──────────────────────────────────────────────┐
  │ Backend Java 8 puro (sin frameworks)         │
  │ TiendaG6 → controller → service →            │
  │            integracion → repository          │
  │ http/ (Peticion, Respuesta, Validador,       │
  │        sesiones, límite por IP) · util/       │
  └──────────┬───────────────────────┬────────────┘
             │ JDBC/PreparedStatement│ HTTP + X-Api-Key
             ▼                       ▼
  ┌────────────────────┐   ┌──────────────────────────────┐
  │ PostgreSQL 17      │   │ PagaYa (API externa)         │
  │ tienda_g6          │   │ :8080 entrega / :8090 local  │
  │ producto · cliente │   │ cobros + app Billetera donde │
  │ pedido · línea ·   │   │ el cliente aprueba/rechaza   │
  │ otp_codigo         │   │ (nunca la llama el navegador)│
  └────────────────────┘   └──────────────────────────────┘
```

| Capa | Clases reales del repositorio | Responsabilidad |
| --- | --- | --- |
| Presentación | `apps/storefront` (Next.js export) + `apps/backend/web/` | UI estática; solo llama a la API propia del mismo origen. |
| Controller | `PedidoController`, `ClienteController`, `AdminController`, `ManejadorBase`, `Peticion`, `Respuesta`, `Validador` | Rutas, validación, CORS, sesiones, límites y formato de error. |
| Service | `PedidoService`, `ClienteService`, `OtpService`, `IdempotenciaPedidos` | Reglas de negocio: stock, hash PBKDF2, OTP y anti-doble-clic. |
| Integración | `PagaYaCliente`, `ErrorPagaYa` | Único cliente HTTP de PagaYa; normaliza URL, envía `X-Api-Key`, timeouts 5 s / 10 s y traduce errores. |
| Repository | `PedidoRepository`, `InventarioRepository`, `ClienteRepository`, `OtpRepository` | JDBC con `PreparedStatement` y transacciones (`SELECT ... FOR UPDATE`). |
| Modelo / util | `Pedido`, `ItemPedido`, `Cliente`, `OtpCodigo`, `Factura`, `Json`, `Pbkdf2`, `EnviadorCorreoSmtp` | DTOs, JSON, hash y entrega del OTP. |

La URL de PagaYa y su API Key viven **únicamente** en
`apps/backend/tienda-g6.properties`, ignorado por Git; se entrega
`apps/backend/tienda-g6.properties.example` como plantilla sin secretos.
`/api/salud` informa `pagayaUrl` y `apiKeyConfigurada` (booleano), nunca la clave.

## Regla propia y mejoras de producción

- **Stock reservado:** `disponible = stock - reservado`. Al crear el pedido se
  apartan las unidades en la misma transacción; `stockBajo` avisa cuando quedan
  ≤ 3 (`umbral_alerta`).
- **Devolución automática:** `RECHAZADO`, `VENCIDO` y `ANULADO` liberan la
  reserva; `REEMBOLSADO` devuelve las unidades al `stock`. El cambio de estado y
  el movimiento de inventario ocurren juntos con bloqueo de fila.
- **Idempotencia doble:** la cabecera del navegador evita dos pedidos locales por
  doble clic (TTL 10 min) y `Idempotency-Key: g6-{referencia}` evita dos cobros
  en PagaYa si se pierde la respuesta.
- **Seguridad:** PIN hasheado con PBKDF2-HMAC-SHA256 (120 000 iteraciones + sal
  de 16 bytes); login 2FA en dos pasos con OTP de 6 dígitos por correo (o log en
  demo), cookie opaca `HttpOnly`; sesiones CRM y cliente separadas; 5/min por IP
  en login/OTP y en registro público.
- **Cuenta y CRM:** modal `CUENTA G6` con pestañas **Iniciar sesión** y
  **Crear cuenta** (nombre, teléfono, correo y PIN con toggle). **Mi Cuenta** es
  una página independiente en `/cuenta/` que se abre en otra pestaña desde la
  cabecera fija y muestra perfil, historial, cancelación de pedidos pendientes y
  facturas. La cabecera revalida la cookie con `/api/clientes/sesion` al montar y
  al recuperar el foco, así que no muestra una sesión vencida. El CRM `/admin/`
  no se enlaza desde la tienda, lleva `noindex` y es de solo lectura salvo el
  alta de clientes.
- **Facturación:** factura digital `FAC-2026-000{id}` con ITBMS panameño del 7 %
  incluido en el cobro (`subtotal = monto / 1.07`), líneas guardadas y pago
  PagaYa; disponible para admin y para el dueño del pedido.
- **Sucursales:** mapa SVG interactivo de Panamá con cinco sedes y la casa matriz
  en David, Chiriquí; cada punto muestra dirección, horario, teléfono y correo.
- **Asistente virtual:** botón flotante con chat guionizado de demostración para
  envíos, PagaYa, sucursales, horarios y garantías; no consulta pedidos ni datos
  reales de clientes.
- **Mensajes de voz:** tres audios MP3 integrados con un reproductor accesible:
  bienvenida en el hero, guía de ayuda en Contacto y despedida en el pie. Sin
  autoplay, con transcripción accesible y un solo audio activo a la vez; los
  archivos viven en `apps/storefront/public/audio/`.

## Inicio rápido y puesta en marcha

```bash
cp .env.example .env                 # una sola vez; ajusta valores locales
./scripts/arrancar-todo.sh           # local: tienda :8085 + PagaYa :8090
./scripts/arrancar-todo.sh status    # contenedores, endpoints y PID
./scripts/arrancar-todo.sh --pagaya-url http://localhost:8090   # restaurar
```

El script levanta PostgreSQL + PagaYa con Docker, crea/siembra la base, compila
el frontend (`pnpm build` → `out/` → `apps/backend/web/`), compila el jar con
JDK 8 y reinicia el backend.

### Paso a paso (si se quiere hacer a mano)

```bash
# 1) Base de datos (PostgreSQL en localhost:5433; usuario pagaya)
docker exec -i pagaya-db psql -U pagaya -d pagaya -f - < apps/backend/sql/00-crear-base.sql
docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < apps/backend/sql/01-esquema.sql
docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < apps/backend/sql/02-inventario.sql

# 2) Configuración real (ignorada por Git; no incluir secretos en el repo)
cp apps/backend/tienda-g6.properties.example apps/backend/tienda-g6.properties
# rellenar puerto, pagaya.url, pagaya.api_key, admin.pin, db.* y SMTP/OTP

# 3) Compilar con Java 8 y arrancar
./apps/backend/compilar.sh
./scripts/arrancar-todo.sh

# 4) Comprobar
curl -fsS http://localhost:8085/api/salud
curl -fsS http://localhost:8085/api/productos | head -c 300
```

- Tienda: <http://localhost:8085/> · CRM: <http://localhost:8085/admin/>
- Cuenta de prueba PagaYa: `60000001` · PIN `1234` (saldo B/. 600 tras `reset`)
- Verificación: `python scripts/verificacion/verificar_g6_next_extra.py` y
  `python scripts/verificacion/verificar_admin.py`.

## Switch en vivo a la PagaYa del docente (≈2 s)

```bash
./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"
```

Omitir `--pagaya-key` si el docente no entrega una clave nueva. El script
comprueba primero `GET <URL>/api/salud`, reescribe solo `pagaya.url` (y la clave
si se da), reinicia únicamente `tienda-g6.jar` y valida que
`http://localhost:8085/api/salud` muestre la URL esperada con `pagaYa: "OK"`.
No levanta Docker, no borra la base y no reconstruye el frontend. Para volver:

```bash
./scripts/arrancar-todo.sh --pagaya-url http://localhost:8090
```

Para el modo entrega completa en `:8081`:
`./scripts/arrancar-todo.sh --entrega --ip IP_DEL_DOCENTE`.
El listado completo está en [`docs/COMANDOS_G6.txt`](docs/COMANDOS_G6.txt).

## Estructura

```
apps/
├── backend/       Servidor Java 8 por capas (controller, service, integracion,
│                  repository, model) y export estático servido desde web/
├── pagaya-api/    Kit original del docente; solo local, ignorado por Git
└── storefront/    Frontend Next.js: catálogo, cuenta, pago y CRM /admin/
infra/
├── docker-compose.yml   PostgreSQL 17 + PagaYa
├── docker/              Dockerfile, jar, drivers, Billetera y SQL de inicialización
└── postgres/            Cluster PostgreSQL portable y scripts .bat (solo local)
docs/
├── architecture/  Diagrama, documento técnico, modelo de datos y capas
├── contracts/     Contrato de la API G6 y de PagaYa
├── guides/        Guion de defensa y guía del kit original
├── reports/       Informe y material del Taller 11
├── screenshots/   Evidencias del flujo y QR regenerable
├── BACKLOG_G6.md
└── COMANDOS_G6.txt
scripts/           Arranque, verificación de entrega y pruebas Playwright
tools/postman/     Colección para probar la API de PagaYa
.env.example       Plantilla de configuración local (copiar a .env)
.gitignore
```

El build de `apps/storefront` (`pnpm build`) genera `out/`, que
`scripts/arrancar-todo.sh` copia a `apps/backend/web`; Java sirve ese contenido
en producción, sin servidor Node. Los antiguos `storefront-legacy` y
`tienda-modelo` se eliminaron de `apps/` y permanecen recuperables en Git.

## Documentación

- [Diagrama de arquitectura (PNG)](docs/architecture/Diagrama_Arquitectura_G6.png) ·
  [Guía textual del diagrama y capas](docs/architecture/DIAGRAMA_ARQUITECTURA_G6.md) ·
  [Modelo de datos](docs/architecture/MODELO_DATOS_G6.md) ·
  [Documento técnico](docs/architecture/Documento_Tecnico_G6_PagaYa.pdf)
- [Contrato de la API G6](docs/contracts/CONTRATO-G6.md) ·
  [Contrato de PagaYa](docs/contracts/CONTRATO-PAGAYA.md) ·
  [Backlog e historias](docs/BACKLOG_G6.md)
- [Informe del Taller 11](docs/reports/Informe_Taller11_G6.md) ·
  [Guion de defensa](docs/guides/GUIA_DEFENSA_G6.md) ·
  [Guía del kit PagaYa](docs/guides/GUIA_KIT_DOCENTE.md)
- [Backend](apps/backend/README.md) · [Storefront](apps/storefront/README.md) ·
  [Infraestructura](infra/README.md)

## Seguridad

La API Key de PagaYa y el PIN del CRM viven solo en
`apps/backend/tienda-g6.properties`; la clave de base de datos también puede
configurarse en `.env` (ambos ignorados por Git), además de copias fuera del
repositorio. No se versionan, no se imprimen en los scripts y
`/api/salud` solo publica un booleano `apiKeyConfigurada`. Si alguna clave llegó
a compartirse, debe rotarse en PagaYa aunque ya esté redactada en el historial.
