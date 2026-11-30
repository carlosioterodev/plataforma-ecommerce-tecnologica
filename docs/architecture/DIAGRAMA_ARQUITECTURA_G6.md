# Arquitectura cliente-servidor y capas · Grupo G6

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Compañero textual del PNG [`Diagrama_Arquitectura_G6.png`](Diagrama_Arquitectura_G6.png)
y del [documento técnico](Documento_Tecnico_G6_PagaYa.pdf). Cubre el **Eje 3
(cliente-servidor)** y el **Eje 4 (MVC / arquitectura en capas)**.

## 1. Flujo exacto de tres eslabones

```
  Navegador / celular (cliente HTTP)
  ┌───────────────────────────────────────────────────────────────┐
  │ Next.js Static Storefront  (apps/storefront, export → web/)   │
  │ catálogo · carrito · CUENTA G6 · Mi Cuenta · CRM en /admin/    │
  │ fetch same-origin a /api/* · sin X-Api-Key · sin API Key       │
  └────────────────────────────┬──────────────────────────────────┘
                               │ HTTP/JSON · /api/*
                               │ :8081 en entrega · :8085 en local
                               ▼
  ┌───────────────────────────────────────────────────────────────┐
  │ Pure Java 8 Backend (sin frameworks) · TiendaG6.java          │
  │                                                               │
  │   controller  →  service  →  integracion  →  repository       │
  │  PedidoController  PedidoService  PagaYaCliente  PedidoRepo   │
  │  ClienteController ClienteService ErrorPagaYa  InventarioRepo │
  │  AdminController   OtpService                 ClienteRepo     │
  │                                               OtpRepository   │
  │  http/: ManejadorBase, Peticion, Respuesta, Validador,        │
  │         AdminSesion, SesionCliente (CORS, 429, cookies)       │
  │  util/: Json, Pbkdf2, EnviadorCorreoSmtp, IdempotenciaPedidos │
  └──────────┬───────────────────────────────┬────────────────────┘
             │ JDBC / PreparedStatement      │ HTTP + X-Api-Key
             │ transacciones FOR UPDATE      │ 5 s connect / 10 s read
             ▼                               ▼
  ┌────────────────────────────┐  ┌─────────────────────────────────────┐
  │ PostgreSQL 17 · tienda_g6  │  │ External PagaYa API                 │
  │ :5433 (Docker)             │  │ :8080 entrega · :8090 local         │
  │ producto · cliente         │  │ POST /api/cobros (+Idempotency-Key) │
  │ pedido · linea_pedido      │  │ GET  /api/cobros/{id}               │
  │ otp_codigo                 │  │ POST /api/cobros/{id}/anular        │
  │                            │  │ POST /api/cobros/{id}/reembolso     │
  │                            │  │ Billetera: el cliente aprueba/rechaza│
  └────────────────────────────┘  └─────────────────────────────────────┘
```

**Regla de oro (Eje 3):** el navegador **nunca** se comunica directamente con
PagaYa. La única clase que habla con PagaYa es `PagaYaCliente`, en el servidor.
La API Key se lee de `apps/backend/tienda-g6.properties` (ignorado por Git;
plantilla `tienda-g6.properties.example`) y no aparece en el código, en el
navegador, en los logs ni en `/api/salud` (solo `apiKeyConfigurada: true|false`).

## 2. Responsabilidades por capa (Eje 4)

| Capa | Clases reales (`apps/backend/src/pa/ac/unachi/g6/`) | Responsabilidad |
| --- | --- | --- |
| Servidor / vista servida | `TiendaG6.java`, `web/` | Servidor HTTP `HttpServer` de Java 8, archivos estáticos del export Next.js, despacho a los controllers. |
| Controller (V/C) | `PedidoController`, `ClienteController`, `AdminController` | Traducen la URL y el método a operaciones de negocio; validan parámetros, cookies y errores; devuelven `Respuesta`. |
| Infraestructura HTTP | `ManejadorBase`, `Peticion`, `Respuesta`, `Validador`, `AdminSesion`, `SesionCliente`, `http/...` | CORS, cabeceras de seguridad, `Cache-Control: no-store`, cuerpo ≤64 KB (413), JSON ≤20 niveles (400), cupo por IP (429 + `Retry-After`), sesiones opacas HttpOnly. |
| Service | `PedidoService`, `ClienteService`, `OtpService`, `util/IdempotenciaPedidos` | Reglas: recalcular precios, reservar/devolver stock, sincronizar estados, hashear PIN, emitir/verificar OTP y evitar doble clic/cobro. |
| Integración | `PagaYaCliente`, `ErrorPagaYa` | Único cliente HTTP de PagaYa: normaliza URL, envía `X-Api-Key` e `Idempotency-Key`, aplica timeouts y convierte errores a excepciones `ApiException`. |
| Repository | `PedidoRepository`, `InventarioRepository`, `ClienteRepository`, `OtpRepository` | Acceso JDBC con `PreparedStatement`, transacciones y `SELECT ... FOR UPDATE` para inventario. |
| Modelo | `Pedido`, `ItemPedido`, `Cliente`, `OtpCodigo`, `Factura` | DTOs que viajan entre capas; `Factura` calcula el ITBMS 7 % panameño (`FAC-2026-000{id}`). |
| Utilidades | `Json`, `Pbkdf2`, `EnviadorCorreoSmtp` | Serialización, hash PBKDF2(120000)+sal y entrega del OTP por correo/STARTTLS o log local. |
| Errores | `ApiException`, `DatosInvalidosException`, `NoAutorizadoException`, `NoEncontradoException`, `ConflictoException`, `ReglaNegocioException`, `ServicioNoDisponibleException` | Un único formato `{timestamp, status, error, mensaje, ruta, detalles}` mapeado a 400/401/403/404/409/413/422/429/503. |

La vista es el export estático de Next.js en `apps/storefront` (`app/page.tsx`,
`components/storefront.tsx`, `app/admin/page.tsx`, `components/admin-panel.tsx`,
`lib/g6-api.ts`, `lib/g6-admin-api.ts`). No hay servidor Node en producción:
`pnpm build` genera `out/` y el script lo copia a `apps/backend/web/`.

## 3. Recorrido de un pago (secuencia)

```
 Cliente        Storefront        PedidoController/PedidoService      PagaYaCliente       PagaYa       Billetera
   |                 |                        |                            |               |              |
   |-- elegir items ->|                        |                            |               |              |
   |-- Pagar -------> |-- POST /api/pedidos -> |                            |               |              |
   |                 |  + Idempotency-Key     |-- valida stock             |               |              |
   |                 |                        |-- INSERT pedido+lineas     |               |              |
   |                 |                        |-- reservado += cantidad    |               |              |
   |                 |                        |--------------------------->|-- POST /api/cobros ----------->|
   |                 |                        |                            |<-- 201 PENDIENTE, venceEn -----|
   |<-- 201 pedido --|                        |<-- cobro_id + venceEn      |               |              |
   |                 |                        |                            |               |<-- notificación|
   |                 |-- GET /api/pedidos/{id} cada 3 s                    |               |  (PAGADO)     |
   |                 |                        |--------------------------->|-- GET /api/cobros/{id} ------->|
   |                 |                        |<---------------------------|<-- PAGADO --------------------|
   |                 |                        |-- transacción: stock -= cantidad; reservado -= cantidad   |
   |<-- PAGADO + factura disponible ----------|                            |               |              |
```

Si `POST /api/cobros` falla: `PedidoService` marca el pedido `ANULADO`, **libera
la reserva** y devuelve `422` (regla de negocio) o `503` (sin conexión) con
mensaje limpio. Si la respuesta se pierde, la misma `Idempotency-Key:
g6-{referencia}` devuelve el mismo cobro en lugar de cobrar dos veces.

Si el pedido se cancela: `POST /api/cobros/{id}/anular` (pendiente) libera la
reserva; `POST /api/cobros/{id}/reembolso` (pagado, solo admin) devuelve el
dinero y `stock += cantidad`. Vencimiento, rechazo y anulación liberan la
reserva; el detalle está en [`MODELO_DATOS_G6.md`](MODELO_DATOS_G6.md).

## 4. Seguridad y límites

- API Key y URL de PagaYa: solo `tienda-g6.properties` (ignorado). Alias
  `pagaya.apiKey` permitido por compatibilidad; clave canónica `pagaya.api_key`.
- CORS: orígenes de `cors.origenes` + mismo origen; `Vary: Origin`.
- Sesiones separadas: `g6_admin` (8 h) y `g6_cliente_sesion` (30 min), opacas e
  `HttpOnly`. El PIN del CRM puede guardarse como hash `pbkdf2$120000$...`.
- PIN de cliente: PBKDF2-HMAC-SHA256 con 120 000 iteraciones + sal de 16 bytes;
  OTP de 6 dígitos hasheado con caducidad de 5 min y máximo 5 intentos.
- Cupo por IP: 5/min en login y OTP, 5/min propio en registro público, 60/min en
  el resto → `429` + `Retry-After`.
- Timeouts de PagaYa: 5 s de conexión y 10 s de lectura. Sin conexión,
  `/api/salud` sigue en 200 con `pagaYa=SIN CONEXIÓN` y el pago devuelve `503`.

## 5. Conmutación en vivo del proveedor

`./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"`
verifica `GET <URL>/api/salud`, reescribe solo `pagaya.url`/clave, reinicia
únicamente el jar Java (~2 s) y valida `/api/salud` propio. No levanta Docker,
no borra la base ni reconstruye el frontend. La API Key nunca se imprime.
Volver al kit local: `./scripts/arrancar-todo.sh --pagaya-url http://localhost:8090`.

## 6. Contratos y prueba

- API propia: [`../contracts/CONTRATO-G6.md`](../contracts/CONTRATO-G6.md) (21
  endpoints activos, tabla A y catálogo de errores).
- API externa: [`../contracts/CONTRATO-PAGAYA.md`](../contracts/CONTRATO-PAGAYA.md)
  (tabla B: cómo G6 consume cada llamada y reacciona a cada error).
- Historias y trazabilidad: [`../BACKLOG_G6.md`](../BACKLOG_G6.md).
- Datos: [`MODELO_DATOS_G6.md`](MODELO_DATOS_G6.md).
- Verificación: `python scripts/verificacion/verificar_g6_next_extra.py` y
  `python scripts/verificacion/verificar_admin.py` → `errores: []`.
