# G6 Backend · Programación V (PROG 309)

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Servidor Java 8 puro del comercio G6. Integra la API externa **PagaYa** siguiendo
el patrón cliente-servidor (Eje 3) y una arquitectura por capas (Eje 4).

| Integrante | Rol en el proyecto |
| --- | --- |
| Carlos Otero | Backend/API, base de datos e integración con PagaYa |
| Enrique Lopez | Frontend (catálogo, carrito, cuenta y modal de pago) |
| Aaron Perez | Frontend (catálogo, carrito, cuenta y modal de pago) |

> Si falta algún integrante, completar esta tabla antes de la defensa.

## Cliente-servidor de tres eslabones

```
[Next.js Static Storefront]  --HTTP/JSON /api/*-->  [Pure Java 8 Backend]
 catálogo · carrito · cuenta                          controller → service
 portal Mi Cuenta · CRM /admin/                       → integracion → repository
        │                                                    │
        │ NUNCA llama a PagaYa                               │ JDBC + HTTP X-Api-Key
        ▼                                                    ▼
   navegador del cliente                    [PostgreSQL tienda_g6] + [PagaYa externa]
```

- El **navegador nunca se comunica directamente con PagaYa**. Solo el backend
  conoce `pagaya.url` y la API Key; esta última vive exclusivamente en
  `tienda-g6.properties` (ignorado por Git), con plantilla sin secretos en
  `tienda-g6.properties.example`.
- `GET /api/salud` publica `pagayaUrl` y `apiKeyConfigurada` (booleano), nunca
  el valor de la clave. `PagaYaCliente` normaliza barras finales, envía
  `X-Api-Key` y usa 5 s de conexión / 10 s de lectura.
- PagaYa ejecuta en `:8080` en entrega y `:8090` en local; el backend sirve en
  `:8081` en entrega y `:8085` en local. El export estático de Next.js se sirve
  desde `web/`; no hay servidor Node en producción.

## Capas y clases reales

```
apps/backend/
├── src/pa/ac/unachi/g6/
│   ├── TiendaG6.java                  Servidor HTTP + archivos estáticos
│   ├── controller/PedidoController    /api/salud, /api/productos, /api/pedidos, /api/clientes/mis-pedidos
│   ├── controller/ClienteController    /api/clientes/registro, login, OTP, sesión, logout
│   ├── controller/AdminController      CRM de solo lectura (/api/admin)
│   ├── http/ManejadorBase.java         CORS, cabeceras, 429 + Retry-After, errores JSON
│   ├── http/Peticion · Respuesta · Validador
│   ├── http/AdminSesion · SesionCliente  Cookies opacas HttpOnly
│   ├── service/PedidoService           Stock reservado, pagos, cancelación e historial
│   ├── service/ClienteService          PBKDF2(120000) + sal, registro público y admin
│   ├── service/OtpService              OTP de 6 dígitos, hash y entrega email/log
│   ├── util/Json · Pbkdf2 · EnviadorCorreoSmtp · IdempotenciaPedidos
│   ├── integracion/PagaYaCliente        ÚNICA clase que habla con PagaYa
│   ├── repository/PedidoRepository      pedido + línea_pedido + transacciones
│   ├── repository/InventarioRepository  producto, reservas y alertas
│   ├── repository/ClienteRepository     cliente
│   ├── repository/OtpRepository         otp_codigo (solo hash + sal)
│   ├── model/Pedido · ItemPedido · Cliente · OtpCodigo · Factura
│   └── exception/                       ApiException y subclasses (formato único)
├── web/                        Export Next.js servido por Java
├── sql/                        00-crear-base.sql · 01-esquema.sql · 02-inventario.sql
├── lib/                        postgresql-42.7.14.jar (driver JDBC)
├── tienda-g6.properties        Configuración real (IGNORADA por Git)
├── tienda-g6.properties.example
├── compilar.sh · iniciar.sh
```

Contratos: [API propia](../../docs/contracts/CONTRATO-G6.md) ·
[PagaYa](../../docs/contracts/CONTRATO-PAGAYA.md) ·
[Modelo de datos](../../docs/architecture/MODELO_DATOS_G6.md) ·
[Capas y diagrama](../../docs/architecture/DIAGRAMA_ARQUITECTURA_G6.md).

## 1. Preparar la base de datos (una sola vez)

PostgreSQL del Docker escucha en `localhost:5433` (usuario `pagaya`). Desde la
raíz del repositorio:

```bash
docker exec -i pagaya-db psql -U pagaya -d pagaya -f - < apps/backend/sql/00-crear-base.sql
docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < apps/backend/sql/01-esquema.sql
docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < apps/backend/sql/02-inventario.sql
```

Los scripts usan `IF NOT EXISTS` / `ON CONFLICT DO NOTHING`: se pueden repetir
sin borrar pedidos. Crean `producto`, `cliente` (con `email`), `pedido`,
`linea_pedido` y `otp_codigo`, y siembran 18 productos.

## 2. Configurar y compilar con JDK 8

```bash
cp apps/backend/tienda-g6.properties.example apps/backend/tienda-g6.properties
# rellenar puerto, pagaya.url, pagaya.api_key, admin.pin, db.*, smtp.* y otp.dev
./apps/backend/compilar.sh          # genera apps/backend/tienda-g6.jar
```

Si se quiere hacer todo desde cero en local (incluido Docker y el frontend):

```bash
./scripts/arrancar-todo.sh
```

El script compila el export Next.js, lo copia a `web/`, compila el jar si hay
fuentes más nuevas y reinicia el backend; no ejecuta Node en producción.

## 3. Probar el flujo completo

1. PagaYa local: API en `:8090`, billetera en `http://localhost:8090/billetera`.
2. Tienda en `http://localhost:8085/`; CRM en `/admin/`.
3. En la cabecera, **CUENTA G6** ofrece *Iniciar sesión* (por defecto) y
   *Crear cuenta* (nombre, teléfono, correo y PIN con botón de mostrar/ocultar).
   El registro público dispara el OTP y pasa al paso 2; al verificarlo entra en
   **Mi Cuenta**. Cuenta de prueba: `60000001` / PIN `1234`.
4. Pagar con PagaYa: el backend envía `POST /api/cobros` con
   `Idempotency-Key: g6-{referencia}`; la página consulta
   `GET /api/pedidos/{id}` cada 3 s y el modal muestra **PAGADO**.

## API propia (contrato con el frontend)

| Método | Ruta | Qué hace | Éxito | Errores |
| --- | --- | --- | --- | --- |
| GET | `/api/salud` | Estado, `pagayaUrl`, `apiKeyConfigurada` (sin clave) y conexión | 200 | — |
| GET | `/api/productos` | Catálogo real con `stock` disponible, `reservado` y `stockBajo` | 200 lista | 503 |
| POST | `/api/clientes/registro` | Alta pública `{nombre, telefono, email, pin}`; guarda con PBKDF2 y devuelve `{cliente, desafio}` con el OTP disparado | 201 | 400, 405, 409, 429, 503 |
| POST | `/api/clientes/login` | `{telefono, pin}`; compatibilidad sin cookie | 200 | 400, 401, 429 |
| POST | `/api/clientes/otp/enviar` | Valida PIN y emite OTP de 6 dígitos (5 min) por correo o log | 200 `{telefono, canal, entregadoPor, expiraEn, dev}` | 400, 401, 429, 503 |
| POST | `/api/clientes/otp/verificar` | Verifica el código y fija `g6_cliente_sesion` (30 min) | 200 cliente + `Set-Cookie` | 400, 401, 429, 503 |
| GET | `/api/clientes/sesion` · POST `/api/clientes/logout` | Consulta y cierra la sesión del cliente | 200 | 429 |
| GET | `/api/clientes/mis-pedidos` | Historial del cliente: solo su teléfono, con líneas, total, cobro y factura | 200 `{telefono, pedidos}` | 401, 405, 429, 503 |
| POST | `/api/pedidos` | Crear pedido + cobro `{telefono, nombre, descripcion, referencia, monto, detalle, items:[{id,cantidad}]}`; cabecera `Idempotency-Key` opcional | 201 `{id, estado:"PENDIENTE"}` | 400, 409, 413, 422, 429, 503 |
| GET | `/api/pedidos/{id}` | Consultar pedido (sincroniza el cobro con PagaYa) | 200 `{id, estado, monto}` | 404, 429, 503 |
| GET | `/api/pedidos/{id}/factura` | Factura digital: admin o cliente dueño; ITBMS 7 % y pago PagaYa | 200 `{numero:"FAC-2026-0009", ...}` | 401, 403, 404, 405, 429, 503 |
| POST | `/api/pedidos/{id}/cancelar` | Admin: anula o reembolsa. Cliente: solo anula SU pedido `PENDIENTE` | 200 | 400, 401, 403, 404, 409, 429, 503 |
| GET | `/api/pedidos` | Últimos 100 pedidos (CRM; cookie `g6_admin`) | 200 | 401, 429, 503 |

### CRM (consulta + alta de clientes)

| Método | Ruta | Qué hace | Éxito | Errores |
| --- | --- | --- | --- | --- |
| GET | `/api/admin/sesion` | ¿Hay sesión de administrador? | 200 `{autenticado}` | — |
| POST | `/api/admin/login` | Compara `{pin}` con `admin.pin` (texto o hash `pbkdf2$120000$...`) | 200 + cookie `g6_admin` HttpOnly | 401, 429, 503 |
| POST | `/api/admin/logout` | Invalida la sesión | 200 + cookie expirada | — |
| GET | `/api/admin/datos` | `{resumen, pedidos, clientes, productos}` | 200 | 401 |
| POST | `/api/clientes` | Alta administrativa con cookie `g6_admin`, `{nombre, telefono, pin, email?}` | 201 + `Location` | 400, 401, 409, 429, 503 |
| GET | `/api/clientes` · GET `/api/clientes/{telefono}` | Consulta CRM con cookie `g6_admin` | 200 | 401, 404, 429, 503 |

`POST /api/clientes`, `GET /api/clientes` y `GET /api/clientes/{telefono}`
requieren la cookie; siguen públicos el login, el registro, el polling de
pedidos y el catálogo. El PIN nunca se guarda en el navegador. El alta de prueba
de `scripts/arrancar-todo.sh reset` se hace directamente por SQL.

CORS se configura en `cors.origenes` (por defecto, mismo origen y
`http://localhost:8085`). Toda respuesta `/api/*` lleva cabeceras de seguridad y
`Cache-Control: no-store`; cuerpo máximo 64 KB (413) y JSON hasta 20 niveles
(400). Límite por IP: 5/min en `*/login` y `*/otp/*`, 5/min propios en
`/api/clientes/registro` y 60/min en el resto (429 + `Retry-After`).

El login de clientes es 2FA en dos pasos: PIN + OTP. `otp.dev=true` (modo local)
devuelve el código en la respuesta; en entrega debe ser `false`. Con
`smtp.habilitado=true`, `EnviadorCorreoSmtp` lo envía por STARTTLS (587) o TLS
implícito (465); sin SMTP o si falla, se imprime en el log (`[OTP]`) y la
respuesta dice `entregadoPor: "log"`. En la tabla `otp_codigo` solo se guarda su
hash PBKDF2 con sal; se permite un máximo de 5 intentos. Para la demo sin Gmail:
`otp.dev=true` + `smtp.habilitado=false`, código en el modal y en
`~/.cache/g6-run/g6-backend.log`.

El formato único de error es el de PagaYa:
`{timestamp, status, error, mensaje, ruta, detalles}`.

## Regla propia: inventario con stock reservado

El servidor valida `items:[{id,cantidad}]` contra `producto` y toma el precio de
su base (ignora el `monto` del navegador). Aparta las unidades en la misma
transacción en que crea el pedido:

```
disponible = stock - reservado

PENDIENTE  -> reservado += cantidad        (el cobro está en la billetera)
PAGADO     -> stock -= cantidad; reservado -= cantidad
RECHAZADO / VENCIDO / ANULADO -> reservado -= cantidad  (devuelto al local)
REEMBOLSADO -> stock += cantidad           (el cliente recuperó su dinero)
```

`stockBajo` es `disponible <= umbral_alerta` (3 por defecto) y llega en
`GET /api/productos`. `PedidoRepository` usa `SELECT ... FOR UPDATE`, por lo que
no se vende de más ni se descuenta dos veces. Si falla la creación del cobro, el
pedido se marca `ANULADO` y la reserva se libera.

## Factura digital y portal del cliente

`GET /api/pedidos/{id}/factura` genera `FAC-2026-000{id}` con comercio panameño
(G6 TechStore, PAB), cliente, líneas, `subtotal`, `impuestos.itbms`, `granTotal`
y `pago.metodo=PagaYa`. Requiere `g6_admin` o `g6_cliente_sesion` del dueño:
401 sin sesión y 403 si es de otro cliente. El importe se trata como
ITBMS-incluido: base = `monto / 1.07`, impuesto = diferencia; no se inventa RUC
ni comprobante fiscal oficial. **Mi Cuenta** usa
`GET /api/clientes/mis-pedidos`, donde el teléfono sale solo de la cookie opaca.

## Switch exprés a la PagaYa del docente (≈2 s)

```bash
./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"
./scripts/arrancar-todo.sh --pagaya-url http://localhost:8090   # volver al local
```

Omitir `--pagaya-key` si no hay clave nueva. Reescribe `pagaya.url` y la clave
canónica/alias si se da; conserva PIN, puerto y base de datos; reinicia solo
Java (~2 s) y verifica `/api/salud` antes y después. Sin Docker, sin build de
frontend y sin borrado de datos. Si PagaYa no responde, `/api/salud` sigue en
200 con `pagaYa=SIN CONEXIÓN` y las operaciones de pago devuelven 503 limpio.

## Estados del pedido (espejan el cobro de PagaYa)

```
PENDIENTE ──cliente aprueba──> PAGADO ──comercio reembolsa──> REEMBOLSADO
    ├── cliente rechaza ──> RECHAZADO
    ├── comercio anula  ──> ANULADO
    └── pasan 10 min    ──> VENCIDO
```
