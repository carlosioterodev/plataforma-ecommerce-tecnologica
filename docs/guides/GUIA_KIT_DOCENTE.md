# Guía del kit PagaYa (documentación original del docente)

```
apps/pagaya-api/    Servidor del docente: API REST + app Billetera + base de datos (solo local)
apps/backend/       Servidor G6: capas controller/service/repository + export estático
apps/storefront/    Storefront Next.js con catálogo, cuenta, pago y CRM de solo lectura
infra/              Docker Compose de PostgreSQL + PagaYa y cluster PostgreSQL portable
tools/postman/      Colección para probar todos los endpoints
docs/contracts/     Contrato de la API de PagaYa y del backend G6
```

## 1. Instalar la base de datos (una sola vez, computadora del docente)

1. Instale **MariaDB** (recomendado, <https://mariadb.org/download>) o **MySQL 8** con su clave de `root`.
2. Cree la base y el usuario de la aplicación:

   ```bash
   cd apps/pagaya-api/sql
   mysql -u root -p < 01-esquema.sql
   mysql -u root -p < 02-datos-ejemplo.sql
   ```

   También puede abrir los dos archivos en HeidiSQL o MySQL Workbench y ejecutarlos en ese orden.
3. Verifique: `mysql -u pagaya -p pagaya -e "select nombre, saldo from usuario"` (la clave la da el docente)

**Con MySQL 8**, en `pagaya.properties` use `db.url=jdbc:mariadb://localhost:3306/pagaya?allowPublicKeyRetrieval=true`. Se probó con MariaDB 10.11; con MySQL 8 debería funcionar, pero no se probó en este entorno.

## 2. Encender PagaYa

1. Edite `apps/pagaya-api/pagaya.properties` y **cambie `admin.clave`**.
2. Ejecute `iniciar-pagaya.bat` (Windows) o `java -jar pagaya-api.jar` dentro de `apps/pagaya-api`.
3. La consola muestra la dirección que debe compartir con los grupos, por ejemplo `http://192.168.1.10:8080`, y registra cada petición:

   ```
   08:15:02 POST    /api/cobros                       -> 201 (12 ms)
   08:15:20 POST    /api/billetera/cobros/1/aprobar   -> 200 (9 ms)
   ```

Si los grupos no se conectan: misma red, puerto 8080 y el firewall de Windows debe permitir Java en redes privadas.

## 3. Datos de prueba

| Cuenta | Teléfono | PIN | Saldo |
| --- | --- | --- | --- |
| Prof. Alexis Flores | 60000000 | 1234 | B/. 100.00 |
| Ana Pérez · Luis Castillo · María Rodríguez · José Samudio | 60000001 a 60000004 | 1234 | B/. 100.00 |
| Carla Moreno (para probar saldo insuficiente) | 60000005 | 1234 | B/. 15.00 |

Cada grupo recibe **solo** la API Key de su comercio (están en `02-datos-ejemplo.sql`). Para crear la cuenta de cada estudiante, use `POST /api/admin/usuarios` (Postman) o copie una línea del archivo SQL.

## 4. Probar el comercio del Grupo 6

La plantilla `tienda-modelo` del kit original ya no forma parte del monorepo
(se conserva en el historial de Git). El flujo equivalente se prueba con
`apps/backend`, que sirve el storefront compilado:

```bash
./scripts/arrancar-todo.sh           # PostgreSQL + PagaYa + build + backend en :8085
```

Abra `http://localhost:8085`, entre con **CUENTA G6** en la cabecera (o cree una cuenta
pública con nombre, teléfono, correo y PIN y verifique el OTP), elija productos y pulse
**Pagar con PagaYa**. En otra pestaña abra `http://localhost:8090/billetera`, ingrese con
`60000001` y PIN `1234` y pague. El backend detecta el pago solo en unos 3 segundos y
el portal **Mi Cuenta** permite ver la factura digital con ITBMS 7 %.

## 5. Arquitectura

PagaYa (servidor del docente):

| Capa | Paquete | Responsabilidad |
| --- | --- | --- |
| Presentación | `controller`, `http` | Rutas, autenticación (API Key, PIN, clave admin), formato JSON, códigos HTTP |
| Negocio | `service` | Reglas del dinero, estados del cobro, idempotencia, transacciones |
| Datos | `repository` | SQL con JDBC y `PreparedStatement` sobre MariaDB/MySQL |

Tienda del Grupo 6 (servidor del comercio, que también es **cliente** de PagaYa):

| Capa | Clases | Responsabilidad |
| --- | --- | --- |
| Vista | `apps/storefront` (export en `apps/backend/web/`) | Storefront Next.js estático; solo llama a `/api/*` del mismo origen, nunca a PagaYa. |
| Presentación | `PedidoController`, `ClienteController`, `AdminController`, `http/` | API propia, CORS, sesiones, validación y errores JSON. |
| Negocio | `service.PedidoService`, `ClienteService`, `OtpService` | Stock reservado, pin PBKDF2(120000), OTP, idempotencia y estados del pedido. |
| Integración | `integracion.PagaYaCliente`, `ErrorPagaYa` | Única clase que habla con PagaYa; lee la API Key de `tienda-g6.properties`. |
| Datos | `repository.PedidoRepository`, `InventarioRepository`, `ClienteRepository`, `OtpRepository` | JDBC/`PreparedStatement` sobre PostgreSQL `tienda_g6`. |

**Orden sugerido de lectura:** `PagaYaApi.java` → `ComercioController.java` → `CobroService.java` → `BilleteraService.aprobar()` → `CobroRepository.java`. En la tienda: `TiendaG6.java` → `PedidoController.java` → `PedidoService.java` → `PagaYaCliente.java` → `PedidoRepository.java`. Guía completa en [`../architecture/DIAGRAMA_ARQUITECTURA_G6.md`](../architecture/DIAGRAMA_ARQUITECTURA_G6.md).

## 6. Pruebas realizadas en este kit

Probado con MariaDB 10.11 y compilado con destino Java 8:

- Flujo completo: tienda web → servidor de la tienda → PagaYa → billetera → la tienda detecta el pago.
- Todos los códigos de error del contrato, incluido el 503 con la base de datos apagada y la recuperación al encenderla.
- **Concurrencia:** 20 aprobaciones simultáneas del mismo cobro → 1 éxito y 19 × 409. Diez cobros de B/. 4 aprobados a la vez con B/. 15 de saldo → solo 3 pasan y el saldo nunca queda negativo. Diez creaciones con la misma Idempotency-Key → 1 cobro.
- **Integridad:** `GET /api/admin/resumen` → `dineroCuadra: true` después de todas las pruebas.

## 7. Recompilar

`compilar.bat` / `compilar.sh` en cada carpeta (requiere JDK 8 o superior).
