# G6 TechStore · frontend Next.js

Frontend actual de G6 TechStore, adaptado desde
https://github.com/carlosioterodev/plataforma-ecommerce-tecnologica
(diseño «núcleo»). La marca es **G6 TechStore**, los precios están en **B/. Panamá**
y todo el flujo de cuenta, stock reservado y pagos con PagaYa se conserva.

## Arquitectura

- `app/page.tsx`: página estática; no hace fetch en build.
- `app/admin/page.tsx` + `components/admin-panel.tsx`: CRM de solo lectura en `/admin/`.
- `components/storefront.tsx`: catálogo, carrito, cuenta y modal de pago; enlace «Admin».
- `lib/g6-api.ts`: capa same-origin hacia el backend Java:
  `/api/productos`, `/api/clientes`, `/api/clientes/login`, `/api/pedidos`,
  `/api/pedidos/{id}` y `/api/pedidos/{id}/cancelar`.
- `lib/g6-admin-api.ts`: sesión, login/logout y datos del CRM (`/api/admin/...`).
- `public/img/pN.*`: fotos del catálogo, copiadas desde `apps/storefront-legacy/img/`.
- `next.config.mjs`: `output: 'export'` + `trailingSlash: true`.

La API Key de PagaYa y el PIN hasheado de los clientes **nunca** llegan al
navegador. `localStorage.g6Cliente` guarda únicamente `{telefono, nombre}`.
El carrito se guarda en `localStorage.g6_techstore_carrito` como
`[{id, quantity}]`.

El CRM comprueba el PIN solo en el servidor; el navegador recibe una cookie
`HttpOnly` opaca (`g6_admin`) y no conserva el PIN en memoria después del login.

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

`tools/scripts/arrancar-todo.sh` hace el build y copia `out/` a `apps/backend/web/`;
el backend Java sirve ese contenido en `http://localhost:8085/`. No se ejecuta
ningún servidor Node en producción.

> En este entorno `corepack enable` falla por permisos y el shim de corepack no
> invoca el bin ESM de pnpm 12.3.4. El script usa directamente
> `~/.cache/node/corepack/pnpm/12.3.4/bin/pnpm.mjs` como respaldo.
