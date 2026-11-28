# Kit PagaYa · Programación V · Patrón Cliente-Servidor

**PagaYa** es una billetera digital **simulada**: el docente la ejecuta como servidor y cada grupo construye un negocio que cobra con ella. El dinero es ficticio. Todo está en **Java 8 sin Maven**, con base de datos **MariaDB o MySQL**.

## Entregables del Grupo 6 — G6 TechStore

| Integrante | Rol |
| --- | --- |
| Carlos Otero | Backend/API, base de datos e integración con PagaYa |
| Enrique Lopez | Frontend (catálogo, carrito y modal de pago) |
| Aaron Perez | Frontend (catálogo, carrito y modal de pago) |

- [Informe del Taller 11](Informe_Taller11_G6.md) · [Diagrama](capturas/Diagrama_Arquitectura_G6.png)
- [Contrato de nuestra API y llamadas a PagaYa](CONTRATO-G6.md) · [Backlog del MVP](BACKLOG_G6.md)
- [Backend y instrucciones de ejecución](g6-backend/README.md) · [Frontend actual (Next.js)](g6-frontend-next/README.md) · [Frontend original](g6-frontend/README.md)
- Configuración: copiar `g6-backend/tienda-g6.properties.example` a
  `g6-backend/tienda-g6.properties` y rellenar la API Key y `admin.pin`. El archivo real NO se versiona.
- Regla propia: inventario con stock reservado mientras espera el pago, devuelto si no se
  completa, y alerta de stock bajo (`GET /api/productos`).
- Cuenta de la tienda: «Crear cuenta / Iniciar sesión» está en la cabecera (siempre visible);
  el modal permite registrarse (`POST /api/clientes`) o entrar (`POST /api/clientes/login`).
  El PIN se guarda hasheado (PBKDF2 + sal) y el navegador solo recuerda nombre y teléfono.
  Hace falta cuenta activa para pagar. El alta de usuarios de PagaYa sigue siendo
  administrativa (`X-Admin-Key`).
- CRM de **solo lectura** en `http://localhost:8085/admin/` (enlace «Admin» en la
  cabecera): KPIs de ventas, pedidos, clientes e inventario con búsqueda y filtros.
  Acceso con PIN configurado solo en el servidor (`admin.pin`); el navegador recibe
  una cookie HttpOnly opaca y nunca guarda el PIN. Ver [COMANDOS_G6.txt](COMANDOS_G6.txt).

## Acceso desde el móvil (G6)

Con el backend arriba (`./scripts/arrancar-todo.sh`):

```bash
./scripts/arrancar-movil.sh            # ngrok: URL pública HTTPS + QR
./scripts/arrancar-movil.sh --lan      # IP del Wi-Fi + QR, sin túnel
./scripts/arrancar-movil.sh status
./scripts/arrancar-movil.sh stop
```

El QR queda en `capturas/QR_Tienda_G6.png` y se regenera en cada arranque porque la URL gratuita de ngrok cambia. El túnel publica un dominio `*.ngrok-free.dev` (o `*.ngrok-free.app` en cuentas antiguas); el script valida la URL contra la API local de ngrok/el log antes de generar el QR, para no repetir el error de apuntar a `update.ngrok-agent.com`. La web usa rutas relativas `/api/...` (mismo origen), por eso funciona igual en `localhost`, en la IP de la red y detrás del túnel. ngrok pide un authtoken gratuito que se guarda en `~/.config/ngrok/ngrok.yml`, nunca en el repo.

El resto de este README documenta el kit original del docente.

```
pagaya-api/        Servidor del docente: API REST + app Billetera + base de datos
  sql/             01-esquema.sql y 02-datos-ejemplo.sql
  lib/             Driver JDBC (MariaDB Connector/J 2.7.6, sirve también para MySQL)
  web/             App Billetera (http://IP:8080/billetera)
tienda-modelo/     Comercio de ejemplo: servidor Java 8 + página web. Es la PLANTILLA de cada grupo
postman/           Colección para probar todos los endpoints
CONTRATO-PAGAYA.md Contrato de la API: rutas, JSON, estados, reglas y errores
```

## 1. Instalar la base de datos (una sola vez, computadora del docente)

1. Instale **MariaDB** (recomendado, <https://mariadb.org/download>) o **MySQL 8** con su clave de `root`.
2. Cree la base y el usuario de la aplicación:

   ```bash
   cd pagaya-api/sql
   mysql -u root -p < 01-esquema.sql
   mysql -u root -p < 02-datos-ejemplo.sql
   ```

   También puede abrir los dos archivos en HeidiSQL o MySQL Workbench y ejecutarlos en ese orden.
3. Verifique: `mysql -u pagaya -ppagaya2026 pagaya -e "select nombre, saldo from usuario"`

**Con MySQL 8**, en `pagaya.properties` use `db.url=jdbc:mariadb://localhost:3306/pagaya?allowPublicKeyRetrieval=true`. Se probó con MariaDB 10.11; con MySQL 8 debería funcionar, pero no se probó en este entorno.

## 2. Encender PagaYa

1. Edite `pagaya-api/pagaya.properties` y **cambie `admin.clave`**.
2. Ejecute `iniciar-pagaya.bat` (Windows) o `java -jar pagaya-api.jar` dentro de `pagaya-api`.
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

## 4. Probar la Tienda Modelo

```bash
cd tienda-modelo
java -jar tienda-modelo.jar          # lee tienda.properties: puerto 8081 y URL de PagaYa
```

Abra `http://localhost:8081`, agregue productos, escriba `60000001` y pulse **Pagar con PagaYa**. En otra pestaña abra `http://localhost:8080/billetera`, ingrese con `60000001` y PIN `1234` y pague. La tienda detecta el pago sola en unos 3 segundos.

## 5. Arquitectura

PagaYa (servidor del docente):

| Capa | Paquete | Responsabilidad |
| --- | --- | --- |
| Presentación | `controller`, `http` | Rutas, autenticación (API Key, PIN, clave admin), formato JSON, códigos HTTP |
| Negocio | `service` | Reglas del dinero, estados del cobro, idempotencia, transacciones |
| Datos | `repository` | SQL con JDBC y `PreparedStatement` sobre MariaDB/MySQL |

Tienda Modelo (servidor de un grupo, que también es **cliente** de PagaYa):

| Capa | Paquete | Responsabilidad |
| --- | --- | --- |
| Presentación | `controller` + `web/index.html` | API propia de la tienda y su página |
| Negocio | `service.PedidoService` | Reglas propias (stock) + coordinación del pago |
| Integración | `integracion.PagaYaCliente` | Única clase que habla con PagaYa; guarda la API Key |
| Datos | `repository` | En memoria (cada grupo lo pasa a MySQL/MariaDB) |

**Orden sugerido de lectura:** `PagaYaApi.java` → `ComercioController.java` → `CobroService.java` → `BilleteraService.aprobar()` → `CobroRepository.java`. En la tienda: `TiendaModelo.java` → `PedidoService.java` → `PagaYaCliente.java`.

## 6. Pruebas realizadas en este kit

Probado con MariaDB 10.11 y compilado con destino Java 8:

- Flujo completo: tienda web → servidor de la tienda → PagaYa → billetera → la tienda detecta el pago.
- Todos los códigos de error del contrato, incluido el 503 con la base de datos apagada y la recuperación al encenderla.
- **Concurrencia:** 20 aprobaciones simultáneas del mismo cobro → 1 éxito y 19 × 409. Diez cobros de B/. 4 aprobados a la vez con B/. 15 de saldo → solo 3 pasan y el saldo nunca queda negativo. Diez creaciones con la misma Idempotency-Key → 1 cobro.
- **Integridad:** `GET /api/admin/resumen` → `dineroCuadra: true` después de todas las pruebas.

## 7. Recompilar

`compilar.bat` / `compilar.sh` en cada carpeta (requiere JDK 8 o superior).
