# Modelo de datos · Programación V (PROG 309) · Grupo G6

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Base de datos propia del comercio: **`tienda_g6`** (PostgreSQL 17 en Docker,
`localhost:5433`, usuario `pagaya`). No se usa la base de PagaYa más que para
leer el estado de los cobros a través de su API.

Fuente única de verdad: [`apps/backend/sql/01-esquema.sql`](../../apps/backend/sql/01-esquema.sql)
(create) y [`02-inventario.sql`](../../apps/backend/sql/02-inventario.sql) (18
productos). Los scripts son idempotentes (`IF NOT EXISTS`, `ON CONFLICT DO
NOTHING`) y se pueden repetir sin perder pedidos.

## Diagrama entidad-relación (textual)

```
                    ┌──────────────────────┐
                    │      cliente         │
                    │ PK telefono VARCHAR(8)│
                    │    nombre            │
                    │    pin_hash          │  PBKDF2-SHA256, 120000 iteraciones
                    │    salt              │  16 bytes aleatorios (hex)
                    │    email  (UNIQUE)   │  opcional; destino del OTP
                    │    creado_en         │
                    └──────────┬───────────┘
                               │ 1
                               │ telefono (FK)
                               │ N
                    ┌──────────▼───────────┐        ┌──────────────────────┐
                    │     otp_codigo       │        │      producto        │
                    │ PK id BIGSERIAL      │        │ PK id BIGSERIAL      │
                    │   telefono FK        │        │   nombre, marca      │
                    │   canal (email|sms)  │        │   precio             │
                    │   codigo_hash        │        │   stock              │
                    │   salt, intentos     │        │   reservado          │
                    │   expira_en, usado   │        │   umbral_alerta      │
                    │   creado_en          │        │   rating, categoria  │
                    └──────────────────────┘        │   tipo               │
                                                    │ CHECK reservado<=stock│
                                                    └──────────┬───────────┘
                                                               │ 1
                                                               │ producto_id (FK)
                                                               │ N
   ┌──────────────────────┐           ┌──────────────────────────────────┐
   │       pedido         │ 1 ─── N   │          linea_pedido            │
   │ PK id BIGSERIAL      │◄─────────►│ PK (pedido_id, producto_id)      │
   │   telefono           │ pedido_id │    cantidad                      │
   │   nombre             │           │    precio_unitario               │
   │   descripcion        │           └──────────────────────────────────┘
   │   referencia         │
   │   monto  (> 0)       │  cobro_id = id del cobro en PagaYa (API externa)
   │   detalle            │  estado = espejo del estado del cobro
   │   cobro_id           │
   │   estado             │
   │   creado_en          │
   │   vence_en           │
   └──────────────────────┘
```

`cliente` y `pedido` **no** tienen foreign key entre sí: el pedido guarda el
teléfono que también usa la Billetera de PagaYa. Así un pedido sigue siendo
auditable aunque se borre la cuenta local. `otp_codigo` sí referencia a
`cliente` con `ON DELETE CASCADE`.

## Tablas y columnas exactas

### `pedido` — un pedido = un cobro en PagaYa

| Columna | Tipo | Restricción / uso |
| --- | --- | --- |
| `id` | `BIGSERIAL` | `PRIMARY KEY`; número de pedido y de factura `FAC-2026-000{id}`. |
| `telefono` | `VARCHAR(8)` | `NOT NULL`; cliente de la tienda/Billetera. |
| `nombre` | `VARCHAR(80)` | `NOT NULL`; nombre del cliente. |
| `descripcion` | `VARCHAR(120)` | `NOT NULL`; CDR del cobro en PagaYa. |
| `referencia` | `VARCHAR(40)` | `NOT NULL`; base de la `Idempotency-Key: g6-{referencia}`. |
| `monto` | `NUMERIC(10,2)` | `NOT NULL CHECK (monto > 0)`; recalculado por el servidor, ITBMS 7 % incluido. |
| `detalle` | `VARCHAR(500)` | Resumen del carrito para el CRM. |
| `cobro_id` | `BIGINT` | Id del cobro devuelto por PagaYa; índice `idx_pedido_cobro`. |
| `estado` | `VARCHAR(20)` | `NOT NULL DEFAULT 'PENDIENTE'`; índice `idx_pedido_estado`. |
| `creado_en` | `TIMESTAMP` | `NOT NULL DEFAULT now()`. |
| `vence_en` | `VARCHAR(25)` | Valor `venceEn` textual devuelto por PagaYa. |

### `producto` — regla propia de inventario

| Columna | Tipo | Restricción / uso |
| --- | --- | --- |
| `id` | `BIGSERIAL` | `PRIMARY KEY`. |
| `nombre` | `VARCHAR(80)` | `NOT NULL`. |
| `marca` | `VARCHAR(40)` | `NOT NULL`. |
| `precio` | `NUMERIC(10,2)` | `NOT NULL CHECK (precio > 0)`; precio fijado en servidor. |
| `stock` | `INT` | `NOT NULL DEFAULT 0 CHECK (stock >= 0)`; unidades físicas. |
| `reservado` | `INT` | `NOT NULL DEFAULT 0 CHECK (reservado >= 0)`; apartadas en cobros `PENDIENTE`. |
| `umbral_alerta` | `INT` | `NOT NULL DEFAULT 3`; `stockBajo` cuando `disponible <= umbral`. |
| `rating` | `NUMERIC(2,1)` | `NOT NULL DEFAULT 4.5`. |
| `categoria` | `VARCHAR(30)` | `NOT NULL`. |
| `tipo` | `VARCHAR(20)` | `NOT NULL`. |

Restricción de integridad: `CHECK (reservado <= stock)`. El disponible que ve
la tienda es calculado: **`disponible = stock - reservado`**, con lo que nunca
se venden unidades ya apartadas.

### `linea_pedido` — detalle del carrito

| Columna | Tipo | Restricción / uso |
| --- | --- | --- |
| `pedido_id` | `BIGINT` | `NOT NULL REFERENCES pedido(id) ON DELETE CASCADE`. |
| `producto_id` | `BIGINT` | `NOT NULL REFERENCES producto(id)`; índice `idx_linea_producto`. |
| `cantidad` | `INT` | `NOT NULL CHECK (cantidad > 0)`. |
| `precio_unitario` | `NUMERIC(10,2)` | `NOT NULL CHECK (precio_unitario > 0)`; precio al momento de la compra. |

`PRIMARY KEY (pedido_id, producto_id)`; los productos repetidos en un carrito se
agrupan en una línea.

### `cliente` — cuenta de la tienda (no PagaYa)

| Columna | Tipo | Restricción / uso |
| --- | --- | --- |
| `telefono` | `VARCHAR(8)` | `PRIMARY KEY`; mismo número que la Billetera. |
| `nombre` | `VARCHAR(80)` | `NOT NULL`. |
| `pin_hash` | `VARCHAR(64)` | `NOT NULL`; 32 bytes en hexadecimal. PBKDF2-HMAC-SHA256, 120 000 iteraciones. |
| `salt` | `VARCHAR(32)` | `NOT NULL`; 16 bytes aleatorios en hexadecimal. |
| `email` | `VARCHAR(100)` | Opcional, `UNIQUE` (`idx_cliente_email`); destino del OTP. |
| `creado_en` | `TIMESTAMP` | `NOT NULL DEFAULT now()`. |

El PIN **nunca** se guarda en claro ni se devuelve al navegador. El alta pública
(`POST /api/clientes/registro`) y la alta administrativa (`POST /api/clientes`)
usan el mismo hash; las sesiones son cookies opacas (`g6_cliente_sesion`,
`g6_admin`) que no se almacenan en esta tabla.

### `otp_codigo` — verificación en dos pasos

| Columna | Tipo | Restricción / uso |
| --- | --- | --- |
| `id` | `BIGSERIAL` | `PRIMARY KEY`. |
| `telefono` | `VARCHAR(8)` | `NOT NULL REFERENCES cliente(telefono) ON DELETE CASCADE`; índice `idx_otp_telefono`. |
| `canal` | `VARCHAR(10)` | `NOT NULL CHECK (canal IN ('email', 'sms'))`. |
| `codigo_hash` | `VARCHAR(64)` | `NOT NULL`; hash PBKDF2-HMAC-SHA256 del código de 6 dígitos. |
| `salt` | `VARCHAR(32)` | `NOT NULL`; sal de 16 bytes en hexadecimal. |
| `intentos` | `INT` | `NOT NULL DEFAULT 0 CHECK (intentos >= 0)`; máximo 5. |
| `expira_en` | `TIMESTAMP` | `NOT NULL`; 5 minutos; índice `idx_otp_expira`. |
| `usado` | `BOOLEAN` | `NOT NULL DEFAULT FALSE`; consumo atómico; índice `idx_otp_usado`. |
| `creado_en` | `TIMESTAMP` | `NOT NULL DEFAULT now()`. |

El código en claro solo existe en el correo/enlace (`EnviadorCorreoSmtp`) o en
el log local (`otp.dev=true` / `smtp.habilitado=false`). Nunca se inserta en la
base.

## Estado del pedido y efecto sobre el inventario

`PedidoRepository` y `InventarioRepository` hacen el cambio de estado y el
movimiento de stock en **una sola transacción** con `SELECT ... FOR UPDATE`:

| Estado del pedido | Origen | Efecto en `producto` |
| --- | --- | --- |
| `PENDIENTE` | Se creó el cobro | `reservado += cantidad` (no se toca `stock`). |
| `PAGADO` | Cliente aprobó en la Billetera | `stock -= cantidad` y `reservado -= cantidad`. |
| `RECHAZADO` | Cliente rechazó el cobro | `reservado -= cantidad` (devuelto al local). |
| `VENCIDO` | Pasaron los 10 minutos | `reservado -= cantidad`. |
| `ANULADO` | Comercio/cliente anuló o falló el cobro | `reservado -= cantidad`. |
| `REEMBOLSADO` | Comercio reembolsó un cobro pagado | `stock += cantidad` (el cliente recuperó el dinero). |

Detalle de los códigos de error y de las llamadas a PagaYa en
[`../contracts/CONTRATO-G6.md`](../contracts/CONTRATO-G6.md). Capas que acceden a
estas tablas en
[`DIAGRAMA_ARQUITECTURA_G6.md`](DIAGRAMA_ARQUITECTURA_G6.md).
