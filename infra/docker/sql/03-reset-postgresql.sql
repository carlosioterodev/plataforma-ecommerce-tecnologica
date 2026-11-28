-- =====================================================================
-- PagaYa · Reset de datos de prueba para PostgreSQL
--   Borra cobros y movimientos y devuelve los saldos al estado inicial
--   (Ana/Luis/María/José: 100.00 · Carla: 15.00 · comercios: 0.00)
--   psql -h localhost -U pagaya -d pagaya -f 03-reset-postgresql.sql
-- =====================================================================

TRUNCATE TABLE movimiento RESTART IDENTITY CASCADE;
TRUNCATE TABLE cobro     RESTART IDENTITY CASCADE;

UPDATE usuario SET saldo = 100.00, intentos_fallidos = 0, bloqueado_hasta = NULL
WHERE telefono IN ('60000000','60000001','60000002','60000003','60000004');

UPDATE usuario SET saldo =  15.00, intentos_fallidos = 0, bloqueado_hasta = NULL
WHERE telefono = '60000005';

UPDATE comercio SET saldo = 0.00;

INSERT INTO movimiento (tipo, usuario_id, comercio_id, cobro_id, monto, fecha)
SELECT 'RECARGA', u.id, NULL, NULL, u.saldo, now()
FROM usuario u
WHERE u.saldo > 0
  AND NOT EXISTS (SELECT 1 FROM movimiento m WHERE m.usuario_id = u.id);
