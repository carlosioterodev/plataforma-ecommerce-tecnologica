# Guion de defensa · Programación V (PROG 309) · Grupo G6 — G6 TechStore (5 minutos)

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Equipo: Carlos Otero (backend/BD/PagaYa) · Enrique Lopez y Aaron Perez (frontend).

## Antes de empezar (checklist, 2 min antes)

- [ ] PagaYa del docente arriba: `curl http://IP-DOCENTE:8080/api/salud` → `estado=OK`.
- [ ] Billetera abierta en `http://IP-DOCENTE:8080/billetera` con el celular del compañero y PIN.
- [ ] `python scripts/preparar-entrega.py --entrega` (verifica rutas `/api/...` same-origin).
- [ ] `apps/backend/tienda-g6.properties`: `puerto=8081`, `pagaya.url=http://IP-DOCENTE:8080`,
      `pagaya.api_key=` la clave del docente (alias `pagaya.apiKey`), `otp.dev=false`.
      **No mostrar la clave en pantalla.**
- [ ] Base `tienda_g6` montada: `00-crear-base.sql`, `01-esquema.sql` y
      `02-inventario.sql`; 18 productos, `reservado=0`; tablas `producto`, `cliente`,
      `pedido`, `linea_pedido`, `otp_codigo`.
- [ ] `./apps/backend/compilar.sh` (JDK 8) y `curl http://localhost:8081/api/salud`
      → `pagaYa: "OK"`, `apiKeyConfigurada: true` (nunca la clave).
- [ ] Si la IP cambió en el último momento:
      `./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"` (≈2 s).

---

## Minuto 0:00–0:45 · Arquitectura (quién habla con quién)

> «Somos el Grupo 6, una tienda de tecnología. Nuestra regla propia es inventario con
> stock reservado mientras el cliente paga, devuelto si no se completa, y alerta de
> stock bajo. El **storefront Next.js exportado estáticamente** habla solo con nuestro
> **backend Java 8 puro**: `controller → service → integracion → repository`. El
> navegador **nunca** llama a PagaYa; `PagaYaCliente` es el único que conoce la URL y
> la API Key, que está en `tienda-g6.properties`, ignorado por Git. Al final está
> PostgreSQL `tienda_g6` y la API externa de PagaYa. El cliente aprueba el cobro en la
> app Billetera del docente.»

Mostrar el PNG `docs/architecture/Diagrama_Arquitectura_G6.png` o la
[guía textual](../architecture/DIAGRAMA_ARQUITECTURA_G6.md). Nombrar las clases:
`PedidoController`, `ClienteController`, `AdminController`, `PedidoService`,
`ClienteService`, `OtpService`, `PagaYaCliente`, `PedidoRepository`,
`InventarioRepository`, `ClienteRepository`, `OtpRepository`.

## Minuto 0:45–1:35 · Catálogo real y regla propia

Abrir `http://localhost:8081` y mostrar `GET /api/productos` en otra pestaña:

> «El catálogo no está escrito en el navegador: viene de nuestra tabla `producto`.
> Cada tarjeta trae precio y disponible = stock − reservado. Aquí aparece
> `⚠️ stock bajo` cuando quedan 3 unidades o menos. El precio lo fija el servidor;
> si el navegador envía otro monto, se recalcula.»

Agregar 1 o 2 productos al carrito y ver el total.

## Minuto 1:35–2:20 · Cuenta G6: registro y OTP

Mostrar **«Iniciar sesión» / «CUENTA G6» en la cabecera**, sin abrir el carrito.

> «Tenemos dos pestañas. *Iniciar sesión* pide teléfono y PIN con botón de mostrar/ocultar:
> el PIN se guardó hasheado con PBKDF2 de 120 000 iteraciones y sal, y el navegador solo
> recuerda nombre y teléfono. Es un login en dos pasos: el PIN solo emite el código OTP;
> la sesión se obtiene al verificarlo. *Crear cuenta* es pública: nombre, teléfono, correo
> y PIN; `POST /api/clientes/registro` devuelve `{cliente, desafio}` y dispara el OTP en
> la misma petición. El código viaja por correo si hay SMTP; si no, queda en el log local.
> Nunca se guarda en claro: `otp_codigo` solo tiene su hash.»

Mostrar el paso 2 del modal con el correo enmascarado y verificar el código de 6 dígitos
(`otp.dev=true` en local para verlo en pantalla; en entrega, `entregadoPor: "log"`).
La cabecera pasa a «Hola, [Nombre]». Cuenta de prueba existente: `60000001` / PIN `1234`.

## Minuto 2:20–3:10 · Checkout y cobro

Pulsar **Pagar con PagaYa**.

> «El navegador envía `POST /api/pedidos` con los ítems y una `Idempotency-Key` opcional.
> En una sola transacción el servidor valida stock, inserta el pedido y sus líneas y
> aumenta `reservado`. Después crea el cobro en PagaYa con `X-Api-Key` e
> `Idempotency-Key: g6-{referencia}`: un doble clic no cobra dos veces. El modal consulta
> `GET /api/pedidos/{id}` cada 3 segundos; el servidor es el que pregunta a PagaYa.»

Mostrar el cobro **PENDIENTE** en la Billetera. El compañero introduce su PIN y aprueba.

> «PagaYa marca `PAGADO`; nuestro polling detecta el cambio, descuenta `stock` y
> `reservado`, y el modal muestra «¡Pago aprobado!».»

## Minuto 3:10–4:15 · Reembolso, portal del cliente y factura

Mostrar el pedido `PAGADO` en `pedido` con su `cobro_id`, y el producto con stock
descontado y `reservado=0`. Abrir **Mi Cuenta** (se abre en otra pestaña, en `/cuenta/`):

> «Aquí el cliente ve su perfil, su historial con estados, puede cancelar los pedidos
> `PENDIENTE` y abrir la factura de cualquiera. El teléfono sale de la cookie opaca
> `g6_cliente_sesion`, no de la URL. El portal es una página aparte de la tienda y el
> servidor devuelve el perfil público en `GET /api/clientes/sesion`, sin PIN.»

Cancelar un pedido pendiente desde el portal y mostrar que PagaYa devuelve el cobro y
la reserva se libera. Para un pedido pagado, el admin puede reembolsar con
`POST /api/pedidos/{id}/cancelar` (cookie `g6_admin`): el estado pasa a
`REEMBOLSADO` y el `stock` vuelve.

Abrir «Ver factura»:

> «Factura digital `FAC-2026-000{id}` con comercio G6 TechStore (Panamá, PAB), cliente,
> líneas, ITBMS del 7 % y pago con PagaYa. El monto cobrado ya incluye el impuesto:
> base = monto / 1.07. La misma factura está en la pestaña *Facturas* del CRM.
> El botón Imprimir / Guardar PDF usa solo CSS de impresión: libera la altura del
> diálogo y oculta la interfaz, así el PDF sale completo y sin recortes.»

## Minuto 4:15–5:00 · Cierre y preguntas

> «El error de PagaYa se traduce a un mensaje de la tienda: `422` si es regla de negocio
> y `503` si no responde en 5/10 s, sin exponer la clave ni un error crudo. Todo está en
> el repositorio: contratos con 21 endpoints, modelo de 5 tablas, 15 historias en
> Dado/Cuando/Entonces, diagramas, SQL y README. Compila con JDK 8 y las verificaciones
> automáticas terminan sin errores. Si cambia la URL del docente, conmutamos en ≈2 s sin
> perder datos.»

---

## Si algo falla en vivo

| Situación | Acción |
| --- | --- |
| La página sigue apuntando a 8085 | `python scripts/preparar-entrega.py --entrega`, recarga (Ctrl+F5) y revisa `tienda-g6.properties`. |
| `/api/salud` dice `pagaYa=SIN CONEXIÓN` | Revisar IP, firewall y API Key; cambiar en vivo con `./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"` (≈2 s). |
| Un pago responde `503` | PagaYa no respondió en 5 s (conexión) o 10 s (lectura): esperar y reintentar con la misma `Idempotency-Key`. |
| El OTP no llega al correo | Con `smtp.habilitado=false` el código se imprime en `~/.cache/g6-run/g6-backend.log` (`[OTP]`); para la demo usa `otp.dev=true`. |
| El cobro no aparece en la billetera | Confirmar teléfono con cuenta y que `pagaya.url` apunte al docente (la barra final se normaliza). |
| Quedó un cobro PENDIENTE de prueba | Anularlo desde la billetera o `POST /api/pedidos/{id}/cancelar`. |
| Stock alterado por las pruebas | `./scripts/arrancar-todo.sh reset` (0 pedidos, 18 productos, `reservado=0`). |
| En el móvil sale «You are about to visit…» de ngrok | Pulsar **Visit Site** una vez; si ves versión vieja, escanea el QR actual (`./scripts/arrancar-movil.sh status`). |

## Estado limpio recomendado antes de la demo

18 productos con `reservado=0`, sin pedidos, cuenta de prueba Ana (`60000001`, PIN
`1234`) con saldo B/. 600.00, `otp.dev=true` solo en local y `smtp.habilitado=false`.
