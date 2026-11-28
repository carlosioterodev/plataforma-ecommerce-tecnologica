# G6 TechStore · Frontend del comercio (Grupo 6 · Tienda de Tecnología)

Interfaz del negocio para el taller/proyecto de Programación V (UNACHI).
**Solo presentación**: catálogo con marcas, carrito, checkout y flujo de pago PagaYa.

## Archivos

```
apps/storefront-legacy/
├── index.html            Página única del negocio
├── css/estilos.css       Tema dark tech (sin frameworks)
├── css/responsive.css    Tablet y móvil
└── js/
    ├── catalogo.js       19 productos con marcas + ilustraciones SVG inline
    ├── carrito.js        Estado del carrito (localStorage)
    ├── validaciones.js   Reglas del formulario y del contrato PagaYa
    ├── pagaya.js         Flujo de pago + polling del estado (contrato API)
    └── app.js            Ensamblado de la página
```

## Cómo probarla HOY (sin el API del compañero)

1. Abre `index.html` en el navegador (o sí TREE: http://localhost/g6-frontent/index.html con xampp? la=ruta).
2. En `js/pagaya.js` deja `DEMO_SIN_BACKEND = true` → el cobro se aprueba solo a los ~8 s
   y verás el modal completo: **pendiente → pagado** con animación.

## Cuando la API del servidor esté lista (Java, puerto 8081)

En `js/pagaya.js`:

```js
const API_BASE = '';   // mismo origen: sirve en localhost, IP de red o ngrok
const DEMO_SIN_BACKEND = false;   // ⬅️ apagar el demo
```

### Contrato asumido (para tu compañero)

| Método | Ruta | Cuerpo / Respuesta |
| --- | --- | --- |
| GET | `/api/productos` | Catálogo real: `stock` disponible, `reservado`, `stockBajo` (≤ 3 unidades) |
| POST | `/api/pedidos` | Entra: `{telefono, nombre, descripcion, referencia, monto, detalle, items:[{id,cantidad}]}` → **201** `{id, estado:"PENDIENTE"}` · errores: 400/422 con `{mensaje}` |
| GET | `/api/pedidos/{id}` | → **200** `{id, estado, monto}`; `estado ∈ PENDIENTE\|PAGADO\|RECHAZADO\|ANULADO\|VENCIDO` |

El frontend consulta cada **3 s** hasta que el estado deje de ser `PENDIENTE`
(polling, tal como pide el contrato de PagaYa).

### Reglas que YA valida el frontend (no volver a validar en el servidor está bien repetirlas)

- Teléfono PagaYa: 8 dígitos que empiezan con 6 (`^6\d{7}$`; acepta 6000-0001)
- Monto: > 0, máx. **2 decimales**, tope **B/. 500.00** por cobro
- `descripcion` del cobro: máx. 120 caracteres
- `referencia`: máx. 40 caracteres (formato `G6-XXXXXX…`)

### Nota para el diagrama (Parte 2 del taller)

La página web (carpeta `web/` del Java) LLEGARÁ por el navegador por el **8081**;
el servidor Java del grupo usa `PagaYaCliente` para hablar con PagaYa por el **8080**
con la cabecera `X-Api-Key`. La web nunca habla con PagaYa.
