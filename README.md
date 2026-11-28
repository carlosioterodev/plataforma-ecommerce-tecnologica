# G6 TechStore

Tienda de tecnología del Grupo 6 para **Programación V (UNACHI)**: catálogo con carrito,
cuenta de cliente, inventario con stock reservado y pagos con **PagaYa** (billetera
simulada del docente). La página nunca llama a PagaYa: solo habla con nuestro backend
Java, que es el único que conoce la API Key.

| Integrante | Rol |
| --- | --- |
| Carlos Otero | Backend/API, base de datos e integración con PagaYa |
| Enrique Lopez | Frontend (catálogo, carrito y modal de pago) |
| Aaron Perez | Frontend (catálogo, carrito y modal de pago) |

## Inicio rápido

```bash
./tools/scripts/arrancar-todo.sh              # local: tienda :8085 + PagaYa :8090
./tools/scripts/arrancar-todo.sh status       # contenedores, endpoints y PID
./tools/scripts/arrancar-movil.sh --lan       # QR para probar desde el móvil
```

Antes del primer arranque, copia `apps/backend/tienda-g6.properties.example` a
`apps/backend/tienda-g6.properties` y rellena la API Key y `admin.pin`. Ese archivo
real está ignorado por Git. El PIN del CRM solo se valida en el servidor: el
navegador recibe una cookie `HttpOnly` opaca y nunca guarda el PIN.

- Tienda: <http://localhost:8085/>
- CRM de **solo lectura**: <http://localhost:8085/admin/>
- Cuenta de prueba PagaYa: `60000001` · PIN `1234`

Para la defensa en el puerto contratado usa
`./tools/scripts/arrancar-todo.sh --entrega --ip IP_DEL_DOCENTE`.
El listado completo de comandos está en [`docs/COMANDOS_G6.txt`](docs/COMANDOS_G6.txt).

## Estructura

```
apps/
├── backend/            Servidor Java 8, API propia, CRM y export estático servido en web/
├── storefront/         Frontend Next.js actual (catálogo, cuenta, pago y /admin/)
├── storefront-legacy/  Frontend original en HTML/JS (referencia del primer MVP)
├── tienda-modelo/      Plantilla del docente (comercio de ejemplo)
└── pagaya-api/         Billetera del docente en local (código ignorado por Git)
assets/
├── capturas/           Diagrama y evidencias del flujo de pago
└── documentacion/      Documento técnico en PDF
docs/
├── contratos/          Contrato de nuestra API y contrato de PagaYa
├── guias/              Guion de defensa y guía original del kit del docente
├── informes/           Informe del Taller 11
├── BACKLOG_G6.md       Historias del MVP
└── COMANDOS_G6.txt     Comandos manuales y URL de prueba
tools/
├── postman/            Colección para probar la API de PagaYa
└── scripts/            Arranque, preparación de entrega y verificaciones
```

El build de `apps/storefront` (`pnpm build`) genera `out/`, que
`tools/scripts/arrancar-todo.sh` copia a `apps/backend/web`; Java sirve ese
contenido en producción, sin servidor Node.

## Documentación

- [Informe del Taller 11](docs/informes/Informe_Taller11_G6.md) ·
  [Diagrama de arquitectura](assets/capturas/Diagrama_Arquitectura_G6.png)
- [Contrato de la API G6](docs/contratos/CONTRATO-G6.md) ·
  [Contrato de PagaYa](docs/contratos/CONTRATO-PAGAYA.md) ·
  [Backlog del MVP](docs/BACKLOG_G6.md)
- [Guion de defensa](docs/guias/GUIA_DEFENSA_G6.md) ·
  [Guía del kit PagaYa](docs/guias/GUIA_KIT_DOCENTE.md)
- [Backend](apps/backend/README.md) ·
  [Frontend actual](apps/storefront/README.md) ·
  [Frontend original](apps/storefront-legacy/README.md)

## Seguridad

La API Key de PagaYa, la clave de base de datos y el PIN del CRM viven solo en
`apps/backend/tienda-g6.properties` (y en copias fuera del repositorio). No se
versionan ni se imprimen en los scripts. Si alguna clave llegó a compartirse,
debe rotarse en PagaYa aunque ya esté redactada en el historial de Git.
