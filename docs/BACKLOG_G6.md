# Backlog del MVP · Programación V (PROG 309) · Grupo G6

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · RFC: 28186.
Negocio: tienda de tecnología. Regla propia: **inventario con stock reservado
mientras se espera el pago, devuelto si no se completa, y alerta de stock bajo**.
Prioridad: 1 = máxima. Estado: **implementado y verificado en la release final**.

Cada historia usa criterios **Dado / Cuando / Entonces** verificables con los
scripts `scripts/verificacion/verificar_g6_next*.py` y `verificar_admin.py`.

| # | Historia de usuario | Criterio de aceptación (Dado / Cuando / Entonces) | Endpoints |
| --- | --- | --- | --- |
| 0 | Como cliente quiero ver «Iniciar sesión» en la cabecera para comprar sin abrir el carrito. | **Dado** que la cabecera muestra el botón en todas las páginas del storefront, **cuando** pulso «Iniciar sesión», **entonces** se abre el modal `CUENTA G6` en la pestaña *Iniciar sesión* con teléfono y PIN; el PIN tiene botón «Mostrar/Ocultar» y el navegador no lo conserva. | UI storefront · `POST /api/clientes/otp/enviar` |
| 0a | Como cliente quiero validar mi PIN y recibir un código OTP para entrar en dos pasos. | **Dado** una cuenta G6 con PIN hasheado PBKDF2(120000), **cuando** envío teléfono + PIN, **entonces** el servidor valida el hash, emite un código de 6 dígitos con hash PBKDF2 y caducidad de 5 min y el modal pasa al paso 2 con el correo enmascarado; un PIN incorrecto da `401` y 5 intentos/min dan `429` con `Retry-After`. | `POST /api/clientes/otp/enviar` |
| 0b | Como cliente quiero recibir el OTP por correo y, si falla, por la consola del servidor. | **Dado** `smtp.habilitado=true` y un cliente con correo, **cuando** pido el código, **entonces** `EnviadorCorreoSmtp` envía texto + HTML por STARTTLS/TLS y `entregadoPor="email"`; **dado** SMTP apagado, sin correo o fallo de red, **cuando** pido el código, **entonces** se imprime `[OTP]` en el log y `entregadoPor="log"` sin bloquear la demo. Con `otp.dev=true` el código además aparece en la respuesta y en el modal. | `POST /api/clientes/otp/enviar` |
| 0c | Como cliente quiero verificar el código para obtener una sesión segura. | **Dado** un código vigente, **cuando** envío teléfono + 6 dígitos, **entonces** se consume con `UPDATE ... WHERE usado=FALSE` atómico, se fija la cookie opaca `g6_cliente_sesion` (`HttpOnly`, `SameSite=Strict`, 30 min) y la cabecera muestra «Hola, [Nombre]»; código erróneo, vencido, reutilizado o con 5 intentos da `401`. | `POST /api/clientes/otp/verificar` |
| 1 | Como visitante quiero crear mi cuenta pública para comprar sin depender del administrador. | **Dado** el modal `CUENTA G6` y su pestaña «Crear cuenta», **cuando** envío nombre completo, teléfono, correo y PIN de 4 dígitos, **entonces** `POST /api/clientes/registro` guarda el PIN con PBKDF2(120000) y devuelve `201 {cliente, desafio}` con el OTP ya disparado; la web pasa directo al paso 2 sin segunda llamada. Faltar un campo da `400`, repetir teléfono/correo `409` y superar 5 registros/min por IP `429`. | `POST /api/clientes/registro` |
| 2 | Como cliente quiero ver el catálogo con precio, disponibilidad y alerta de stock bajo. | **Dado** los 18 productos sembrados en `tienda_g6`, **cuando** abro la tienda, **entonces** veo nombre, marca, precio y `stock = stock - reservado` calculados por el servidor; si quedan ≤ `umbral_alerta` (3) aparece `⚠️ stock bajo`. El precio del navegador nunca se acepta. | `GET /api/productos` |
| 3 | Como cliente quiero pagar mi carrito con PagaYa para no usar efectivo. | **Dado** un carrito con unidades disponibles y una cuenta activa, **cuando** pulso «Pagar con PagaYa», **entonces** el servidor recalcula el total, crea el pedido y el cobro con `Idempotency-Key: g6-{referencia}`, y la Billetera lo muestra; sin cuenta activa aparece un aviso y se abre el modal. Teléfono sin PagaYa, stock insuficiente o monto > B/. 500 dan `422`; PagaYa caída da `503` limpio. | `POST /api/pedidos` → `POST /api/cobros` |
| 4 | Como cliente quiero que me aparten el producto mientras pago para que otro no se lo lleve. | **Dado** un pedido `PENDIENTE`, **cuando** se crea el cobro, **entonces** `reservado` aumenta en las unidades pedidas y `disponible` baja dentro de la misma transacción (`SELECT ... FOR UPDATE`); otro pedido que exceda lo disponible recibe `422`. Si falla el cobro, el pedido se marca `ANULADO` y la reserva se libera. | `POST /api/pedidos` |
| 5 | Como cliente quiero un doble clic seguro para no pagar dos veces. | **Dado** un `Idempotency-Key` enviado por el navegador, **cuando** se repite el checkout, **entonces** se devuelve el mismo pedido local y su cabecera `Location` durante 10 min, sin reservar stock ni crear otro cobro; hacia PagaYa la clave `g6-{referencia}` devuelve el mismo cobro. Si el primer intento falla, la clave se libera. | `POST /api/pedidos` · `POST /api/cobros` |
| 6 | Como cliente quiero ver la confirmación del pago para saber que mi pedido está listo. | **Dado** un cobro aprobado en la Billetera, **cuando** la página consulta el pedido cada 3 s, **entonces** el servidor consulta `GET /api/cobros/{id}`, marca el pedido `PAGADO`, descuenta `stock` y `reservado`, y el modal muestra «¡Pago aprobado!». Si el cliente rechaza o vencen los 10 min, el pedido pasa a `RECHAZADO`/`VENCIDO` y la reserva se libera. | `GET /api/pedidos/{id}` → `GET /api/cobros/{id}` |
| 7 | Como cliente quiero cancelar un pedido pendiente y recuperar el stock disponible. | **Dado** un pedido `PENDIENTE` propio, **cuando** cancelo desde el modal o desde Mi Cuenta con la cookie (o con teléfono + PIN), **entonces** se anula el cobro y se libera la reserva; un pedido ajeno da `403`, uno cerrado `409` y un PIN incorrecto `401`. **Dado** un pedido `PAGADO`, **cuando** lo cancela el admin, **entonces** PagaYa reembolsa, el pedido queda `REEMBOLSADO` y las unidades vuelven al `stock`. | `POST /api/pedidos/{id}/cancelar` → `/anular` o `/reembolso` |
| 8 | Como cliente quiero mi portal «Mi Cuenta» para revisar perfil, historial y facturas. | **Dado** una sesión `g6_cliente_sesion`, **cuando** pulso la cuenta en la cabecera, **entonces** se abre `/cuenta/` en una pestaña nueva, fuera de la tienda, y veo mi perfil (nombre, teléfono, correo), el historial con estados `PAGADO`/`PENDIENTE`/`ANULADO`, botón «Cancelar pedido» solo en PENDIENTE y «Ver factura» en todos. El perfil público llega de `GET /api/clientes/sesion` y el teléfono del historial se toma únicamente de la cookie: `?telefono=` ajeno no amplía la respuesta; sin sesión da `401`. | `GET /api/clientes/sesion` · `GET /api/clientes/mis-pedidos` |
| 9 | Como cliente o admin quiero una factura digital con ITBMS panameño para imprimir. | **Dado** un pedido existente, **cuando** consulto su factura con `g6_admin` o con `g6_cliente_sesion` del dueño, **entonces** recibo `FAC-2026-000{id}` con comercio G6 TechStore (Panamá, PAB), cliente, líneas, `subtotal = monto / 1.07`, `impuestos.itbms = 7 %`, `granTotal = monto` y `pago.metodo=PagaYa` con `transactionId`. Sin sesión da `401`, de otro cliente `403`, inexistente `404` y el modal permite «Imprimir / Guardar PDF»; el CSS de impresión aísla solo el documento para que el PDF salga completo. | `GET /api/pedidos/{id}/factura` |
| 10 | Como administrador quiero un CRM de solo lectura con alta de clientes. | **Dado** el PIN de `admin.pin` (texto o hash `pbkdf2$120000$...`), **cuando** entro a `/admin/`, **entonces** recibo una cookie `g6_admin` HttpOnly de 8 h y veo KPIs, pedidos, facturas, clientes (con correo) e inventario; puedo dar de alta clientes con `POST /api/clientes` (cookie requerida) pero no editar pedidos ni productos. Sin cookie, las rutas admin dan `401`. El CRM no se enlaza desde la tienda y lleva `noindex`. | `POST /api/admin/login` · `GET /api/admin/datos` · `POST /api/clientes` · `GET /api/pedidos` |
| 11 | Como presentador quiero cambiar la URL y la clave de PagaYa en 2 segundos sin perder datos. | **Dado** el stack arrancado, **cuando** ejecuto `./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"`, **entonces** se verifica `/api/salud` del docente, se reescribe solo `pagaya.url` y la clave, se reinicia únicamente Java y el `/api/salud` propio confirma la URL y `pagaYa=OK`; no se levanta Docker, no se borra la BD ni se reconstruye el frontend. Con PagaYa caído, las operaciones de pago devuelven `503` y `/api/salud` dice `SIN CONEXIÓN`. | Operación del script · `GET /api/salud` |

## Fuera del MVP (siguientes pasos)

- Roles adicionales (vendedor) sobre el registro ya implementado.
- Webhooks/callback de PagaYa y WebSocket/SSE en vez de polling cada 3 s.
- Reportes avanzados de ventas e inventario y reposición automática de stock.
- Migración a MariaDB/MySQL si el docente lo exige (la lógica JDBC es equivalente).

## Trazabilidad con la rúbrica

### Eje 3 · Patrón cliente-servidor

| Criterio | Evidencia en el MVP |
| --- | --- |
| Cliente consume servicios de un servidor | Storefront Next.js solo usa `fetch` same-origin a `/api/*` (historias 0–10). |
| Separación de responsabilidades | El navegador nunca llama a PagaYa; `PagaYaCliente` es el único cliente HTTP (historias 3, 6, 7, 11). |
| Protocolo y contrato | JSON UTF-8, `Content-Type`, `X-Api-Key` solo servidor, formatos únicos de error y `Idempotency-Key` ([contrato G6](contracts/CONTRATO-G6.md) y [PagaYa](contracts/CONTRATO-PAGAYA.md)). |
| Persistencia y concurrencia | PostgreSQL con transacciones y `SELECT ... FOR UPDATE` (historias 4, 7). |
| Pruebas del sistema | `verificar_g6_next_extra.py`, `verificar_admin.py` y guion de defensa de 5 min. |

### Eje 4 · Arquitectura en capas / MVC

| Capa | Clases | Historias |
| --- | --- | --- |
| Vista | `apps/storefront`, `apps/backend/web/` | 0, 1, 2, 8, 9, 10 |
| Controller | `PedidoController`, `ClienteController`, `AdminController`, `ManejadorBase` | 0, 3, 6, 7, 8, 9, 10 |
| Service | `PedidoService`, `ClienteService`, `OtpService`, `IdempotenciaPedidos` | 1, 4, 5, 7 |
| Integración | `PagaYaCliente`, `ErrorPagaYa` | 3, 6, 7, 11 |
| Repository / datos | `PedidoRepository`, `InventarioRepository`, `ClienteRepository`, `OtpRepository` | 2, 4, 7, 8 |
| Modelo | `Pedido`, `ItemPedido`, `Cliente`, `OtpCodigo`, `Factura` | 4, 6, 9 |

Detalle de capas en
[`architecture/DIAGRAMA_ARQUITECTURA_G6.md`](architecture/DIAGRAMA_ARQUITECTURA_G6.md)
y tablas en [`architecture/MODELO_DATOS_G6.md`](architecture/MODELO_DATOS_G6.md).
