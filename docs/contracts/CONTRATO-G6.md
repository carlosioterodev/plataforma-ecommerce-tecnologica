# Contrato de la API · Grupo 6 — G6 TechStore

Este documento tiene **dos contratos**:

- **A.** El que nuestra API ofrece a la página web del Grupo 6 (`puerto 8081`; en pruebas locales `8085`).
- **B.** El que nuestro servidor consume de **PagaYa** (`puerto 8080`; en pruebas locales `8090`).

La página **nunca** llama a PagaYa. La API Key y la URL de PagaYa viven solo en
`apps/backend/tienda-g6.properties` (se entrega `tienda-g6.properties.example`).

---

## A. API propia del negocio (la consume nuestra página)

Base URL: `http://localhost:8081` en la entrega · `http://localhost:8085` en pruebas locales.
Desde el móvil se usa la misma URL que cargó la página (`API_BASE = ''`: IP de la red o túnel ngrok).
Todas las respuestas son JSON UTF-8. Las peticiones con cuerpo usan `Content-Type: application/json`.
Nuestra API **no** exige la `X-Api-Key` de PagaYa (esa clave es solo servidor): la
autenticación propia usa cookies opacas `HttpOnly` (`g6_admin` y
`g6_cliente_sesion`) en las rutas de CRM, portal y factura; el catálogo, el alta
pública y el polling son públicos.

### Perímetro HTTP y límites

- CORS: solo los orígenes de `cors.origenes` en `tienda-g6.properties` y el mismo
  origen de la petición. Se envía `Vary: Origin`; un origen ajeno **no** recibe
  `Access-Control-Allow-Origin`.
- Toda respuesta `/api/*` lleva `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin` y
  `Cache-Control: no-store`. Los archivos estáticos llevan las tres primeras.
- Cuerpo máximo 64 KB: si se excede, `413 Payload Too Large`.
- JSON anidado máximo 20 niveles: si se excede, `400` con detalle
  `Profundidad JSON máxima excedida (20)`.
- Límite por IP con ventana deslizante de 60 segundos (cabecera
  `X-Forwarded-For` si hay proxy/ngrok): **5** peticiones/minuto en las rutas
  `*/login` y `*/otp/*`, **5** peticiones/minuto en `/api/clientes/registro`
  (cupo propio, separado) y **60** peticiones/minuto en el resto. Al excederlo,
  `429 Too Many Requests` con `Retry-After` en segundos. El cupo de autenticación
  se comparte entre `/api/admin/login`, `/api/clientes/login` y las rutas OTP;
  registrar una cuenta nueva **no** consume intentos de login.

**Catálogo de códigos de error propios** (formato único
`{timestamp, status, error, mensaje, ruta, detalles}`):

| Código | Significado en G6 |
| --- | --- |
| `400` | Campo ausente o inválido (PIN no numérico, correo mal formado, JSON con >20 niveles). |
| `401` | Sin sesión admin/cliente, PIN o código OTP incorrectos, o credenciales de cancelación erróneas. |
| `403` | El cliente autenticado intenta ver la factura o cancelar un pedido ajeno. |
| `404` | Pedido, cliente o ruta inexistente (tras autorizar cuando aplica). |
| `405` | Método HTTP no soportado en una ruta conocida. |
| `409` | Teléfono/correo repetidos, cobro en curso con la misma `Idempotency-Key` o transición de estado inválida. |
| `413` | Cuerpo mayor a 64 KB. |
| `422` | Regla de negocio: stock insuficiente, teléfono sin cuenta PagaYa o monto > B/. 500. |
| `429` | Cupo por IP agotado; se envía `Retry-After` en segundos. |
| `503` | PostgreSQL o PagaYa no responden; mensaje limpio, sin error crudo ni API Key. |

### Tabla A · Índice de todos los endpoints activos

| Método | Ruta | Datos que recibe | Respuesta de éxito | Errores propios |
| --- | --- | --- | --- | --- |
| GET | `/api/salud` | — | `200 {"estado":"OK","servicio":"G6 TechStore","pagaYa":"OK\|SIN CONEXIÓN","pagayaUrl":"http://...","apiKeyConfigurada":true\|false}` (nunca devuelve la clave) | — |
| GET | `/api/productos` | — | `200` lista de 18 productos con `id, nombre, marca, precio, stock (disponible), stockTotal, reservado, stockBajo, umbralAlerta, rating, categoria, tipo` | `503` inventario no responde |
| POST | `/api/pedidos` | `{telefono, nombre, descripcion, referencia, monto, detalle, items:[{id,cantidad}]}` + cabecera opcional `Idempotency-Key` | `201 {"id":9,"estado":"PENDIENTE","monto":219.00,"cobroPagaYa":12,"venceEn":"...","referencia":"G6-..."}` + `Location` | `400`, `409`, `413`, `422`, `429`, `503` |
| GET | `/api/pedidos/{id}` | — | `200 {"id":9,"estado":"PAGADO\|PENDIENTE\|RECHAZADO\|ANULADO\|VENCIDO\|REEMBOLSADO","monto":219.00,...}`; si está `PENDIENTE`, consulta PagaYa antes de responder | `404`, `429`, `503` limpio (el frontend reintenta) |
| GET | `/api/pedidos/{id}/factura` | cookie `g6_admin` **o** `g6_cliente_sesion` del dueño | `200` factura `FAC-2026-000{id}` con comercio, cliente, líneas, subtotal, ITBMS 7 %, gran total y pago PagaYa | `401`, `403`, `404`, `405`, `429`, `503` |
| POST | `/api/pedidos/{id}/cancelar` | **admin:** cookie `g6_admin` · **cliente:** cookie `g6_cliente_sesion` o `{telefono, pin}` | **admin:** `200` `ANULADO` (pendiente) o `REEMBOLSADO` (pagado), con stock devuelto. **cliente:** `200` pedido propio `ANULADO`, solo si estaba `PENDIENTE` | `400`, `401`, `403`, `404`, `409`, `429`, `503` |
| GET | `/api/pedidos` | cookie `g6_admin` | `200` últimos 100 pedidos (CRM, solo lectura) | `401`, `429`, `503` |
| GET | `/api/clientes/mis-pedidos` | cookie `g6_cliente_sesion` | `200 {telefono, pedidos:[...]}`; solo los pedidos de ese teléfono | `401`, `405`, `429`, `503` |
| POST | `/api/clientes/registro` | **público** `{nombre, telefono, email, pin}` (4 obligatorios) | `201 {cliente, desafio}` + `Location`: guarda con PBKDF2(120000) y dispara el OTP | `400`, `405`, `409`, `429` (5/min propios), `503` |
| POST | `/api/clientes` | cookie `g6_admin` + `{nombre, telefono, pin, email?}` | `201 {telefono, nombre, email, creadoEn}` + `Location` | `400`, `401`, `409`, `429`, `503` |
| POST | `/api/clientes/login` | `{telefono, pin}` | `200` cliente sin credenciales (sin cookie; compatibilidad) | `400`, `401`, `429` |
| POST | `/api/clientes/otp/enviar` | `{telefono, pin, canal?}` (`email` por defecto o `sms`) | `200 {telefono, nombre, canal, entregadoPor, expiraEn, dev}` + `codigo` solo con `otp.dev=true` | `400`, `401`, `429`, `503` |
| POST | `/api/clientes/otp/verificar` | `{telefono, codigo}` (6 dígitos) | `200 {autenticado:true, telefono, nombre, creadoEn}` + cookie `g6_cliente_sesion` (30 min) | `400`, `401`, `429`, `503` |
| GET | `/api/clientes/sesion` | cookie `g6_cliente_sesion` | `200 {autenticado, telefono, nombre, email, creadoEn}` (perfil público; sin PIN) o `{autenticado:false, telefono:null}` | `429`, `503` |
| POST | `/api/clientes/logout` | cookie `g6_cliente_sesion` | `200 {autenticado:false}` + cookie expirada | `429` |
| GET | `/api/clientes/{telefono}` | cookie `g6_admin` | `200` cliente sin credenciales (CRM) | `401`, `404`, `429`, `503` |
| GET | `/api/clientes` | cookie `g6_admin` | `200` últimos 100 clientes (CRM) | `401`, `429`, `503` |
| GET | `/api/admin/sesion` | — | `200 {"autenticado":true\|false}` | — |
| POST | `/api/admin/login` | `{pin}` (texto o hash `pbkdf2$120000$...`) | `200 {"autenticado":true}` + cookie `g6_admin` HttpOnly (8 h) | `401`, `429`, `503` |
| POST | `/api/admin/logout` | cookie `g6_admin` | `200 {"autenticado":false}` + cookie expirada | — |
| GET | `/api/admin/datos` | cookie `g6_admin` | `200 {resumen, pedidos, clientes, productos}` | `401` |

Los detalles de cada familia (cuerpos, cabeceras y ejemplos) están en las
secciones «Registro de clientes de la tienda» y «CRM (`/admin/`)».

**Resiliencia de PagaYa.** `pagaya.url` se normaliza quitando todas las barras
finales; la clave se lee de `pagaya.api_key` (alias `pagaya.apiKey`). Toda
llamada usa 5 s de conexión y 10 s de lectura. Si no hay respuesta (o PagaYa
devuelve 502/503/504), las operaciones de pago responden
`503 {"timestamp","status":503,"error":"Service Unavailable","mensaje":...,"ruta":...,"detalles":[]}`
sin filtrar el error de red ni la API Key. `/api/salud` sigue en `200` con
`pagaYa=SIN CONEXIÓN` e informa la `pagayaUrl` configurada y si hay clave
(`apiKeyConfigurada`), sin revelarla nunca. En la demo se puede cambiar la URL
sin reconstruir nada:
`./scripts/arrancar-todo.sh --pagaya-url "<URL>"`; si el docente entrega otra
clave, añadir `--pagaya-key "<KEY>"` a ese mismo comando. El script
comprueba primero `/api/salud` de PagaYa y, tras reiniciar Java, verifica que
`/api/salud` del backend apunta a la URL pedida y que `pagaYa=OK`.

**Idempotencia del checkout.** Si el navegador envía `Idempotency-Key`, el
servidor la guarda en memoria (clave = teléfono + valor de la cabecera, TTL de
10 minutos). Un doble clic con la misma clave devuelve el **mismo** pedido y
cabecera `Location`, sin reservar stock ni crear otro cobro. Si el primer intento
falla, la clave se libera y se puede reintentar. Es complementaria a la
`Idempotency-Key: g6-{referencia}` que G6 envía a PagaYa.

**Cancelación.** Antes de anular o reembolsar, el repositorio ejecuta
`SELECT ... FOR UPDATE` sobre la fila del pedido y mantiene la transacción
abierta durante la llamada a PagaYa; un segundo intento concurrente espera y ve
el estado ya cambiado, por lo que no puede haber doble reembolso. El PIN del
cliente se comprueba contra su hash PBKDF2 y el teléfono verificado se coteja con
el del pedido bloqueado. Un pedido `PAGADO` **nunca** se reembolsa desde la tienda:
solo desde el CRM con la cookie de administrador.

**Factura digital (Fase 2C-2).** `GET /api/pedidos/{id}/factura` exige una sesión
válida: con `g6_admin` se ve cualquier pedido; con `g6_cliente_sesion` solo el
pedido cuyo `telefono` coincida con la cookie. Sin sesión es `401`; con la sesión
de otro cliente es `403`. La autenticación se comprueba **antes** de buscar el
pedido, así que un `404` solo llega a quien ya está autorizado. El número es
estable (`FAC-2026-0009`) y la respuesta incluye `comercio` (G6 TechStore, Panamá,
PAB), `cliente` (nombre, teléfono y correo de la tabla `cliente`), `items`,
`subtotal`, `impuestos.itbms`, `granTotal`, `timestamp`, `pago.metodo=PagaYa` y
`pago.transactionId` (= `cobroPagaYa`).

El importe cobrado se considera **con ITBMS incluido**, como en el comercio
panameño: `subtotal = monto / 1.07` y `itbms = monto - subtotal` (redondeo a 2
decimales). Así `granTotal` siempre coincide con `pago.montoCobrado`. No se
inventa RUC, dirección ni un comprobante fiscal oficial; es una factura digital
estructurada para la tienda y el CRM.

### Registro de clientes de la tienda

| Método | Ruta | Cuerpo | Respuesta de éxito | Errores propios |
| --- | --- | --- | --- | --- |
| POST | `/api/clientes` | cookie `g6_admin` + `{nombre, telefono, pin, email?}` | `201 {telefono, nombre, email, creadoEn}` + `Location` | `400` formato (PIN de 4 dígitos, correo válido); `401` sin sesión admin; `409` teléfono o correo repetidos; `429`; `503` BD |
| POST | `/api/clientes/registro` | **público** `{nombre, telefono, email, pin}` (los 4 obligatorios) | `201 {cliente, desafio}` + `Location`: guarda el cliente con hash PBKDF2(120000), dispara su OTP por email y devuelve el desafío ya emitido; la web pasa directo al paso 2 | `400` formato; `405` otro método; `409` teléfono o correo repetidos; `429` tras 5 registros/minuto por IP; `503` BD |
| POST | `/api/clientes/login` | `{telefono, pin}` | `200` cliente sin credenciales (sin cookie; compatibilidad) | `400` formato; `401` teléfono o PIN incorrectos; `429` tras 5 intentos/minuto |
| POST | `/api/clientes/otp/enviar` | `{telefono, pin, canal?}` (`canal` = `email` por defecto o `sms`) | `200 {telefono, nombre, canal, entregadoPor, expiraEn, dev}` + `codigo` solo si `otp.dev=true` | `400` formato; `401` PIN incorrecto; `429` tras 5 intentos/minuto; `503` BD |
| POST | `/api/clientes/otp/verificar` | `{telefono, codigo}` (6 dígitos) | `200 {autenticado:true, telefono, nombre, creadoEn}` + `Set-Cookie: g6_cliente_sesion=<token>; HttpOnly; SameSite=Strict; Max-Age=1800` | `400` formato; `401` código incorrecto, agotado o reutilizado; `429`; `503` BD |
| GET | `/api/clientes/sesion` | cookie `g6_cliente_sesion` | `200 {autenticado, telefono, nombre, email, creadoEn}` (perfil público; sin PIN) o `{autenticado:false, telefono:null}` | `429`; `503` |
| GET | `/api/clientes/mis-pedidos` | cookie `g6_cliente_sesion` | `200 {telefono, pedidos:[...]}`; solo los pedidos de ese teléfono, ordenados por id descendente | `401` sin sesión; `405` otro método; `429`; `503` PagaYa/base no responde |
| POST | `/api/clientes/logout` | cookie `g6_cliente_sesion` | `200 {autenticado:false}` + cookie expirada | `429` |
| GET | `/api/clientes/{telefono}` | cookie `g6_admin` | `200` cliente sin credenciales (CRM) | `401` sin sesión admin; `404` inexistente; `429`; `503` |
| GET | `/api/clientes` | cookie `g6_admin` | `200` últimos 100 clientes (CRM) | `401` sin sesión admin; `429`; `503` |

**Historial del cliente (Fase 2C-1).** `/api/clientes/mis-pedidos` toma el teléfono
**únicamente** de la cookie opaca `g6_cliente_sesion`; `?telefono=` o un cuerpo JSON
jamás amplían la respuesta (`401` si no hay sesión). Cada elemento de `pedidos`
incluye `id, estado, monto, referencia, cobroPagaYa, venceEn, creadoEn, telefono,
nombre, descripcion, detalle, items, subtotal, total, moneda, numeroFactura,
estadoFactura` y `factura`. `items` trae `productoId, nombre, marca, cantidad,
precioUnitario, subtotal` con el precio guardado en el pedido; `total` es el `monto`
del pedido y `subtotal` la suma de líneas. Si hay cobros `PENDIENTE`, el servidor
los sincroniza con PagaYa antes de responder: sin conexión devuelve el `503` limpio
ya descrito, nunca un estado viejo como si estuviera vigente.

La metadata de `factura` es **derivada del pedido** (no hay tabla `factura` ni se
emite un comprobante fiscal): `{numero, serie, fecha, estado, emitida, referencia,
cobroPagaYa, total, moneda}`. `numero` es estable (`G6-F00000009`), `estado` vale
`PENDIENTE | EMITIDA | REEMBOLSADA | ANULADA` según el pedido, y `emitida` solo es
`true` en `PAGADO`. Sirve a la vista de facturación del CRM sin inventar impuestos
ni datos que la base no guarda.

El alta administrativa sigue en `/api/clientes` (cookie `g6_admin`, correo
opcional, mismo formulario de la pestaña Clientes del CRM) para no romper el CRM
ni los scripts de verificación. Además, la tienda ofrece el alta **pública**
`POST /api/clientes/registro`: los cuatro campos son obligatorios, el correo es
el destino del OTP y la respuesta trae el desafío ya generado, sin PIN ni hash.
Tiene su propio cupo de 5/min por IP, independiente del login. El kit siembra la
cuenta de prueba (`60000001` / `Ana Perez`, `ana.perez@test.pa`) directamente por
SQL en `scripts/arrancar-todo.sh reset`, sin llamar a ninguna de las dos rutas.

El PIN se guarda como hash **PBKDF2-HMAC-SHA256** con sal aleatoria de 16 bytes
y **120000 iteraciones** (tabla `cliente`); los hashes antiguos de 60000
iteraciones siguen válidos y se migran solos al primer ingreso correcto. No se
almacena ni se devuelve en claro, y el navegador solo recuerda nombre y teléfono.
El PIN se vuelve a pedir al cancelar un cobro para autorizar la operación.
El alta de usuarios de la **billetera PagaYa** sigue siendo administrativa
(`POST /api/admin/usuarios`, cabecera `X-Admin-Key` del docente).

**Login en dos pasos (Fase 2A).** `/api/clientes/otp/enviar` comprueba el PIN con
el mismo hash PBKDF2 del login y emite un código de 6 dígitos que caduca en 5
minutos. En la tabla `otp_codigo` solo se guarda `PBKDF2(codigo, sal, 120000)` y
su sal; un nuevo código invalida los anteriores del mismo canal. `/verificar`
admite hasta 5 intentos, consume el código con un `UPDATE ... WHERE usado=FALSE`
atómico y devuelve una cookie `g6_cliente_sesion` opaca de 30 minutos con
`HttpOnly` y `SameSite=Strict` (`Secure` cuando la petición llegó por HTTPS
tras proxy). La cookie identifica al cliente al cancelar; por compatibilidad el
modal de cobro sigue aceptando `{telefono, pin}` y la tienda verificada no cambia.
La columna opcional `cliente.email` y la tabla `otp_codigo` se crean con
`IF NOT EXISTS` en `sql/01-esquema.sql`.

**Entrega del código (Fase 2B).** `entregadoPor` describe lo que pasó realmente:
- `email`: con `smtp.habilitado=true`, `canal=email` y correo en el cliente, se
  envía un mensaje MIME `multipart/alternative` (texto + HTML de G6 TechStore)
  con el código de 6 dígitos. El cliente SMTP es Java puro (JDK sockets):
  STARTTLS en 587/25, TLS implícito en 465, AUTH PLAIN o LOGIN. No hay
  dependencias nuevas y la clave SMTP nunca se escribe en logs.
- `log`: con SMTP apagado, sin correo en el cliente, con `canal=sms` (no hay
  proveedor SMS) o si el envío falla, el código se imprime en la consola del
  servidor con el prefijo `[OTP]`. Así una demo nunca queda bloqueada por
  firewall, red o credenciales.

Configuración en `tienda-g6.properties`: `smtp.habilitado`, `smtp.host`,
`smtp.puerto`, `smtp.usuario`, `smtp.clave` y `smtp.remitente` (plantilla sin
secretos en `tienda-g6.properties.example`). `otp.dev=true` (modo local) además
devuelve el código en la respuesta para probar sin correo; en entrega debe ser
`false`. La caída al log no cambia el contrato ni invalida el código.

En la web, «Iniciar sesión» vive en la **cabecera fija**, visible sin abrir el
carrito. El modal `CUENTA G6` tiene dos pestañas: **Iniciar sesión** (por defecto,
PIN + OTP) y **Crear cuenta** (nombre completo, teléfono, correo electrónico y
PIN con botón de mostrar/ocultar). Registrar llama una sola vez a
`/api/clientes/registro` y ya muestra el paso 2 con el código de 6 dígitos; al
verificarlo, la cabecera saluda al cliente y la sesión queda en la cookie
`HttpOnly`. **Mi Cuenta** es una página independiente en `/cuenta/`: el botón de
la cuenta la abre en una pestaña nueva, fuera de la tienda, y se apoya en
`GET /api/clientes/sesion` para el perfil público (el navegador solo recuerda
nombre, teléfono y correo en `localStorage`). El checkout solo permite pagar si
hay una cuenta activa; si no la hay, muestra un aviso y abre el modal. El modal
de cobro pide de nuevo el PIN para autorizar «Cancelar cobro»: el navegador
nunca lo guarda.

### CRM (`/admin/`)

El panel está en el mismo export estático (`/admin/index.html`): consulta datos
y permite dar de alta clientes con nombre, teléfono, PIN y correo opcional.
La autenticación es **del servidor**: el PIN se compara con `admin.pin` (properties,
ignorado por Git) y la respuesta fija una cookie opaca `g6_admin` con `HttpOnly`,
`SameSite=Strict` y 8 horas de validez. El navegador no guarda el PIN ni el token.

`admin.pin` admite el PIN en texto plano (compatibilidad con entregas anteriores)
o un hash `pbkdf2$<iteraciones>$<saltHex>$<hashHex>` calculado con
`pa.ac.unachi.g6.util.Pbkdf2` (120000 iteraciones, sal de 16 bytes). Para generarlo:
`cd apps/backend && java -cp tienda-g6.jar pa.ac.unachi.g6.util.Pbkdf2`, escribiendo
el PIN por stdin para que no quede en el historial de la consola. El login del CRM
está limitado a 5 intentos por minuto e IP (429 + `Retry-After`).

| Método | Ruta | Cuerpo / cookie | Respuesta de éxito | Errores |
| --- | --- | --- | --- | --- |
| GET | `/api/admin/sesion` | — | `200 {"autenticado":true\|false}` | — |
| POST | `/api/admin/login` | `{pin}` | `200 {"autenticado":true}` + `Set-Cookie: g6_admin=<token>; HttpOnly; SameSite=Strict; Max-Age=28800` | `401` PIN incorrecto; `429` tras 5 intentos/minuto; `503` PIN no configurado |
| POST | `/api/admin/logout` | cookie `g6_admin` | `200 {"autenticado":false}` + cookie expirada | — |
| GET | `/api/admin/datos` | cookie `g6_admin` | `200 {resumen, pedidos, clientes, productos}` | `401` sin sesión |

`resumen` = `{pedidos, pagados, pendientes, cancelados, clientes, productos,
ingresos, stockBajo, reservado}`; `ingresos` suma solo pedidos `PAGADO`. Cada pedido
usa la misma vista de facturación que `/api/clientes/mis-pedidos`: campos de
`GET /api/pedidos/{id}` más `telefono, nombre, descripcion, detalle, items,
subtotal, total, moneda, numeroFactura, estadoFactura` y `factura`. Cada cliente
incluye `telefono, nombre, email, creadoEn`.
No hay rutas para modificar pedidos ni productos; el alta de clientes usa
`POST /api/clientes` con la cookie `g6_admin`.

### Reglas propias de G6 (inventario)

- `disponible = stock - reservado`. El precio **siempre** se toma de la tabla `producto`;
  el `monto` del navegador solo se usa si no viene `items` (compatibilidad).
- `PENDIENTE` → `reservado += cantidad`. `PAGADO` → `stock -= cantidad` y `reservado -= cantidad`.
- `RECHAZADO` / `VENCIDO` / `ANULADO` → `reservado -= cantidad` (unidades devueltas al local).
- `REEMBOLSADO` → `stock += cantidad`.
- `stockBajo` es `disponible <= umbral_alerta` (3 por defecto) y se muestra en la tarjeta del producto.
- Los movimientos y el cambio de estado suceden en **una transacción** con `SELECT ... FOR UPDATE`.

### Formato único de error (idéntico al de PagaYa)

```json
{
  "timestamp": "2026-11-25T14:54:54",
  "status": 422,
  "error": "Unprocessable Entity",
  "mensaje": "Stock insuficiente para Samsung Galaxy A54 5G (quedan 8 unidades)",
  "ruta": "/api/pedidos",
  "detalles": []
}
```

---

## B. Llamadas que nuestro servidor hace a PagaYa

Contrato completo del kit: `CONTRATO-PAGAYA.md`. Estas son las llamadas que
**realmente hace** `PagaYaCliente`. Cabeceras en toda petición:
`X-Api-Key: <secreto del comercio G6>` y, al crear cobros,
`Idempotency-Key: g6-{referencia}`. Ninguna la hace el navegador.

### Tabla B · Llamadas salientes y reacción del servidor

| Momento | Llamada a PagaYa | Payload / cabeceras | Éxito | Reacción de G6 si responde bien | Si falla |
| --- | --- | --- | --- | --- | --- |
| Arranque / verificación | `GET /api/salud` | Solo `X-Api-Key` | `200 {"estado":"OK"}` | `/api/salud` propio reporta `pagaYa: "OK"` y `pagayaUrl` | Sin respuesta (5 s/10 s) → `pagaYa: "SIN CONEXIÓN"`; operaciones de pago devuelven `503` limpio, el backend sigue vivo |
| Identificar comercio | `GET /api/comercio` | Solo `X-Api-Key` | `200 {id, nombre, saldo}` | Se verifica nombre/saldo en la consola del servidor | Error registrado sin exponer la clave; no bloquea el arranque |
| Crear pedido | `POST /api/cobros` | `X-Api-Key`, `Idempotency-Key: g6-{referencia}`, `{telefonoCliente, monto, descripcion, referencia}` | `201` (o `200` con el mismo cobro si se repite la clave) `{id, estado:"PENDIENTE", venceEn,...}` + `Location` | Guarda `cobro_id` y `venceEn` en `pedido`, deja `reservado += cantidad` y muestra el cobro en la Billetera | `400`/`401`/`404`/`409`/`422`/`503`: `PedidoService` marca el pedido `ANULADO` y **devuelve el stock**; la tienda responde `422` (regla de negocio) o `503` (sin conexión) con `{timestamp,status,error,mensaje,ruta,detalles}`, sin filtrar error de red ni API Key |
| Consultar pedido (polling cada 3 s) | `GET /api/cobros/{id}` | Solo `X-Api-Key` | `200 {id, estado, monto,...}` | `PAGADO` → pedido `PAGADO`, `stock -= cantidad; reservado -= cantidad`. `RECHAZADO`/`VENCIDO` → pedido cerrado y reserva liberada. `ANULADO`/`REEMBOLSADO` se reflejan igual (`REEMBOLSADO` además devuelve unidades al `stock`) | `404` → `404` propio. Sin respuesta → `503` propio limpio; el frontend reintenta y nunca muestra un estado viejo como vigente |
| Cancelar pedido pendiente | `POST /api/cobros/{id}/anular` | `X-Api-Key`, sin cuerpo | `200 {id, estado:"ANULADO"}` | Pedido `ANULADO` y `reservado -= cantidad` | `409` si el cobro ya cambió de estado (se sincroniza antes y se informa el estado real); `503` si no responde, sin liberar stock dos veces |
| Cancelar pedido pagado (solo admin) | `POST /api/cobros/{id}/reembolso` | `X-Api-Key`, sin cuerpo | `200 {id, estado:"REEMBOLSADO"}` | Pedido `REEMBOLSADO`, dinero devuelto al cliente y `stock += cantidad` | `409` si no se puede reembolsar; `503` si no responde. La transacción con `SELECT ... FOR UPDATE` impide doble reembolso |

### Estados del cobro/pedido

`PENDIENTE` → `PAGADO` · `RECHAZADO` · `VENCIDO` · `ANULADO` · `REEMBOLSADO`.
El estado de nuestro pedido **espeja** el del cobro de PagaYa; nunca guardamos saldos
ni datos de cuentas ajenas. Los seis estados y su efecto sobre `stock`/`reservado`
están detallados en «Reglas propias de G6 (inventario)».

### Idempotencia

`Idempotency-Key = "g6-" + referencia`. Si el navegador reintenta el checkout o se cae la
conexión después de crear el cobro, PagaYa devuelve el **mismo** cobro (`200`, mismo `id`)
en vez de cobrar dos veces. Además, la API propia acepta la cabecera opcional
`Idempotency-Key` en `POST /api/pedidos` (caché en memoria, clave = teléfono + valor,
TTL de 10 minutos): un doble clic devuelve el mismo pedido local y su `Location`, sin
reservar stock ni crear otro cobro. Si el primer intento falla, la clave se libera.

