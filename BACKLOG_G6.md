# Backlog del MVP · Grupo 6 — G6 TechStore

Negocio asignado: **Tienda de tecnología**. Funcionalidad propia: **inventario con
stock reservado mientras se espera el pago, devuelto si no se completa, y alerta de
stock bajo**. Prioridad: 1 = máxima.

| # | Historia de usuario | Criterio de aceptación | Endpoints |
|---|---|---|---|
| 0 | Como cliente quiero registrar mi cuenta en la tienda para que el checkout recuerde mis datos. | **Dado** que aún no tengo cuenta, **cuando** pulso «Crear cuenta de cliente» y envío nombre, teléfono y PIN de 4 dígitos, **entonces** el servidor guarda el PIN hasheado (PBKDF2 + sal), responde `201` sin credenciales y el checkout se autocompleta; un teléfono repetido da `409` y un PIN mal formado `400`. | `POST /api/clientes` · `POST /api/clientes/login` |
| 1 | Como cliente quiero ver el catálogo con precio, disponibilidad y alerta de stock bajo para decidir qué comprar. | **Dado** que hay 18 productos cargados en `tienda_g6`, **cuando** abro la tienda, **entonces** veo nombre, marca, precio y `stock` real del servidor; si quedan ≤ 3 unidades aparece `⚠️ stock bajo`. | `GET /api/productos` |
| 2 | Como cliente quiero pagar mi carrito con PagaYa para no usar efectivo. | **Dado** un carrito con unidades disponibles, **cuando** pulso «Pagar con PagaYa» e ingreso mi teléfono, **entonces** el servidor calcula el total con sus precios, crea el cobro y la billetera del cliente lo muestra; si el teléfono no tiene cuenta veo un aviso (422). | `POST /api/pedidos` → `POST /api/cobros` |
| 3 | Como cliente quiero que me aparten el producto mientras pago para que otro cliente no se lo lleve. | **Dado** un pedido `PENDIENTE`, **cuando** se crea el cobro, **entonces** `reservado` aumenta en las unidades pedidas y `disponible = stock - reservado` baja; un segundo pedido que pide más de lo disponible recibe 422. | `POST /api/pedidos` |
| 4 | Como cliente quiero recibir la confirmación del pago para saber que mi pedido está listo. | **Dado** un cobro aprobado en la billetera, **cuando** la página consulta el pedido, **entonces** el estado pasa a `PAGADO`, se descuenta el stock reservado y el modal muestra «¡Pago aprobado!». Si el cliente rechaza o vencen los 10 minutos, el estado es `RECHAZADO`/`VENCIDO` y la reserva se libera. | `GET /api/pedidos/{id}` → `GET /api/cobros/{id}` |
| 5 | Como cliente quiero cancelar un pedido y recuperar mi dinero para no pagar algo que no quiero. | **Dado** un pedido pagado y no entregado, **cuando** cancelo, **entonces** PagaYa devuelve el cobro (`REEMBOLSADO`) y el stock vuelve al inventario; si aún estaba pendiente solo se anula y se libera la reserva. | `POST /api/pedidos/{id}/cancelar` → `/anular` o `/reembolso` |

## Fuera del MVP (siguientes pasos)

- Roles (cliente / vendedor) sobre el registro ya implementado.
- Notificaciones al cliente cuando el cobro cambia de estado (en vez de polling).
- Reportes avanzados de ventas e inventario.
- Reposición automática de stock cuando se alcanza el umbral de alerta.

## Trazabilidad con la rúbrica

- Historia 1 → regla propia «alerta de stock bajo» en la capa service/datos.
- Historias 3 y 4 → regla propia «stock reservado y devuelto si no se completa».
- Historia 2 → integración con PagaYa e idempotencia.
- Historia 5 → reembolso y regreso al inventario.
