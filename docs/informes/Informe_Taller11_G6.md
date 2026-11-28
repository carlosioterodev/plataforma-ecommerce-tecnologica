# Taller 11 y Proyecto MVP — PagaYa

## Informe del Grupo 6 · G6 TechStore

| Campo | Detalle |
| --- | --- |
| Asignatura | Programación V (PROG 309, código 28186) |
| Eje temático | 3 · Patrón cliente-servidor |
| Semana | 11 · Diseño de la arquitectura cliente-servidor · MVP en semana 12 |
| Grupo | 6 — Negocio asignado: **Tienda de tecnología** |
| Regla propia | Inventario con stock reservado mientras espera el pago, devuelto si no se completa, y alerta de stock bajo |
| Integrantes | Carlos Otero — Backend/API (responsable de este informe) · Enrique Lopez — Frontend · Aaron Perez — Frontend |
| Repositorio | `ProgV_S11_Kit_PagaYa Enrique/ProgV_S11_Kit_PagaYa` (inicializado en Git) |
| Fecha | 25 de noviembre de 2026 |

---

## 1. Objetivo

Diseñar y validar la arquitectura cliente-servidor de un negocio propio que cobra con
PagaYa: explorar la API del docente, dibujar el diagrama, escribir los dos contratos,
definir el modelo de datos y el backlog del MVP, e implementar el pago de extremo a
extremo con la regla propia del Grupo 6 (inventario con reserva de stock).

## 2. Marco teórico breve

**Patrón cliente-servidor de tres eslabones.** La página del grupo es cliente **solo**
de nuestro servidor Java; nuestro servidor es cliente de PagaYa. El navegador nunca
conoce la URL privada ni la API Key del comercio. PagaYa expone REST sobre HTTP, con
códigos 200/201/400/401/404/409/422/423/503 y un formato único de error.

**Idempotencia.** La cabecera `Idempotency-Key` permite que un reintento de la misma
operación devuelva el resultado original en vez de crear un segundo cobro.

**Estados del cobro.** `PENDIENTE → PAGADO | RECHAZADO | VENCIDO | ANULADO | REEMBOLSADO`.
Nuestro pedido guarda `cobro_id` y espeja ese estado; no copia saldos ni datos de cuentas.

**Capas del servidor.** `controller → service → integración (PagaYaCliente) → repository`,
con `PreparedStatement` para el acceso a datos y transacciones para el inventario.

**Desviación documentada.** La guía pide MariaDB/MySQL; el kit entregado trae scripts y
driver PostgreSQL, por lo que el MVP usa **PostgreSQL (Docker, puerto 5433)** con el
mismo patrón JDBC/`PreparedStatement`. Queda pendiente confirmar con el docente si
acepta el equivalente o si exige migrar a MariaDB antes de la defensa.

---

## 3. Parte 1 · Exploración de PagaYa

Practica local con PagaYa en `http://localhost:8090`, API Key del comercio G6 leída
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
recurso (`200`, mismo `id`), por lo que la tienda no duplica el cargo ni el pedido.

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

![Diagrama de arquitectura del Grupo 6](../../assets/capturas/Diagrama_Arquitectura_G6.png)

El diagrama cumple los cinco requisitos:

1. La página web habla **solo** con nuestro servidor; no hay flecha directa hacia PagaYa.
2. Capas con nombres reales: `PedidoController`, `PedidoService`, `PagaYaCliente`,
   `PedidoRepository`, `InventarioRepository`, `Peticion`, `Respuesta`, `Validador`, `Json`.
3. Base propia `tienda_g6` (`pedido`, `producto`, `linea_pedido`); la API Key está en
   `apps/backend/tienda-g6.properties`, **nunca** en el código ni en el navegador.
4. Protocolos y puertos: navegador → servidor G6 HTTP/JSON `:8081` (`:8085` en pruebas
   locales) → PagaYa HTTP/JSON `:8080` (`:8090` local) con cabecera `X-Api-Key`.
5. La app **Billetera** (`:8080/billetera`) es el canal por el que el cliente aprueba o
   rechaza el cobro; la tienda solo consulta el estado resultante.

---

## 5. Parte 3 · Contratos

El detalle completo, con formatos de error e idempotencia, está en
[`CONTRATO-G6.md`](../contratos/CONTRATO-G6.md). Resumen:

### A. API propia del negocio

| Método | Ruta | Datos que recibe | Respuesta de éxito | Errores propios |
| --- | --- | --- | --- | --- |
| POST | `/api/clientes` | `nombre, telefono, pin` | 201, cliente registrado con PIN hasheado (PBKDF2 + sal) | 400 formato · 409 teléfono repetido · 503 |
| POST | `/api/clientes/login` | `telefono, pin` | 200, cliente sin credenciales | 400 · 401 |
| GET | `/api/productos` | — | 200, catálogo con `stock` disponible, `reservado` y `stockBajo` | 503 |
| POST | `/api/pedidos` | `telefono, nombre, descripcion, referencia, monto, items[{id,cantidad}]` | 201, pedido `PENDIENTE` con `cobroPagaYa` | 400 datos · 422 stock/formatos/tope · 503 PagaYa |
| GET | `/api/pedidos/{id}` | — | 200, pedido; si espera pago consulta PagaYa | 404 · 503 |
| POST | `/api/pedidos/{id}/cancelar` | — | 200, `ANULADO` o `REEMBOLSADO`, stock devuelto | 404 · 409 · 503 |

### B. Llamadas a PagaYa

| Momento | Llamada a PagaYa | Si responde bien | Si falla |
| --- | --- | --- | --- |
| Crear pedido | `POST /api/cobros` + `Idempotency-Key: g6-{referencia}` | Guarda `cobro_id` y `venceEn`; reserva el stock | Anula el pedido, devuelve el stock y responde 422/503 traducidos |
| Consultar pedido | `GET /api/cobros/{id}` | `PAGADO` descuenta stock; `RECHAZADO`/`VENCIDO` libera la reserva | Muestra el pedido como está y vuelve a preguntar |
| Cancelar | `POST /api/cobros/{id}/anular` o `/reembolso` | Pedido anulado/reembolsado; stock devuelto | 409 si ya cambió; 503 si no responde |

---

## 6. Parte 4 · Modelo de datos y backlog del MVP

### Modelo de datos (4 tablas propias)

```sql
CREATE TABLE pedido (
    id           BIGSERIAL PRIMARY KEY,
    telefono     CHAR(8)       NOT NULL,
    nombre       VARCHAR(80)   NOT NULL,
    descripcion  VARCHAR(120)  NOT NULL,
    referencia   VARCHAR(40)   NOT NULL UNIQUE,
    monto        NUMERIC(10,2) NOT NULL,
    detalle      VARCHAR(500),
    estado       VARCHAR(16)   NOT NULL,   -- PENDIENTE|PAGADO|RECHAZADO|ANULADO|VENCIDO|REEMBOLSADO
    cobro_id     BIGINT        NULL,       -- id del cobro en PagaYa
    vence_en     VARCHAR(40),
    creado_en    TIMESTAMP     NOT NULL DEFAULT now()
);

CREATE TABLE producto (
    id            BIGSERIAL PRIMARY KEY,
    nombre        VARCHAR(80)   NOT NULL,
    marca         VARCHAR(40)   NOT NULL,
    precio        NUMERIC(10,2) NOT NULL CHECK (precio > 0),
    stock         INT           NOT NULL DEFAULT 0 CHECK (stock >= 0),
    reservado     INT           NOT NULL DEFAULT 0 CHECK (reservado >= 0),
    umbral_alerta INT           NOT NULL DEFAULT 3,
    rating        NUMERIC(2,1)  NOT NULL DEFAULT 4.5,
    categoria     VARCHAR(30)   NOT NULL,
    tipo          VARCHAR(20)   NOT NULL,
    CHECK (reservado <= stock)
);

CREATE TABLE linea_pedido (
    pedido_id       BIGINT        NOT NULL REFERENCES pedido(id) ON DELETE CASCADE,
    producto_id     BIGINT        NOT NULL REFERENCES producto(id),
    cantidad        INT           NOT NULL CHECK (cantidad > 0),
    precio_unitario NUMERIC(10,2) NOT NULL CHECK (precio_unitario > 0),
    PRIMARY KEY (pedido_id, producto_id)
);

CREATE TABLE cliente (
    telefono   VARCHAR(8) PRIMARY KEY,   -- mismo número que la billetera PagaYa
    nombre     VARCHAR(80) NOT NULL,
    pin_hash   VARCHAR(64) NOT NULL,     -- PBKDF2, 32 bytes en hexadecimal
    salt       VARCHAR(32) NOT NULL,     -- sal aleatoria de 16 bytes
    creado_en  TIMESTAMP NOT NULL DEFAULT now()
);
```

En MariaDB/MySQL sería `BIGINT AUTO_INCREMENT`, `DECIMAL(10,2)` y `DATETIME`; la lógica
y los `PreparedStatement` son idénticos. Scripts ejecutables:
`apps/backend/sql/01-esquema.sql` y `apps/backend/sql/02-inventario.sql` (18 productos).

### Backlog del MVP (6 historias)

| # | Historia de usuario | Criterio de aceptación | Endpoints |
| --- | --- | --- | --- |
| 0 | Como cliente quiero crear o usar mi cuenta desde la cabecera para comprar. | Dado el botón «Crear cuenta / Iniciar sesión» siempre visible en la cabecera, cuando registro mis datos o entro con teléfono y PIN, entonces el servidor guarda el hash PBKDF2 con sal y el checkout se autocompleta; sin cuenta activa no se puede pagar. | `POST /api/clientes` · `POST /api/clientes/login` |
| 1 | Como cliente quiero ver el catálogo con precio, disponibilidad y alerta de stock bajo para decidir qué comprar. | Dado el catálogo cargado, cuando abro la tienda, entonces veo 18 productos con su stock real y `⚠️ stock bajo` si quedan ≤ 3. | `GET /api/productos` |
| 2 | Como cliente quiero pagar mi carrito con PagaYa para no usar efectivo. | Dado un carrito disponible y una cuenta activa en la tienda, cuando pulso «Pagar con PagaYa», entonces el servidor calcula el total y la billetera muestra el cobro; sin cuenta veo un aviso y se abre el modal, y si el teléfono no existe en PagaYa el servidor responde 422. | `POST /api/pedidos` → `POST /api/cobros` |
| 3 | Como cliente quiero que aparten mi producto mientras pago para que otro no se lo lleve. | Dado un pedido `PENDIENTE`, cuando se crea el cobro, entonces `reservado` aumenta y un pedido que exceda lo disponible recibe 422. | `POST /api/pedidos` |
| 4 | Como cliente quiero recibir la confirmación del pago para saber que mi pedido está listo. | Dado un cobro aprobado, cuando la página consulta, entonces el estado es `PAGADO` y se descuenta el stock; si rechaza o vence, la reserva se libera. | `GET /api/pedidos/{id}` → `GET /api/cobros/{id}` |
| 5 | Como cliente quiero cancelar y recuperar mi dinero para no pagar algo que no quiero. | Dado un pedido pagado, cuando cancelo, entonces PagaYa reembolsa y el stock vuelve; si estaba pendiente solo se anula. | `POST /api/pedidos/{id}/cancelar` → `/anular` o `/reembolso` |

Detalle completo en [`BACKLOG_G6.md`](../BACKLOG_G6.md).
**Siguientes pasos (fuera del MVP):** roles sobre el registro ya implementado,
notificaciones en vez de polling, reportes de ventas, reposición automática de stock.

---

## 7. Procedimiento y capturas

1. Se encendió PagaYa local (`apps/pagaya-api` en Docker) y se verificó `/api/salud`.
2. Se ejecutaron los 8 pasos de la Parte 1 con la API Key del comercio G6 y se anotaron
   códigos y mensajes (sección 3).
3. Se dibujó el diagrama de arquitectura (sección 4) y se escribieron los contratos (sección 5).
4. Se crearon las 3 tablas y se sembraron 18 productos.
5. Se implementó el backend en capas y se conectó el frontend al catálogo real.
6. Se validaron reserva → pago → reembolso y la alerta de stock bajo con pruebas
   automatizadas; luego se limpiaron los datos de prueba.

**Cobro pendiente en la billetera del cliente**

![Billetera con cobro pendiente](../../assets/capturas/g6_billetera_pendiente.png)

**Tienda esperando la aprobación (polling cada 3 s)**

![Tienda esperando pago](../../assets/capturas/g6_tienda_esperando.png)

**Pago aprobado en la tienda**

![Pago aprobado](../../assets/capturas/g6_tienda_pagado.png)

---

## 8. Resultados

- **Parte 1:** 8/8 pasos ejecutados con los códigos esperados; el paso 3 devolvió el mismo
  cobro (idempotencia) y los pasos 6 y 7 devolvieron 409 y 422 con los mensajes correctos.
- **Diagrama:** incluye capas, base propia, API Key en el servidor, puertos y la billetera.
- **Contratos:** API propia (6 rutas) y tabla de llamadas a PagaYa con manejo de errores.
- **Modelo y backlog:** 3 tablas con `cobro_id`, 5 historias verificables, incluida la
  regla propia de inventario.
- **Implementación:** compila con `javac --release 8`; pruebas de inventario
  (`test_inventario.py`) y E2E en navegador real (`test_g6_e2e.py`) pasaron
  («E2E COMPLETO OK»). Cuadre financiero de PagaYa: `dineroCuadra: true`.
- **Estado final de pruebas:** `pedido` vacío, 18 productos con `reservado=0`, Ana
  (`60000001`) con B/. 600.00 listos para la demo.

## 9. Conclusiones

- La separación en capas permitió cambiar el inventario sin tocar el contrato de la página
  ni la integración de pagos; la API Key nunca salió del servidor.
- La reserva transaccional evita vender de más mientras el cliente paga, y devolver el
  stock en rechazo/vencimiento/anulación/reembolso mantiene el inventario cuadrado.
- La idempotencia es imprescindible: sin ella un reintento de red genera cobros duplicados.
- Queda pendiente: (a) confirmar con el docente PostgreSQL vs. MariaDB, (b) rellenar los
  nombres de los integrantes, (c) configurar URL/API Key de la PagaYa del docente el día
  de la defensa y (d) validar el diseño en la sesión de 5 minutos.
