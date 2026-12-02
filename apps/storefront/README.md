# G6 TechStore · Programación V (PROG 309) · frontend Next.js

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Equipo: Carlos Otero (backend) · Enrique Lopez y Aaron Perez (frontend).

Frontend actual de G6 TechStore, adaptado desde
https://github.com/carlosioterodev/plataforma-ecommerce-tecnologica
(diseño «núcleo»). La marca es **G6 TechStore**, los precios están en **B/. Panamá**
y todo el flujo de cuenta, stock reservado, portal `Mi Cuenta`, facturación y pagos
con PagaYa se conserva.

## Arquitectura (Eje 3 / Eje 4)

- `app/page.tsx`: página estática; no hace fetch en build.
- `app/admin/page.tsx` + `components/admin-panel.tsx`: CRM de solo lectura en `/admin/`
  (`noindex`, sin enlace desde la tienda), con pestañas Pedidos, Facturas, Clientes e
  Inventario y alta de clientes.
- `app/cuenta/page.tsx` + `components/cuenta-dashboard.tsx`: portal `Mi Cuenta` en una
  ruta independiente (`/cuenta/`) que se abre en otra pestaña desde la cabecera.
- `components/storefront.tsx`: catálogo, carrito, cabecera fija con navegación activa,
  modal `CUENTA G6` (login/registro en dos pasos) y modal de pago.
- `components/factura-modal.tsx`: factura digital `FAC-2026-000{id}` con ITBMS 7 % y
  botón «Imprimir / Guardar PDF» (portal a `<body>` y CSS de impresión aislado).
- `components/ubicaciones.tsx`: sección «Sucursales» con mapa SVG interactivo de
  Panamá y cinco sedes; la casa matriz es David, Chiriquí, y cada punto muestra
  dirección, horario, teléfono y correo.
- `components/asistente-g6.tsx`: asistente virtual flotante de demostración con
  respuestas guionizadas sobre envíos, PagaYa, sucursales y garantías; declara que
  no consulta pedidos ni datos reales.
- `lib/g6-api.ts`: capa same-origin hacia el backend Java:
  `/api/productos`, `/api/clientes/registro`, `/api/clientes/login`,
  `/api/clientes/otp/enviar`, `/api/clientes/otp/verificar`,
  `/api/clientes/sesion`, `/api/clientes/logout`, `/api/clientes/mis-pedidos`,
  `/api/pedidos`, `/api/pedidos/{id}`, `/api/pedidos/{id}/factura` y
  `/api/pedidos/{id}/cancelar`. Envía `Idempotency-Key` en el checkout cuando aplica.
- `lib/g6-admin-api.ts`: sesión, login/logout, datos del CRM (`/api/admin/...`),
  listado y alta de clientes.
- `public/img/pN.*`: fotos del catálogo incluidas en este proyecto.
- `next.config.mjs`: `output: 'export'` + `trailingSlash: true`.

**El navegador nunca llama a PagaYa.** La API Key de PagaYa, el PIN del CRM y el hash
del PIN del cliente **nunca** llegan al navegador: viven en
`apps/backend/tienda-g6.properties` (ignorado por Git). La API solo devuelve
`pagayaUrl` y `apiKeyConfigurada` en `/api/salud`.

### Datos que sí guarda el navegador

- `localStorage.g6Cliente`: únicamente `{telefono, nombre}` (nunca el PIN ni el OTP).
- `localStorage.g6_techstore_carrito`: `[{id, quantity}]`.
- `localStorage.g6_nieve`: preferencia decorativa.
- Sesión cliente: cookie opaca `HttpOnly` `g6_cliente_sesion` (30 min) fijada tras
  verificar el OTP; sesión CRM: cookie opaca `g6_admin` (8 h). El PIN del CRM no se
  guarda en `localStorage` ni se reenvía en peticiones posteriores.

## Desarrollo

```bash
pnpm install --frozen-lockfile
pnpm dev
```

En desarrollo, el frontend Next en `:3000` necesita que el backend Java esté en
`:8085` y un proxy/rewrite hacia `/api`. La forma soportada es el export
estático servido por el backend.

## Build (forma soportada)

```bash
pnpm build          # genera out/
```

`scripts/arrancar-todo.sh` hace el build y copia `out/` a `apps/backend/web/`;
el backend Java sirve ese contenido en `http://localhost:8085/` (`:8081` en entrega).
No se ejecuta ningún servidor Node en producción.

> En este entorno `corepack enable` falla por permisos y el shim de corepack no
> invoca el bin ESM de pnpm 12.3.4. El script usa directamente
> `~/.cache/node/corepack/pnpm/12.3.4/bin/pnpm.mjs` como respaldo.

Contratos y detalle de backend:
[API G6](../../docs/contracts/CONTRATO-G6.md) ·
[capas](../../docs/architecture/DIAGRAMA_ARQUITECTURA_G6.md) ·
[README del backend](../backend/README.md).
