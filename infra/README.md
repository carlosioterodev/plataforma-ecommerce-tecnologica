# Infraestructura local

| Ruta | Contenido |
| --- | --- |
| `docker-compose.yml` | Stack PostgreSQL 17 + PagaYa (API en `:8090`, BD en `:5433`). |
| `docker/` | `Dockerfile`, jar y drivers de PagaYa, app Billetera y SQL de inicialización. |
| `postgres/` | Cluster PostgreSQL portable de Windows (`data/`, `pgsql/`, `descarga/`) y scripts `.bat`. |

## Arranque recomendado (Docker)

Desde la raíz del repositorio:

```bash
cp .env.example .env          # una sola vez; ajusta valores locales
./scripts/arrancar-todo.sh
```

O directamente:

```bash
cd infra
docker compose --env-file ../.env up -d
```

Si no existe `.env`, Compose usa los valores por defecto del archivo.

## Binarios y secretos locales

Estos archivos son necesarios para arrancar, pero **no se versionan**:

- `infra/docker/pagaya-api.jar` y `infra/docker/lib/*.jar`
- `infra/docker/pagaya.properties` (copiar de `pagaya.properties.example`)
- `apps/pagaya-api/` (kit original del docente)
- `infra/postgres/data/`, `infra/postgres/pgsql/`, `infra/postgres/descarga/`

El SQL de datos de ejemplo incluye API Keys redactadas (`pya_<REDACTED>`).
Las claves reales se entregan fuera del repositorio.
