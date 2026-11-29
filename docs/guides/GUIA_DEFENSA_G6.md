# Guion de defensa · Grupo 6 — G6 TechStore (5 minutos)

## Antes de empezar (checklist, 2 min antes)

- [ ] PagaYa del docente arriba: `http://IP-DOCENTE:8080/api/salud` → `estado=OK`.
- [ ] Billetera abierta en `http://IP-DOCENTE:8080/billetera` con el celular del compañero y PIN.
- [ ] `python scripts/preparar-entrega.py --entrega` (verifica que el storefront use rutas `/api/...` same-origin).
- [ ] `apps/backend/tienda-g6.properties`: `puerto=8081`, `pagaya.url=http://IP-DOCENTE:8080`,
      `pagaya.api_key=` la clave que dio el docente (alias `pagaya.apiKey`).
      **No mostrar la clave en pantalla.**
- [ ] Base `tienda_g6` montada: `01-esquema.sql` + `02-inventario.sql`; 18 productos, `reservado=0`.
- [ ] `cd apps/backend && ./compilar.sh && ./iniciar.sh` y `curl http://localhost:8081/api/salud`.

---

## Minuto 0:00–0:45 · Arquitectura (quién habla con quién)

> «Somos el Grupo 6, una tienda de tecnología. Nuestra regla propia es inventario con
> stock reservado mientras el cliente paga, devuelto si no se completa, y alerta de
> stock bajo. La página **nunca** llama a PagaYa: solo habla con nuestro servidor en el
> puerto 8081. Nuestro servidor, en capas —`PedidoController`, `PedidoService`,
> `PagaYaCliente`, `PedidoRepository` e `InventarioRepository`— es el único que conoce
> la API Key, que está en `tienda-g6.properties` y no se sube a Git. El cliente aprueba
> el cobro en la app Billetera del docente.»

Mostrar el diagrama: `docs/architecture/Diagrama_Arquitectura_G6.png`.

## Minuto 0:45–1:45 · Catálogo real y regla propia

Abrir `http://localhost:8081` y mostrar `GET /api/productos` en otra pestaña:

> «El catálogo no está escrito en el navegador: viene de nuestra tabla `producto`.
> Cada tarjeta trae precio y disponible = stock − reservado. Aquí aparece
> `⚠️ stock bajo` cuando quedan 3 unidades o menos. El precio lo fija el servidor;
> si el navegador envía otro monto, se recalcula.»

Agregar 1 o 2 productos al carrito y ver el total.

## Minuto 1:45–2:45 · Checkout y cobro

Mostrar primero que **«Iniciar sesión» está en la cabecera**, sin abrir el
carrito. Pulsarlo y entrar con teléfono **60000001** y PIN **1234**: el checkout
se autocompleta. Las cuentas nuevas las crea el administrador.

> «Este registro es de **nuestra tienda**, no de PagaYa: la tabla `cliente` guarda
> el PIN hasheado con PBKDF2 y sal. La respuesta y el navegador nunca lo ven;
> solo recuerdan nombre y teléfono, que es el mismo de la billetera. Sin cuenta
> activa el botón de pago muestra un aviso y abre este modal.»

Pulsar **Pagar con PagaYa**.

> «El navegador envía `POST /api/pedidos` con los ítems. En una sola transacción el
> servidor valida stock, inserta el pedido, inserta las líneas y aumenta `reservado`.
> Después crea el cobro en PagaYa con `X-Api-Key` e `Idempotency-Key: g6-{referencia}`.
> El modal queda esperando; consulta cada 3 segundos.»

Mostrar en la Billetera el cobro **PENDIENTE** (si hace falta, actualizar la lista).

## Minuto 2:45–3:45 · Pago real

El compañero introduce su PIN y pulsa **Pagar** en la billetera.

> «PagaYa debita al cliente, acredita al comercio y marca el cobro PAGADO. Nuestro
> polling detecta el cambio, actualiza el pedido y descuenta el stock reservado.»

Mostrar el modal **«¡Pago aprobado!»** y, en DBeaver/psql, `pedido` en `PAGADO` con su
`cobro_id` y el producto con `stock` descontado, `reservado=0`.

## Minuto 3:45–4:30 · Reembolso y devolución de stock

Ejecutar `curl -X POST http://localhost:8081/api/pedidos/{id}/cancelar`.

> «Si se cancela un pedido pagado, PagaYa devuelve el dinero y nuestro servidor
> devuelve la unidad al inventario: `REEMBOLSADO`. Si el cobro se rechaza o vence,
> solo se libera la reserva. El cambio de estado y el movimiento de stock ocurren
> juntos, así que nunca queda stock reservado de un pedido cerrado.»

## Minuto 4:30–5:00 · Cierre y preguntas

> «El error de PagaYa se traduce a un mensaje de la tienda; si PagaYa no responde,
> el servidor devuelve 503 sin caerse y el reintento es seguro por la
> Idempotency-Key. Compila con JDK 8 y todo está en el repositorio: informe,
> diagrama, los dos contratos, backlog de 6 historias, scripts SQL y README.»

---

## Si algo falla en vivo

| Situación | Acción |
| --- | --- |
| La página sigue apuntando a 8085 | Verifica con `python scripts/preparar-entrega.py --entrega`, recarga (Ctrl+F5) y comprueba `apps/backend/tienda-g6.properties` |
| `/api/salud` dice `pagaYa=SIN CONEXIÓN` | Revisar IP, firewall y la API Key en `tienda-g6.properties`; cambiar la URL en vivo con `./scripts/arrancar-todo.sh --pagaya-url http://IP-DOCENTE:8080` (≈2 s) |
| Un pago responde `503 Service Unavailable` | PagaYa no respondió en 5 s (conexión) o 10 s (lectura): esperar y reintentar con la misma `Idempotency-Key`; no es un fallo del backend |
| El cobro no aparece en la billetera | Confirmar que el teléfono tenga cuenta y que `pagaya.url` apunte al docente (la barra final se normaliza sola) |
| Quedó un cobro PENDIENTE de prueba | Anularlo desde la billetera o `POST /api/pedidos/{id}/cancelar` |
| Stock alterado por las pruebas | `TRUNCATE pedido RESTART IDENTITY CASCADE;` y repetir `02-inventario.sql` |
| En el móvil sale «You are about to visit…» de ngrok | Es el aviso del plan gratuito: pulsa **Visit Site** una vez; después carga la tienda. Si ves una versión vieja, cierra la pestaña y escanea el QR actual (`./scripts/arrancar-movil.sh status`). |
| El móvil no conecta por Wi-Fi | Usa ngrok, o comprueba el firewall: `./scripts/arrancar-movil.sh --lan` genera un QR con la IP local. |

## Estado limpio recomendado antes de la demo

18 productos con `reservado=0`, sin pedidos, y la cuenta de prueba con saldo suficiente
(Ana `60000001`, PIN `1234`).
