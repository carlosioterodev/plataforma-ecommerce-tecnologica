# Infraestructura local · G6 TechStore

**Programación V - PROG 309, Grupo G6 — Tienda de Tecnología** · UNACHI ·
Equipo: Carlos Otero (backend/BD/PagaYa) · Enrique Lopez y Aaron Perez (frontend).

| Ruta | Contenido |
| --- | --- |
| `docker-compose.yml` | Stack PostgreSQL 17 (BD en `:5433`) + PagaYa (API y Billetera en `:8090`). |
| `docker/` | `Dockerfile`, jar y drivers de PagaYa, app Billetera y SQL de inicialización. |
| `postgres/` | Cluster PostgreSQL portable de Windows (`data/`, `pgsql/`, `descarga/`) y scripts `.bat`. |
| `../apps/backend/sql/` | Scripts de la tienda: `00-crear-base.sql`, `01-esquema.sql`, `02-inventario.sql`. |

El backend Java se ejecuta fuera de Docker (`:8085` en local, `:8081` en entrega) y
sirve el export estático de Next.js desde `apps/backend/web/`. Los tres eslabones son:
Storefront → Backend Java 8 (`controller → service → integracion → repository`) →
PostgreSQL `tienda_g6` y la API externa de PagaYa. El navegador **nunca** habla con
PagaYa; la API Key está solo en `apps/backend/tienda-g6.properties` (ignorado por Git,
plantilla `.example` incluida).

## Arranque recomendado (Docker + stack completo)

Desde la raíz del repositorio:

```bash
cp .env.example .env          # una sola vez; ajusta valores locales
./scripts/arrancar-todo.sh
```

El script levanta PostgreSQL y PagaYa, crea y siembra la base, compila el frontend,
compila el jar con JDK 8 y arranca el backend en `:8085`.

O directamente solo los contenedores:

```bash
cd infra
docker compose --env-file ../.env up -d
```

Si no existe `.env`, Compose usa los valores por defecto del archivo.
`./scripts/arrancar-todo.sh status` muestra contenedores, endpoints y PID;
`stop` apaga sin borrar datos; `reset` deja 0 pedidos y 18 productos con `reservado=0`.

## Crear y sembrar la base de la tienda (una sola vez)

Los scripts son idempotentes y se pueden repetir sin perder pedidos:

```bash
docker exec -i pagaya-db psql -U pagaya -d pagaya -f - < apps/backend/sql/00-crear-base.sql
docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < apps/backend/sql/01-esquema.sql
docker exec -i pagaya-db psql -U pagaya -d tienda_g6 -f - < apps/backend/sql/02-inventario.sql
```

Crean `producto`, `cliente` (con `email`), `pedido`, `linea_pedido` y `otp_codigo`, y
cargan 18 productos. Esquema y relaciones:
[`docs/architecture/MODELO_DATOS_G6.md`](../docs/architecture/MODELO_DATOS_G6.md).

## Binarios y secretos locales

Estos archivos son necesarios para arrancar, pero **no se versionan**:

- `infra/docker/pagaya-api.jar` y `infra/docker/lib/*.jar`
- `infra/docker/pagaya.properties` (copiar de `pagaya.properties.example`)
- `apps/pagaya-api/` (kit original del docente)
- `apps/backend/tienda-g6.properties` (copiar de `tienda-g6.properties.example`)
- `.env`
- `infra/postgres/data/`, `infra/postgres/pgsql/`, `infra/postgres/descarga/`

El SQL de datos de ejemplo incluye API Keys redactadas (`pya_<REDACTED>`).
Las claves reales se entregan fuera del repositorio y no se imprimen en los scripts.
`/api/salud` solo publica `pagayaUrl` y el booleano `apiKeyConfigurada`.

## Switch exprés a la PagaYa del docente

```bash
./scripts/arrancar-todo.sh --pagaya-url "<URL>" --pagaya-key "<KEY>"
./scripts/arrancar-todo.sh --pagaya-url http://localhost:8090   # volver al local
```

Solo reescribe la URL/clave y reinicia el jar Java (~2 s): no levanta Docker, no borra
la base ni reconstruye el frontend. Ver detalle en
[`docs/COMANDOS_G6.txt`](../docs/COMANDOS_G6.txt).
