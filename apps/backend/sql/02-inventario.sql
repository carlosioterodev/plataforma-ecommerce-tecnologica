-- =====================================================================
-- G6 TechStore · Paso 3: inventario inicial (18 productos del catálogo)
-- Ejecutar sobre tienda_g6 DESPUÉS de 01-esquema.sql:
--   psql -h localhost -p 5433 -U pagaya -d tienda_g6 -f sql/02-inventario.sql
-- Es idempotente: ON CONFLICT (id) DO NOTHING no sobrescribe stock ya usado.
-- =====================================================================

INSERT INTO producto (id, nombre, marca, precio, stock, reservado, umbral_alerta, rating, categoria, tipo) VALUES
 (1,  'Galaxy A54 5G',       'Samsung',  219.00,  8, 0, 3, 4.6, 'celulares',       'celular'),
 (2,  'Redmi Note 13',       'Xiaomi',   145.00, 12, 0, 3, 4.4, 'celulares',       'celular'),
 (3,  'iPad 9.ª gen (10.2")','Apple',    299.00,  5, 0, 3, 4.8, 'celulares',       'tablet'),
 (4,  'Motorola Edge 40',    'Motorola', 189.00,  4, 0, 3, 4.3, 'celulares',       'celular'),
 (5,  'Pavilion 15',         'HP',       449.00,  6, 0, 3, 4.5, 'laptops',         'laptop'),
 (6,  'IdeaPad 3',           'Lenovo',   385.00,  7, 0, 3, 4.2, 'laptops',         'laptop'),
 (7,  'Inspiron 15',         'Dell',     425.00,  5, 0, 3, 4.4, 'laptops',         'laptop'),
 (8,  'VivoBook 15',         'ASUS',     410.00,  4, 0, 3, 4.3, 'laptops',         'laptop'),
 (9,  'Audífonos WH-CH520',  'Sony',      59.00, 15, 0, 3, 4.5, 'audio',           'diadema'),
 (10, 'Tune 510BT',          'JBL',       45.00, 18, 0, 3, 4.4, 'audio',           'diadema'),
 (11, 'Earbuds 2',           'Apple',    119.00,  9, 0, 3, 4.7, 'audio',           'earbuds'),
 (12, 'MX Master 3S',        'Logitech',  95.00, 10, 0, 3, 4.8, 'accesorios',      'mouse'),
 (13, 'Webcam C920 HD',      'Logitech',  68.00,  8, 0, 3, 4.6, 'accesorios',      'webcam'),
 (14, 'Monitor 24" FHD',     'Samsung',  139.00,  6, 0, 3, 4.5, 'accesorios',      'monitor'),
 (15, 'SSD NVMe 1TB',        'Kingston',  92.00, 14, 0, 3, 4.7, 'almacenamiento', 'ssd'),
 (16, 'USB 3.0 64GB',        'Kingston',  12.00, 40, 0, 3, 4.3, 'almacenamiento', 'usb'),
 (17, 'Mouse G203 RGB',      'Logitech',  35.00, 25, 0, 3, 4.6, 'gaming',          'mouse'),
 (18, 'Teclado K552 RGB',    'Redragon',  42.00, 20, 0, 3, 4.5, 'gaming',          'teclado')
ON CONFLICT (id) DO NOTHING;

SELECT setval(pg_get_serial_sequence('producto', 'id'), 18, true);

-- Fase 2A: email del cliente de prueba (60000001 / Ana Perez)
UPDATE cliente SET email = 'ana.perez@test.pa' WHERE telefono = '60000001';
