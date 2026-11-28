# G6 TechStore

Monorepo de la tienda de tecnología del Grupo 6 para **Programación V (UNACHI)**:
catálogo con carrito, cuenta de cliente, inventario con stock reservado y pagos
con **PagaYa** (billetera simulada del docente). La página nunca llama a PagaYa:
solo habla con el backend Java, que es el único que conoce la API Key.

| Integrante | Rol |
| --- | --- |
| Carlos Otero | Backend/API, base de datos e integración con PagaYa |
| Enrique Lopez | Frontend (catálogo, carrito y modal de pago) |
| Aaron Perez | Frontend (catálogo, carrito y modal de pago) |

## Inicio rápido

```bash
cp .env.example .env                 # una sola vez; ajusta valores locales
./scripts/arrancar-todo.sh           # local: tienda :8085 + PagaYa :8090
./scripts/arrancar-todo.sh status    # contenedores, endpoints y PID
./scripts/arrancar-movil.sh --lan    # QR para probar desde el móvil
```

Antes del primer arranque, copia
`apps/backend/tienda-g6.properties.example` a `apps/backend/tienda-g6.properties`
y rellena la API Key y `admin.pin`. Ese archivo real y `.env` están ignorados
por Git. El PIN del CRM solo se valida en el servidor: el navegador recibe una
cookie `HttpOnly` opaca y nunca guarda el PIN.

- Tienda: <http://localhost:8085/>
- CRM de **solo lectura**: <http://localhost:8085/admin/>
- Cuenta de prueba PagaYa: `60000001` · PIN `1234`

Para la defensa en el puerto contratado:
`./scripts/arrancar-todo.sh --entrega --ip IP_DEL_DOCENTE`.
El listado completo de comandos está en [`docs/COMANDOS_G6.txt`](docs/COMANDOS_G6.txt).

## Estructura

```
apps/
├── backend/       Servidor Java 8 por capas (controller, service, repository, model)
│                  y export estático servido desde web/
├── pagaya-api/    Kit original del docente; solo local, ignorado por Git
└── storefront/    Frontend Next.js: catálogo, cuenta, pago y CRM /admin/
infra/
├── docker-compose.yml   PostgreSQL 17 + PagaYa
├── docker/              Dockerfile, jar, drivers, Billetera y SQL de inicialización
└── postgres/            Cluster PostgreSQL portable y scripts .bat (solo local)
docs/
├── architecture/  Diagrama y documento técnico
├── contracts/     Contrato de la API G6 y de PagaYa
├── guides/        Guion de defensa y guía del kit original
├── reports/       Informe y material del Taller 11
├── screenshots/   Evidencias del flujo y QR regenerable
├── BACKLOG_G6.md
└── COMANDOS_G6.txt
scripts/           Arranque, verificación de entrega y pruebas Playwright
tools/postman/     Colección para probar la API de PagaYa
.env.example       Plantilla de configuración local (copiar a .env)
.gitignore
```

El build de `apps/storefront` (`pnpm build`) genera `out/`, que
`scripts/arrancar-todo.sh` copia a `apps/backend/web`; Java sirve ese contenido
en producción, sin servidor Node. Los antiguos `storefront-legacy` y
`tienda-modelo` se eliminaron de `apps/` y permanecen recuperables en el
historial de Git.

## Documentación

- [Informe del Taller 11](docs/reports/Informe_Taller11_G6.md) ·
  [Diagrama de arquitectura](docs/architecture/Diagrama_Arquitectura_G6.png) ·
  [Documento técnico](docs/architecture/Documento_Tecnico_G6_PagaYa.pdf)
- [Contrato de la API G6](docs/contracts/CONTRATO-G6.md) ·
  [Contrato de PagaYa](docs/contracts/CONTRATO-PAGAYA.md) ·
  [Backlog del MVP](docs/BACKLOG_G6.md)
- [Guion de defensa](docs/guides/GUIA_DEFENSA_G6.md) ·
  [Guía del kit PagaYa](docs/guides/GUIA_KIT_DOCENTE.md)
- [Backend](apps/backend/README.md) · [Storefront](apps/storefront/README.md) ·
  [Infraestructura](infra/README.md)

## Seguridad

La API Key de PagaYa, la clave de base de datos y el PIN del CRM viven solo en
`apps/backend/tienda-g6.properties` y en `.env` (ambos ignorados), además de
copias fuera del repositorio. No se versionan ni se imprimen en los scripts.
Si alguna clave llegó a compartirse, debe rotarse en PagaYa aunque ya esté
redactada en el historial de Git.
