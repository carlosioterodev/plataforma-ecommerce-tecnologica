# Taller 11 y Proyecto MVP — PagaYa

## Informe del Grupo 6 · G6 TechStore

| Campo | Detalle |
| --- | --- |
| Asignatura | Programación V (PROG 309, código 28186) |
| Eje temático | 3 · Patrón cliente-servidor · 4 · Arquitectura en capas / MVC |
| Semana | 11 · Diseño cliente-servidor · 12 · MVP final y release |
| Grupo | 6 — Negocio asignado: **Tienda de tecnología** |
| Regla propia | Inventario con stock reservado mientras espera el pago, devuelto si no se completa, y alerta de stock bajo |
| Integrantes | Carlos Otero — Backend/API, BD e integración · Enrique Lopez — Frontend · Aaron Perez — Frontend |
| Repositorio | `ProgV_S11_Kit_PagaYa Enrique/ProgV_S11_Kit_PagaYa` (Git, `main`) |
| Estado | **Release final** · 21 endpoints propios · 15 historias · verificaciones en verde |
| Fecha | 29 de noviembre de 2026 |

---

## 1. Objetivo

Diseñar y validar la arquitectura cliente-servidor de un negocio propio que cobra con
PagaYa: explorar la API del docente, dibujar el diagrama, escribir los dos contratos,
definir el modelo de datos y el backlog del MVP, e implementar el pago de extremo a
extremo con la regla propia del Grupo 6 (inventario con reserva de stock), además de
cuenta de cliente con OTP, portal «Mi Cuenta», CRM y facturación con ITBMS.

## 2. Marco teórico breve

**Patrón cliente-servidor de tres eslabones.** La página del grupo es cliente **solo**
de nuestro servidor Java; nuestro servidor es cliente de PagaYa. El navegador nunca
conoce la URL privada ni la API Key del comercio. PagaYa expone REST sobre HTTP, con
códigos 200/201/400/401/404/409/422/423/503 y un formato único de error.

**Idempotencia.** La cabecera `Idempotency-Key` permite que un reintento de la misma
operación devuelva el resultado original en vez de crear un segundo cobro. G6 la usa
dos veces: `g6-{referencia}` hacia PagaYa y una clave opcional del navegador (TTL
10 min) hacia nuestra propia API para evitar doble pedido local.

**Estados del cobro.** `PENDIENTE → PAGADO | RECHAZADO | VENCIDO | ANULADO | REEMBOLSADO`.
Nuestro pedido guarda `cobro_id` y espeja ese estado; no copia saldos ni datos de cuentas.

**Capas del servidor.** `controller → service → integracion (PagaYaCliente) → repository`,
con `PreparedStatement` para el acceso a datos y transacciones con `SELECT ... FOR
UPDATE` para el inventario. La vista es un export estático de Next.js servido por
Java, sin Node en producción.

**Desviación documentada.** La guía pide MariaDB/MySQL; el kit entregado trae scripts y
driver PostgreSQL, por lo que el MVP usa **PostgreSQL (Docker, puerto 5433)** con el
mismo patrón JDBC/`PreparedStatement`. La migración a MariaDB sería equivalente a nivel
de sentencias SQL.

---

## 3. Parte 1 · Exploración de PagaYa

Práctica local con PagaYa en `http://localhost:8090`, API Key del comercio G6 leída
desde `tienda-g6.properties`, `Idempotency-Key: g6-prueba-1`, billetera `60000002`
(PIN `1234`) y `60000005` (saldo B/. 15.00).

| # | Quién | Acción | Esperado | Obtenido | Mensaje / detalle |
| --- | --- | --- | --- | --- | --- |
| 1 | Comercio | `GET /api/comercio` (`X-Api-Key`) | 200 con nombre y saldo | **200** | `{"id":7,"nombre":"G6 Tienda de Tecnología","saldo":0.0}` |
| 2 | Comercio | `POST /api/cobros` a `60000002`, B/. 3.50 | 201, `PENDIENTE`, cabecera `Location` | **201** | `id=1`, `estado=PENDIENTE`, `venceEn=...T15:04:54`, `Location: http://localhost:8090/api/cobros/1` |
| 3 | Comercio | Repetir paso 2 con la misma `Idempotency-Key` | 200, mismo id, `Idempotent-Replayed` | **200** | Mismo `id=1`. Esta versión de PagaYa no devolvió la cabecera `Idempotent-Replayed`, pero sí el mismo recurso (no creó un cobro nuevo). |
| 4 | Cliente | Billetera: ver el cobro y pulsar Pagar | Saldo baja B/. 3.50 | **200** | Cobro aprobado desde la billetera; estado del cobro `PAGADO` |
| 5 | Comercio | `GET /api/cobros/1` | 200, `PAGADO` | **200** | `{"id":1,...,"estado":"PAGADO","actualizadoEn":"2026-11-25T14:54:54"}` |
| 6 | Cliente | Intentar aprobar otra vez con Postman | 409 «ya no está pendiente» | **409** | `El cobro 1 ya no está pendiente: está PAGADO` |
| 7 | Comercio | Cobro de B/. 25 a `60000005` y aprobarlo | 422 saldo insuficiente | **201 → 422** | El cobro se crea `PENDIENTE`; al aprobar: `Saldo insuficiente: tiene B/. 15.00 y el cobro es de B/. 25.00` |
| 8 | Comercio | `POST /api/cobros/1/reembolso` | 200, `REEMBOLSADO`, saldo devuelto | **200** | `{"id":1,...,"estado":"REEMBOLSADO"}`; el saldo del cliente vuelve |

### Preguntas para el informe

**1. ¿Qué hubiera pasado en el paso 3 sin la Idempotency-Key? Describe un caso real.**

Se crearía un **segundo cobro** con otro `id` y el cliente podría pagar dos veces. Caso
real: el cliente pulsa «Pagar», la respuesta HTTP se pierde por una caída de red y el
frontend reintenta; sin la clave, PagaYa registra dos cobros de B/. 3.50 y la billetera
muestra dos cargos. Con `Idempotency-Key: g6-{referencia}`, el reintento devuelve el mismo
recurso (`200`, mismo `id`), por lo que la tienda no duplica el cargo ni el pedido. El
navegador además envía una clave propia a `POST /api/pedidos` para no duplicar el pedido
local en un doble clic.

**2. En el paso 5, ¿cómo se entera el comercio de que el cliente ya pagó? ¿Qué alternativa
existe a preguntar cada pocos segundos?**

Nuestro servidor pregunta `GET /api/cobros/{id}` y compara el estado con el guardado en
la tabla `pedido`; la página hace polling de `/api/pedidos/{id}` cada **3 s**, y el
servidor consulta a PagaYa antes de responder. La alternativa ideal sería un
**webhook/callback**: PagaYa notifica al servidor del comercio cuando el cobro cambia de
estado, y el servidor difunde el cambio a la página por **WebSocket/SSE**. Eso evita
consultas periódicas; PagaYa (versión del kit) no expone webhooks, por eso usamos polling.

**3. ¿Por qué el paso 6 responde 409 y el paso 7 responde 422?**

El **409 Conflict** del paso 6 es un conflicto de **estado**: la petición está bien
formada, pero el cobro ya pasó de `PENDIENTE` a `PAGADO`, así que la transición
«aprobar» no es válida; responder 200 movería el dinero dos veces. El **422 Unprocessable
Entity** del paso 7 es una regla de **negocio**: el cuerpo es válido (teléfono, monto,
descripción), pero la cuenta de `60000005` solo tiene B/. 15.00 y el cobro es de B/. 25.00;
no es un error de sintaxis (400) ni de autenticación (401), sino una operación que no se
puede completar con los datos actuales.

---

## 4. Parte 2 · Diagrama de arquitectura

![Diagrama de arquitectura del Grupo 6](../architecture/Diagrama_Arquitectura_G6.png)

El diagrama cumple los cinco requisitos:

1. La página web habla **solo** con nuestro servidor; no hay flecha directa hacia PagaYa.
2. Capas con nombres reales: `PedidoController`, `ClienteController`,
   `AdminController`, `PedidoService`, `ClienteService`, `OtpService`, `PagaYaCliente`,
   `PedidoRepository`, `InventarioRepository`, `ClienteRepository`, `OtpRepository`,
   `Peticion`, `Respuesta`, `Validador`, `Json`.
3. Base propia `tienda_g6` (`pedido`, `producto`, `linea_pedido`, `cliente`,
   `otp_codigo`); la API Key está en `apps/backend/tienda-g6.properties` (ignorado por
   Git), **nunca** en el código ni en el navegador.
4. Protocolos y puertos: navegador → servidor G6 HTTP/JSON `:8081` (`:8085` en pruebas
   locales) → PagaYa HTTP/JSON `:8080` (`:8090` local) con cabecera `X-Api-Key`.
5. La app **Billetera** (`:8080/billetera`) es el canal por el que el cliente aprueba o
   rechaza el cobro; la tienda solo consulta el estado resultante.

La versión textual, con secuencia completa de un pago y responsabilidades por capa, está
en [`DIAGRAMA_ARQUITECTURA_G6.md`](../architecture/DIAGRAMA_ARQUITECTURA_G6.md).

---

## 5. Parte 3 · Contratos

El detalle completo, con 21 endpoints, formatos de error e idempotencia, está en
[`CONTRATO-G6.md`](../contracts/CONTRATO-G6.md); el kit original en
[`CONTRATO-PAGAYA.md`](../contracts/CONTRATO-PAGAYA.md).

### A. API propia del negocio (resumen)

| Familia | Rutas | Resumen |
| --- | --- | --- |
| Salud y catálogo | `GET /api/salud`, `GET /api/productos` | Estado (sin API Key) y 18 productos con `stock`, `reservado` y `stockBajo`. |
| Pedidos | `POST /api/pedidos`, `GET /api/pedidos/{id}`, `GET /api/pedidos`, `POST /api/pedidos/{id}/cancelar`, `GET /api/pedidos/{id}/factura` | Alta con `Idempotency-Key`, polling, listado CRM, anulación/reembolso y factura `FAC-2026-000{id}` con ITBMS 7 %. |
| Cuenta G6 | `POST /api/clientes/registro`, `POST /api/clientes/login`, `POST /api/clientes/otp/enviar`, `POST /api/clientes/otp/verificar`, `GET /api/clientes/sesion`, `POST /api/clientes/logout`, `GET /api/clientes/mis-pedidos` | Registro público con PIN PBKDF2(120000), login en dos pasos por OTP de correo y portal del cliente. |
| CRM | `GET/POST /api/admin/sesion|login|logout|datos`, `GET /api/clientes`, `POST /api/clientes`, `GET /api/clientes/{telefono}` | Cookie `g6_admin` HttpOnly; solo lectura más alta de clientes. |

Errores propios cubiertos: `400`, `401`, `403`, `404`, `405`, `409`, `413`, `422`,
`429` (con `Retry-After`) y `503`, siempre con
`{timestamp, status, error, mensaje, ruta, detalles}`.

### B. Llamadas a PagaYa

| Momento | Llamada a PagaYa | Si responde bien | Si falla |
| --- | --- | --- | --- |
| Crear pedido | `POST /api/cobros` + `Idempotency-Key: g6-{referencia}` | Guarda `cobro_id` y `venceEn`; reserva el stock | Anula el pedido, devuelve el stock y responde 422/503 traducidos |
| Consultar pedido | `GET /api/cobros/{id}` | `PAGADO` descuenta stock; `RECHAZADO`/`VENCIDO` libera la reserva; `REEMBOLSADO` devuelve unidades | 404 propio o 503 limpio; el frontend reintenta |
| Cancelar | `POST /api/cobros/{id}/anular` o `/reembolso` | Pedido anulado/reembolsado; stock devuelto | 409 si ya cambió; 503 si no responde |
| Verificar conexión | `GET /api/salud` | `/api/salud` propio con `pagaYa=OK` | `pagaYa=SIN CONEXIÓN`; pagos 503 sin caer el backend |

---

## 6. Parte 4 · Modelo de datos y backlog del MVP

### Modelo de datos (5 tablas propias)

| Tabla | Clave | Columnas clave / propósito |
| --- | --- | --- |
| `producto` | `id` | `nombre`, `marca`, `precio`, `stock`, `reservado`, `umbral_alerta`, `rating`, `categoria`, `tipo`; `CHECK (reservado <= stock)`. |
| `cliente` | `telefono` | `nombre`, `pin_hash`, `salt` (PBKDF2 120000 + 16 B), `email` opcional `UNIQUE`, `creado_en`. |
| `otp_codigo` | `id` | `telefono` FK, `canal`, `codigo_hash`, `salt`, `intentos`, `expira_en`, `usado`, `creado_en`. |
| `pedido` | `id` | `telefono`, `nombre`, `descripcion`, `referencia`, `monto`, `detalle`, `cobro_id`, `estado`, `creado_en`, `vence_en`. |
| `linea_pedido` | (`pedido_id`, `producto_id`) | `cantidad`, `precio_unitario`; FK a `pedido` (`ON DELETE CASCADE`) y a `producto`. |

El disponible es `stock - reservado`; el estado del pedido espeja el cobro. El esquema
completo, con tipos y restricciones, está en
[`MODELO_DATOS_G6.md`](../architecture/MODELO_DATOS_G6.md) y en
`apps/backend/sql/01-esquema.sql`. Scripts ejecutables: `00-crear-base.sql`,
`01-esquema.sql` y `02-inventario.sql` (18 productos).

### Backlog del MVP (15 historias, criterios Dado / Cuando / Entonces)

| Grupo | Historias | Eje / evidencia |
| --- | --- | --- |
| Cuenta y OTP (0–0c, 1) | Cabecera con «Iniciar sesión», PIN + OTP por correo/log, verificación con cookie, registro público con `{cliente, desafio}` | Cliente-servidor; `ClienteController`, `ClienteService`, `OtpService`, `OtpRepository`. |
| Catálogo y checkout (2–5) | Catálogo real con alerta de stock, pago PagaYa, reserva transaccional, doble idempotencia | Capas y concurrencia; `InventarioRepository`, `PedidoService`, `PagaYaCliente`. |
| Post-pago (6–9) | Confirmación por polling, cancelación/anulación/reembolso, portal `Mi Cuenta`, factura digital con ITBMS | Integración y repositorio; `PedidoController`, `Factura`. |
| Operación (10, 11) | CRM de solo lectura con alta de clientes y switch exprés a la PagaYa del docente | Ejes 3 y 4; `AdminController`, script `arrancar-todo.sh`. |

Detalle completo en [`BACKLOG_G6.md`](../BACKLOG_G6.md), con trazabilidad Eje 3/Eje 4.
**Siguientes pasos (fuera del MVP):** roles adicionales, notificaciones en vez de
polling, reportes de ventas y reposición automática de stock.

---

## 7. Procedimiento y capturas

1. Se encendió PagaYa local (`apps/pagaya-api` en Docker) y se verificó `/api/salud`.
2. Se ejecutaron los 8 pasos de la Parte 1 con la API Key del comercio G6 y se anotaron
   códigos y mensajes (sección 3).
3. Se dibujó el diagrama de arquitectura (sección 4) y se escribieron los contratos (sección 5).
4. Se crearon/seedearon las 5 tablas y se cargaron 18 productos.
5. Se implementó el backend en capas y se conectó el frontend Next.js al catálogo real.
6. Se validaron registro/OTP, reserva → pago → reembolso, portal, factura y CRM con
   Playwright; luego se limpiaron los datos de prueba.

**Cobro pendiente en la billetera del cliente**

![Billetera con cobro pendiente](../screenshots/g6_billetera_pendiente.png)

**Tienda esperando la aprobación (polling cada 3 s)**

![Tienda esperando pago](../screenshots/g6_tienda_esperando.png)

**Pago aprobado en la tienda**

![Pago aprobado](../screenshots/g6_tienda_pagado.png)

---

## 8. Resultados

- **Parte 1:** 8/8 pasos ejecutados con los códigos esperados; el paso 3 devolvió el mismo
  cobro (idempotencia) y los pasos 6 y 7 devolvieron 409 y 422 con los mensajes correctos.
- **Diagrama:** incluye capas, base propia, API Key en el servidor, puertos y la billetera.
- **Contratos:** 21 endpoints propios y tabla de llamadas a PagaYa con reacción ante cada
  error; errores 400/401/403/404/409/413/422/429/503 documentados.
- **Modelo y backlog:** 5 tablas con `cobro_id` y `otp_codigo`; 15 historias verificables
  en formato Dado / Cuando / Entonces, incluida la regla propia de inventario.
- **Implementación:** compila con `javac --release 8` (`./apps/backend/compilar.sh`);
  `python scripts/verificacion/verificar_g6_next_extra.py` y
  `python scripts/verificacion/verificar_admin.py` terminan con `errores: []`.
  Cuadre financiero de PagaYa: `dineroCuadra: true`.
- **Switch en vivo:** probado contra `http://127.0.0.1:8090/` con `--pagaya-key` y
  restaurado a `http://localhost:8090`; `/api/salud` confirma `pagaYa=OK`.
- **Estado final de pruebas:** `pedido` vacío, 18 productos con `reservado=0`, Ana
  (`60000001`, PIN `1234`) con B/. 600.00 listos para la demo.

## 9. Conclusiones

- La separación en capas permitió añadir registro público, OTP, portal y facturación sin
  tocar el contrato de la página ni el cliente de PagaYa; la API Key nunca salió del
  servidor.
- La reserva transaccional evita vender de más mientras el cliente paga, y devolver el
  stock en rechazo/vencimiento/anulación/reembolso mantiene el inventario cuadrado.
- La idempotencia es imprescindible: sin ella un reintento de red genera cobros duplicados.
- El switch exprés permite apuntar a la PagaYa del docente en ≈2 s sin perder datos.
- Pendiente solo para el día de la defensa: confirmar PostgreSQL vs. MariaDB y pegar la
  URL/API Key que entregue el docente (sin mostrarla en pantalla ni versionarla).
