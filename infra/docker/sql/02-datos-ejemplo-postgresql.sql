-- =====================================================================
-- PagaYa · Datos de ejemplo (dinero ficticio) · PostgreSQL
--   psql -h localhost -U pagaya -d pagaya -f 02-datos-ejemplo-postgresql.sql
-- Se puede ejecutar más de una vez: no duplica registros.
-- =====================================================================

-- ---------- Comercios: uno por grupo + la Tienda Modelo del docente ----------
-- Entregue a cada grupo SOLO su api_key. Es un secreto del servidor del grupo.
INSERT INTO comercio (nombre, api_key, saldo, creado_en) VALUES
  ('Tienda Modelo',                 'pya_<REDACTED>', 0.00, now()),
  ('G1 Cafetería Universitaria',    'pya_<REDACTED>', 0.00, now()),
  ('G2 Parqueo',                    'pya_<REDACTED>', 0.00, now()),
  ('G3 Boletos para Eventos',       'pya_<REDACTED>', 0.00, now()),
  ('G4 Librería y Copias',          'pya_<REDACTED>', 0.00, now()),
  ('G5 Gimnasio',                   'pya_<REDACTED>', 0.00, now()),
  ('G6 Tienda de Tecnología',       'pya_<REDACTED>', 0.00, now())
ON CONFLICT (nombre) DO NOTHING;

-- ---------- Usuarios de prueba: PIN 1234, saldo inicial B/. 100.00 ----------
-- El pin_hash es SHA-256 de 'telefono:pin' (la API calcula lo mismo en Java);
-- aquí los hashes van precalculados para no depender de extensiones (pgcrypto).
-- Para agregar a sus estudiantes copie una línea y cambie nombre, teléfono y PIN.
INSERT INTO usuario (nombre, telefono, pin_hash, saldo, creado_en) VALUES
  ('Prof. Alexis Flores', '60000000', '086ab7d4467c6604fb799503887ccff0b80dce17affd8993155d5e8d0e65adf9', 100.00, now()),
  ('Ana Pérez',           '60000001', 'b867e17ec7b1e39d44e233d4682e8c15810ba8970002f1a692af9aff16a79bce', 100.00, now()),
  ('Luis Castillo',       '60000002', 'c3f64d7d71fa1ca460a49d694b0a8aea50b9bd84fc85bbbbc537b969b9dedd50', 100.00, now()),
  ('María Rodríguez',     '60000003', '9716b6fa1a6c6d6951b57ea8f737d1b347081f68a556a147c7a3f57565ebeaba', 100.00, now()),
  ('José Samudio',        '60000004', 'e52bb3a5b0f0a33dc5e94fb72b30624461a6e808609b837815697343c19c0269', 100.00, now()),
  ('Carla Moreno',        '60000005', '9737df40690d6763cf9886dcedb38cc17ac96be2f2a92c217b5a9578b5128203',  15.00, now())
ON CONFLICT (telefono) DO NOTHING;

-- Registra la recarga inicial de cada usuario que todavía no tiene movimientos,
-- para que el libro de movimientos explique todo el dinero que existe.
INSERT INTO movimiento (tipo, usuario_id, comercio_id, cobro_id, monto, fecha)
SELECT 'RECARGA', u.id, NULL, NULL, u.saldo, now()
FROM usuario u
WHERE u.saldo > 0
  AND NOT EXISTS (SELECT 1 FROM movimiento m WHERE m.usuario_id = u.id);
