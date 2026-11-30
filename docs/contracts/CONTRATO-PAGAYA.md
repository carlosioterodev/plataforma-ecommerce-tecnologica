# Contrato de la API · PagaYa v1.0.0

> **PagaYa es una billetera digital SIMULADA** para Programación V (UNACHI). Todo el dinero es ficticio y no se conecta con ningún banco.

Este documento es el contrato entre PagaYa (el servidor del docente) y sus clientes: la app Billetera y los **servidores de los comercios** de cada grupo. Úselo como modelo para documentar la API propia de su proyecto.

- **URL base:** `http://<IP-DEL-DOCENTE>:8080`
- **Formato:** JSON en UTF-8 · enviar `Content-Type: application/json` en todo POST con cuerpo
- **Montos:** número en balboas con máximo 2 decimales (`12.50`) · **Teléfonos:** 8 dígitos que empiezan con 6 (`60000001`; también se acepta `6000-0001`)
- **Fechas:** `AAAA-MM-DDTHH:mm:ss`, hora de Panamá
- **Todas las acciones usan GET o POST** (no se usa PATCH ni DELETE), así funciona con `HttpURLConnection` de Java 8

## 1. Flujo de un pago

```
Cliente web del grupo                 Servidor del grupo              PagaYa                    Billetera (celular)
       |  POST /api/pedidos       |                           |                              |
       |------------------------->|  POST /api/cobros         |                              |
       |                          |  X-Api-Key + Idempotency  |                              |
       |                          |-------------------------->|  cobro PENDIENTE             |
       |                          |<-------- 201 {id: 21} ----|----------------------------->|  aparece "Pagar"
       |  "Apruebe el cobro #21"  |                           |                              |
       |<-------------------------|                           |   POST .../21/aprobar + PIN  |
       |                          |                           |<-----------------------------|
       |  GET /api/pedidos/9      |  GET /api/cobros/21       |  cobro PAGADO, saldo movido  |
       |  (cada 3 s)              |-------------------------->|                              |
       |<------ PAGADO -----------|<------- PAGADO -----------|                              |
```

La API Key **solo** la conoce el servidor del grupo. La página web del grupo nunca llama a PagaYa directamente.

## 2. Autenticación

| Quién | Cómo se identifica | Rutas |
| --- | --- | --- |
| Comercio (servidor del grupo) | Cabecera `X-Api-Key: pya_<REDACTED>...` | `/api/comercio`, `/api/cobros/**` |
| Usuario (billetera) | `telefono` y `pin` en el cuerpo JSON | `/api/billetera/**` |
| Docente | Cabecera `X-Admin-Key` (definida en `pagaya.properties`) | `/api/admin/**` |

## 3. Endpoints para comercios

| Método | Ruta | Qué hace | Éxito | Errores |
| --- | --- | --- | --- | --- |
| GET | `/api/salud` | Estado de PagaYa y su base de datos (sin credenciales) | 200 | — |
| GET | `/api/comercio` | Datos y saldo del comercio | 200 | 401 |
| POST | `/api/cobros` | Crear cobro al teléfono de un cliente | 201 (200 si se repite la Idempotency-Key) | 400, 401, 404, 409, 422 |
| GET | `/api/cobros?estado=&referencia=` | Listar cobros del comercio (más recientes primero) | 200 | 400, 401 |
| GET | `/api/cobros/{id}` | Consultar un cobro: ¿ya lo pagaron? | 200 | 401, 404 |
| POST | `/api/cobros/{id}/anular` | Anular un cobro PENDIENTE | 200 | 401, 404, 409 |
| POST | `/api/cobros/{id}/reembolso` | Devolver un cobro PAGADO | 200 | 401, 404, 409, 422 |

### Crear un cobro

```http
POST /api/cobros
X-Api-Key: pya_<REDACTED>
Idempotency-Key: cafeteria-pedido-101
Content-Type: application/json

{
  "telefonoCliente": "60000001",
  "monto": 4.75,
  "descripcion": "Café y empanada",
  "referencia": "PED-101"
}
```

Respuesta `201 Created` (cabecera `Location: .../api/cobros/1`):

```json
{
  "id": 1,
  "comercio": "G1 Cafetería Universitaria",
  "telefonoCliente": "60000001",
  "monto": 4.75,
  "descripcion": "Café y empanada",
  "referencia": "PED-101",
  "estado": "PENDIENTE",
  "creadoEn": "2026-11-12T08:15:02",
  "venceEn": "2026-11-12T08:25:02",
  "actualizadoEn": "2026-11-12T08:15:02"
}
```

| Campo | Reglas |
| --- | --- |
| `telefonoCliente` | Obligatorio; debe tener cuenta PagaYa (si no: 404) |
| `monto` | Obligatorio, > 0, máximo 2 decimales; tope B/. 500.00 por cobro (si no: 422) |
| `descripcion` | Obligatorio, máx. 120 caracteres; es lo que el cliente ve en su billetera |
| `referencia` | Obligatorio, máx. 40; el número de pedido en **su** sistema |
| `Idempotency-Key` (cabecera, opcional) | Máx. 64. Misma clave + mismos datos → devuelve el **mismo** cobro con `200` y `Idempotent-Replayed: true`. Misma clave + otros datos → 409 |

> **¿Por qué la idempotencia?** Si su servidor envía el cobro y la red se cae antes de recibir la respuesta, no sabe si el cobro se creó. Con la misma `Idempotency-Key` puede reintentar sin riesgo de cobrar dos veces. Use una clave derivada de su pedido, por ejemplo `g1-pedido-101`.

### Estados de un cobro

```
PENDIENTE ──cliente aprueba──> PAGADO ──comercio reembolsa──> REEMBOLSADO
    ├── cliente rechaza ──> RECHAZADO
    ├── comercio anula  ──> ANULADO
    └── pasan 10 min    ──> VENCIDO
```

Su servidor debe consultar `GET /api/cobros/{id}` cada pocos segundos (consulta periódica o *polling*) hasta que el estado deje de ser `PENDIENTE`.

## 4. Endpoints de la billetera

Cuerpo de las tres rutas: `{ "telefono": "60000001", "pin": "1234" }`

| Método | Ruta | Qué hace | Éxito | Errores |
| --- | --- | --- | --- | --- |
| POST | `/api/billetera/consulta` | Saldo, cobros pendientes y últimos 20 movimientos | 200 | 400, 401, 423 |
| POST | `/api/billetera/cobros/{id}/aprobar` | Pagar un cobro pendiente | 200 | 401, 404, 409, 422, 423 |
| POST | `/api/billetera/cobros/{id}/rechazar` | Rechazar un cobro pendiente | 200 | 401, 404, 409, 423 |

La app web está en `http://<IP-DEL-DOCENTE>:8080/billetera`.

## 5. Endpoints de administración (docente)

| Método | Ruta | Cuerpo | Qué hace |
| --- | --- | --- | --- |
| POST | `/api/admin/usuarios` | `{nombre, telefono, pin, saldoInicial?}` | Crear cuenta de un estudiante |
| POST | `/api/admin/usuarios/{telefono}/recarga` | `{monto}` | Recargar dinero ficticio |
| POST | `/api/admin/comercios` | `{nombre}` | Registrar comercio; responde su `apiKey` |
| GET | `/api/admin/comercios` | — | Listar comercios con su API Key y saldo |
| GET | `/api/admin/resumen` | — | Totales y `dineroCuadra`: la suma de saldos debe ser igual a las recargas |

## 6. Formato único de error

```json
{
  "timestamp": "2026-11-12T08:16:40",
  "status": 422,
  "error": "Unprocessable Entity",
  "mensaje": "Saldo insuficiente: tiene B/. 15.00 y el cobro es de B/. 25.00",
  "ruta": "/api/billetera/cobros/2/aprobar",
  "detalles": []
}
```

| Código | Cuándo | Qué debe hacer el servidor del grupo |
| --- | --- | --- |
| 400 | Campo faltante o con formato inválido (`detalles` lista cada uno) | Corregir su petición: es un error de programación |
| 401 | Falta la API Key, es incorrecta, o el PIN es incorrecto | Revisar su configuración; nunca reintentar en bucle |
| 404 | El teléfono no tiene cuenta, o el cobro no existe / es de otro comercio | Avisar al cliente que su número no tiene PagaYa |
| 409 | El cobro ya no está PENDIENTE, ya venció, o la Idempotency-Key se usó con otros datos | Consultar el estado actual y actuar según él |
| 422 | Monto mayor a B/. 500, saldo insuficiente, comercio sin saldo para reembolsar | Mostrar el `mensaje` |
| 423 | Tres PIN incorrectos: cuenta bloqueada 5 minutos | (solo billetera) Esperar |
| 503 | La base de datos de PagaYa no responde | Reintentar más tarde con la misma Idempotency-Key |
| (sin respuesta) | PagaYa apagado o IP incorrecta | El cliente G6 espera 5 s al conectar y 10 s a leer; responde `503` a su propio cliente sin filtrar el error de red |

## 7. Ejemplos con curl

```bash
curl http://localhost:8080/api/salud
curl -H "X-Api-Key: pya_<REDACTED>" http://localhost:8080/api/comercio

curl -X POST http://localhost:8080/api/cobros \
  -H "X-Api-Key: pya_<REDACTED>" \
  -H "Idempotency-Key: g1-pedido-1" -H "Content-Type: application/json" \
  -d '{"telefonoCliente":"60000001","monto":4.75,"descripcion":"Café","referencia":"PED-1"}'

curl -X POST http://localhost:8080/api/billetera/cobros/1/aprobar \
  -H "Content-Type: application/json" -d '{"telefono":"60000001","pin":"1234"}'

curl -H "X-Api-Key: pya_<REDACTED>" http://localhost:8080/api/cobros/1
```

---

## 8. Cómo lo consume G6 TechStore (Grupo 6)

Este contrato lo ejecuta **solo el servidor Java del Grupo 6**, nunca su página.
`PagaYaCliente` es la única clase que envía `X-Api-Key`; la clave se lee de
`apps/backend/tienda-g6.properties` (ignorado por Git) y jamás viaja al navegador
ni se imprime en logs. El mapeo completo, con payloads y reacciones ante cada
error, está en [`CONTRATO-G6.md`](CONTRATO-G6.md), sección B.

| Uso en G6 | Llamada | Efecto en la tienda |
| --- | --- | --- |
| Verificar conexión | `GET /api/salud` | `/api/salud` propio informa `pagaYa=OK` o `SIN CONEXIÓN`. |
| Crear cobro del pedido | `POST /api/cobros` con `Idempotency-Key: g6-{referencia}` | Reserva stock; si falla, pedido `ANULADO` y stock devuelto; errores `422`/`503` limpios. |
| Seguir el pago (polling 3 s) | `GET /api/cobros/{id}` | `PAGADO` descuenta stock; `RECHAZADO`/`VENCIDO` libera la reserva. |
| Cancelar pendiente | `POST /api/cobros/{id}/anular` | Pedido `ANULADO`, reserva liberada. |
| Reembolsar pagado (admin) | `POST /api/cobros/{id}/reembolso` | Pedido `REEMBOLSADO`, unidades devueltas al inventario. |

El teléfono de prueba de la billetera es `60000001` con PIN `1234` y saldo
B/. 600.00 después de `./scripts/arrancar-todo.sh reset`.
