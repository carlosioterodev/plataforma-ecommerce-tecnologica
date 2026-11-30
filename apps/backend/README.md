# G6 Backend · Servidor del comercio (Grupo 6 · Tienda de Tecnología)

Backend Java del grupo 6 para el proyecto de Programación V (UNACHI).
Integra el pago con **PagaYa** (billetera simulada del docente) siguiendo el
patrón cliente-servidor y el contrato [`CONTRATO-PAGAYA.md`](../../docs/contracts/CONTRATO-PAGAYA.md).

```
[Página web G6] --HTTP--> [Este servidor :8081] --HTTP + X-Api-Key--> [PagaYa :8080]
web/index.html            esta aplicación (Java)        pagaya-api.jar del docente
```

La página web **nunca** habla con PagaYa: solo con este servidor. La API Key
vive únicamente en `tienda-g6.properties`.

## Estructura (capas del kit del docente)

```
apps/backend/
├── src/pa/ac/unachi/g6/
│   ├── TiendaG6.java              Servidor HTTP 8081 + página web estática
│   ├── controller/PedidoController   Rutas API propias (contrato del frontend)
│   ├── controller/ClienteController  Registro e ingreso de clientes de la tienda
│   ├── controller/AdminController    CRM de solo lectura (/api/admin)
│   ├── http/ManejadorBase.java       CORS, cabeceras, límite por IP (429)
│   ├── http/AdminSesion.java         Sesiones opacas del CRM (cookie HttpOnly)
│   ├── http/SesionCliente.java       Sesiones opacas del cliente tras el OTP
│   ├── service/PedidoService         Reglas propias (stock) + coordinación del pago
│   ├── service/ClienteService        PIN PBKDF2 (120000 iteraciones) + sal
│   ├── service/OtpService            Login en dos pasos: PIN + código OTP
│   ├── util/Pbkdf2.java              Hash compartido (clientes y admin.pin)
│   ├── util/EnviadorCorreoSmtp.java  SMTP puro (STARTTLS/465) para el OTP
│   ├── util/IdempotenciaPedidos.java Caché TTL de Idempotency-Key del checkout
│   ├── integracion/PagaYaCliente     ÚNICA clase que habla con PagaYa
│   ├── repository/PedidoRepository   JDBC sobre PostgreSQL (pedido + líneas + stock)
│   ├── repository/InventarioRepository  Catálogo, validación de stock y alertas
│   ├── repository/ClienteRepository  JDBC de la tabla cliente
│   ├── repository/OtpRepository      JDBC de otp_codigo (solo hash + sal)
│   ├── model/Pedido.java             Estado espeja el cobro de PagaYa
│   ├── model/ItemPedido.java         Línea del carrito con precio del servidor
│   ├── model/Cliente.java            Cliente sin credenciales en su vista pública
│   ├── model/OtpCodigo.java          Código de un solo uso (hash, sal, expira)
│   ├── http/ · exception/ · util/    Base HTTP, errores y JSON (del kit)
├── web/                        Copia del frontend con DEMO_SIN_BACKEND = false
├── sql/                        00-crear-base.sql · 01-esquema.sql · 02-inventario.sql
├── lib/                        postgresql-42.7.14.jar (driver JDBC)
├── tienda-g6.properties        Puerto, PagaYa, API Key, PIN admin, SMTP y base de datos
├── compilar.sh · iniciar.sh
```

## 1. Preparar la base de datos (una sola vez)

El PostgreSQL del Docker escucha en `localhost:5433` (usuario `pagaya`,
clave `pagaya2026`). Con DBeaver o psql:

```bash
psql -h localhost -p 5433 -U pagaya -d pagaya -f sql/00-crear-base.sql
psql -h localhost -p 5433 -U pagaya -d tienda_g6 -f sql/01-esquema.sql
psql -h localhost -p 5433 -U pagaya -d tienda_g6 -f sql/02-inventario.sql
```

`02-inventario.sql` siembra los 18 productos con su stock y es idempotente
(`ON CONFLICT DO NOTHING`). Si ya tenías la base anterior, basta con ejecutar
`01-esquema.sql` y `02-inventario.sql`: crean las tablas nuevas sin borrar pedidos.

## 2. Compilar y encender

```bash
./compilar.sh     # genera tienda-g6.jar (requiere el driver en lib/)
./iniciar.sh      # java -jar tienda-g6.jar (lee tienda-g6.properties)
```

## 3. Probar el flujo completo

1. Enciende PagaYa (Docker): `cd infra && docker compose up -d` → API en `:8090`, billetera en `http://localhost:8090/billetera`.
2. Enciende este backend → web de la tienda en `http://localhost:8081`.
3. Compra en la tienda, escribe `60000001` (PIN `1234` en la billetera) y paga.
4. El backend crea el cobro (`POST /api/cobros` con `Idempotency-Key: g6-{referencia}`),
   el frontend consulta `GET /api/pedidos/{id}` cada 3 s y el modal pasa a **PAGADO**.

## API propia (contrato con el frontend)

| Método | Ruta | Qué hace | Éxito | Errores |
| --- | --- | --- | --- | --- |
| GET | `/api/salud` | Estado, URL configurada de PagaYa (`pagayaUrl`), si hay clave (`apiKeyConfigurada`, nunca la clave) y conexión | 200 | — |
| POST | `/api/clientes/registro` | Alta **pública** `{nombre, telefono, email, pin}`; guarda el cliente con PBKDF2 y devuelve `{cliente, desafio}` con el OTP ya disparado | 201 | 400, 405, 409, 429 (5/min por IP), 503 |
| GET | `/api/productos` | Catálogo real con `stock` disponible, `reservado` y `stockBajo` | 200 lista | 503 |
| POST | `/api/pedidos` | Crear pedido + cobro `{telefono, nombre, descripcion, referencia, monto, detalle, items:[{id,cantidad}]}`; cabecera opcional `Idempotency-Key` | 201 `{id, estado:"PENDIENTE"}` | 400, 409, 413, 422, 429, 503 |
| GET | `/api/pedidos/{id}` | Consultar pedido (verifica el pago en PagaYa) | 200 `{id, estado, monto}` | 404, 429, 503 |
| GET | `/api/pedidos/{id}/factura` | Factura digital: admin o cliente dueño; comercio, cliente, líneas, ITBMS 7%, total y pago PagaYa | 200 `{numero:"FAC-2026-0009", ...}` | 401, 403, 404, 405, 429, 503 |
| GET | `/api/pedidos` | Últimos 100 pedidos (CRM; requiere cookie `g6_admin`) | 200 | 401, 429, 503 |
| POST | `/api/pedidos/{id}/cancelar` | Admin: anula pendientes o reembolsa pagados. Cliente con cookie `g6_cliente_sesion` o `{telefono, pin}`: solo anula SU pedido `PENDIENTE` | 200 | 400, 401, 403, 404, 409, 429, 503 |
| POST | `/api/clientes/otp/enviar` | Valida el PIN y emite un código OTP de 6 dígitos (5 min) por correo o consola | 200 `{telefono, canal, entregadoPor, expiraEn, dev}` | 400, 401, 429, 503 |
| POST | `/api/clientes/otp/verificar` | Verifica el código y fija la cookie `g6_cliente_sesion` (30 min) | 200 cliente + `Set-Cookie` | 400, 401, 429, 503 |
| GET | `/api/clientes/sesion` · POST `/api/clientes/logout` | Consulta y cierra la sesión del cliente | 200 | 429 |
| GET | `/api/clientes/mis-pedidos` | Historial del cliente autenticado: solo su teléfono, con líneas, total, cobro PagaYa y factura derivada | 200 `{telefono, pedidos}` | 401, 405, 429, 503 |

El historial (`GET /api/clientes/mis-pedidos`) obtiene el teléfono solo de la
cookie `g6_cliente_sesion`: ni `?telefono=` ni el cuerpo pueden cambiar el filtro.
Cada pedido lleva `items` (nombre, marca, cantidad, precio y subtotal guardados),
`subtotal`, `total`, `cobroPagaYa`, `estado` y `factura` con metadata derivada del
pedido (`numero`, `fecha`, `estado`, `emitida`, `referencia`, `total`, `moneda`).
No hay tabla de facturas: `emitida` es `true` solo en pedidos `PAGADO`. Los cobros
`PENDIENTE` se sincronizan con PagaYa; si no responde, la ruta devuelve `503` limpio.

`GET /api/pedidos/{id}/factura` genera una factura digital `FAC-2026-000{id}` con
el comercio panameño, el cliente (nombre, teléfono y correo), las líneas y el
pago PagaYa. Requiere `g6_admin` o `g6_cliente_sesion` del dueño: `401` sin sesión
válida y `403` si el cliente intenta ver la factura ajena. El importe cobrado se
trata como ITBMS-incluido, por lo que la base es `monto / 1.07` y el ITBMS es la
diferencia; `granTotal` coincide con lo cobrado. No se emite un comprobante fiscal
oficial ni se inventa RUC o dirección.

### CRM (consulta + alta de clientes)

| Método | Ruta | Qué hace | Éxito | Errores |
| --- | --- | --- | --- | --- |
| GET | `/api/admin/sesion` | ¿Hay sesión de administrador? | 200 `{autenticado}` | — |
| POST | `/api/admin/login` | Compara `{pin}` con `admin.pin` | 200 + cookie `g6_admin` HttpOnly | 401, 503 |
| POST | `/api/admin/logout` | Invalida la sesión | 200 + cookie expirada | — |
| GET | `/api/admin/datos` | `{resumen, pedidos, clientes, productos}` | 200 | 401 |

`POST /api/clientes`, `GET /api/clientes` y `GET /api/clientes/{telefono}` requieren
la cookie; también siguen públicos el login de clientes, el registro
`/api/clientes/registro`, el polling de pedidos y el catálogo. El alta de prueba
de `scripts/arrancar-todo.sh reset` se hace por SQL. El PIN se compara solo en el
servidor y nunca se guarda en el navegador. El modal de la tienda uses las
pestañas «Iniciar sesión» y «Crear cuenta»: en registro envía los cuatro campos
una sola vez y continúa con el código OTP hasta «Mi Cuenta».

Los orígenes CORS se configuran en `cors.origenes` (separados por coma). Si no se
define, se permite `http://localhost:8085` y el mismo origen de cada petición;
`/api/*` siempre envía cabeceras de seguridad y `Cache-Control: no-store`. El
cuerpo se limita a 64 KB (413) y el JSON a 20 niveles (400).

Límite por IP (ventana deslizante de 60 s, usa `X-Forwarded-For` si hay proxy):
5 peticiones/min en `*/login` y `*/otp/*`, 5/min en `/api/clientes/registro`
(cupo propio) y 60/min en el resto; al excederlo se responde `429` con
`Retry-After`. `admin.pin` acepta texto plano o un hash
`pbkdf2$120000$salt$hash` generado con
`java -cp tienda-g6.jar pa.ac.unachi.g6.util.Pbkdf2`.

El login de clientes es en dos pasos: PIN + OTP. `otp.dev=true` (modo local del
script de arranque) devuelve el código en la respuesta; en entrega debe ser
`false`. Con `smtp.habilitado=true` y un cliente con correo, `EnviadorCorreoSmtp`
envía el código por STARTTLS (587) o TLS implícito (465) con AUTH PLAIN/LOGIN;
sin SMTP, sin correo o si falla el envío, el código se imprime en la consola del
servidor (`[OTP]`) para no bloquear la demo. La respuesta incluye
`entregadoPor: "email" | "log"`. `otp_codigo` guarda solo su hash PBKDF2.
La plantilla `tienda-g6.properties.example` documenta `smtp.host`, `smtp.puerto`,
`smtp.usuario`, `smtp.clave` y `smtp.remitente`; los valores reales van en el
properties ignorado por Git. El correo de cada cliente se registra desde el CRM
`/admin/` o con `POST /api/clientes` (campo opcional `email`); en el alta pública
`/api/clientes/registro` el correo es obligatorio porque es el destino del código.
Para la demo sin Gmail, dejar `smtp.habilitado=false` y `otp.dev=true`: el código
aparece en el modal y en `~/.cache/g6-run/g6-backend.log`.

El formato único de error es el mismo del contrato de PagaYa
(`{timestamp, status, error, mensaje, ruta, detalles}`).

## Regla propia del negocio: inventario con stock reservado

Es la funcionalidad que distingue al Grupo 6. El cliente envía
`items:[{id,cantidad}]`; el **servidor** valida contra la tabla `producto`,
toma el precio de su base (ignora el `monto` del navegador) y aparta las
unidades en la misma transacción en que crea el pedido:

```
disponible = stock - reservado

PENDIENTE  -> reservado += cantidad        (el cobro está en la billetera)
PAGADO     -> stock -= cantidad; reservado -= cantidad
RECHAZADO / VENCIDO / ANULADO -> reservado -= cantidad  (se devuelve al local)
REEMBOLSADO -> stock += cantidad           (el cliente recuperó su dinero)
```

`stockBajo` se calcula como `disponible <= umbral_alerta` (por defecto 3) y
llega en `GET /api/productos`; la tarjeta del producto muestra `⚠️ stock bajo`.
Los cambios de estado y el ajuste de stock ocurren juntos en `PedidoRepository`
con `SELECT ... FOR UPDATE`, así que no se vende de más ni se descuenta dos veces.

## Cambiar al servidor del docente (día de la entrega)

En `tienda-g6.properties` cambian la URL y la clave canónica:

```properties
pagaya.url=http://IP-DEL-DOCENTE:8080/
pagaya.api_key=<la clave que asigne el docente>
```

La barra final es opcional: `PagaYaCliente` la quita antes de concatenar rutas.
`pagaya.apiKey` sigue aceptándose como alias para no romper un properties ya
desplegado. Los tiempos son estrictos (5 s de conexión, 10 s de lectura) y un
servidor inalcanzable produce `503 Service Unavailable` con el formato único
`{timestamp, status, error, mensaje, ruta, detalles}`; el mensaje no incluye la
API Key ni el error crudo de red.

### Switch exprés durante la presentación

```bash
./scripts/arrancar-todo.sh --pagaya-url https://SERVIDOR:8443/
./scripts/arrancar-todo.sh --pagaya-url https://SERVIDOR:8443/ --pagaya-key <KEY>
```

Reescribe `pagaya.url` y, si se da `--pagaya-key`, la API Key (canónica y alias);
conserva PIN/puerto/base de datos y reinicia únicamente el backend Java (~2 s si
el jar está al día). No levanta Docker, no borra la BD ni reconstruye el frontend.
Antes de conmutar comprueba `/api/salud` de PagaYa y después valida que
`http://localhost:8085/api/salud` informe la URL pedida con `pagaYa=OK`.
Para volver al kit local:

```bash
./scripts/arrancar-todo.sh --pagaya-url http://localhost:8090
```

Si PagaYa no responde, `/api/salud` sigue respondiendo `200` con
`pagaYa=SIN CONEXIÓN`; las operaciones que necesitan pago (crear, consultar o
cancelar) devuelven `503` limpio y el stock no queda inconsistente.

## Estados del pedido (espejan el cobro de PagaYa)

```
PENDIENTE ──cliente aprueba──> PAGADO ──comercio reembolsa──> REEMBOLSADO
    ├── cliente rechaza ──> RECHAZADO
    ├── comercio anula  ──> ANULADO
    └── pasan 10 min    ──> VENCIDO
```
