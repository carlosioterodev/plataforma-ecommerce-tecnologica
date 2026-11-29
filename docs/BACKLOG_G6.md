# Backlog del MVP · Grupo 6 — G6 TechStore

Negocio asignado: **Tienda de tecnología**. Funcionalidad propia: **inventario con
stock reservado mientras se espera el pago, devuelto si no se completa, y alerta de
stock bajo**. Prioridad: 1 = máxima.

| # | Historia de usuario | Criterio de aceptación | Endpoints |
|---|---|---|---|
| 0 | Como cliente quiero iniciar sesión desde la cabecera para comprar. | **Dado** que el botón «Iniciar sesión» está siempre visible en la cabecera y las cuentas las crea el administrador, **cuando** entro con mi teléfono y PIN, **entonces** el servidor valida el PIN hasheado (PBKDF2 + sal) y el navegador recuerda solo nombre y teléfono; el checkout se autocompleta y exige esa cuenta activa para pagar. Un acceso incorrecto da `401`. | `POST /api/clientes/login` |
| 0b | Como cliente quiero verificar mi identidad en dos pasos para proteger mi cuenta. | **Dado** que ya tengo cuenta G6 y mi PIN, **cuando** inicio sesión, **entonces** el servidor valida el PIN, emite un código OTP de 6 dígitos con hash PBKDF2 y caducidad de 5 minutos, y tras verificarlo fija una cookie `g6_cliente_sesion` HttpOnly de 30 minutos; el código se puede reutilizar nunca y fallar 5 veces lo invalida. Un PIN o código incorrecto da `401`. | `POST /api/clientes/otp/enviar` → `POST /api/clientes/otp/verificar` |
| 0c | Como cliente quiero recibir el código OTP en mi correo para entrar sin depender de la consola. | **Dado** que el administrador registró mi correo en el CRM y `smtp.habilitado=true`, **cuando** pido el código con mi PIN, **entonces** el servidor envía un email HTML/texto con el código de 6 dígitos por STARTTLS/TLS y la respuesta indica `entregadoPor="email"`; si SMTP está apagado, no hay correo o falla la red, el servidor imprime el código en su consola y responde `entregadoPor="log"` sin bloquear la demo. | `POST /api/clientes` · `POST /api/clientes/otp/enviar` |
| 1 | Como cliente quiero ver el catálogo con precio, disponibilidad y alerta de stock bajo para decidir qué comprar. | **Dado** que hay 18 productos cargados en `tienda_g6`, **cuando** abro la tienda, **entonces** veo nombre, marca, precio y `stock` real del servidor; si quedan ≤ 3 unidades aparece `⚠️ stock bajo`. | `GET /api/productos` |
| 2 | Como cliente quiero pagar mi carrito con PagaYa para no usar efectivo. | **Dado** un carrito con unidades disponibles y una cuenta activa en la tienda, **cuando** pulso «Pagar con PagaYa», **entonces** el servidor calcula el total con sus precios, crea el cobro y la billetera del cliente lo muestra; sin cuenta activa veo un aviso y se abre el modal de cuenta, y si el teléfono no existe en PagaYa el servidor responde 422. | `POST /api/pedidos` → `POST /api/cobros` |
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
