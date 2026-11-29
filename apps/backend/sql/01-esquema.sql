-- =====================================================================
-- G6 TechStore · Paso 2: tablas del backend del grupo 6
-- Ejecutar conectado a la base TIENDA_G6 (no a la de PagaYa):
--   psql -h localhost -p 5433 -U pagaya -d tienda_g6 -f 01-esquema.sql
-- =====================================================================

-- Un pedido = un cobro en PagaYa. El estado del pedido ESPEJA el estado
-- del cobro (contrato PagaYa): PENDIENTE, PAGADO, RECHAZADO, ANULADO,
-- VENCIDO, REEMBOLSADO.
CREATE TABLE IF NOT EXISTS pedido (
    id           BIGSERIAL PRIMARY KEY,
    telefono     VARCHAR(8)  NOT NULL,
    nombre       VARCHAR(80) NOT NULL,
    descripcion  VARCHAR(120) NOT NULL,
    referencia   VARCHAR(40) NOT NULL,
    monto        NUMERIC(10,2) NOT NULL CHECK (monto > 0),
    detalle      VARCHAR(500),
    cobro_id     BIGINT,                       -- id del cobro en PagaYa
    estado       VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    creado_en    TIMESTAMP NOT NULL DEFAULT now(),
    vence_en     VARCHAR(25)                   -- "venceEn" que devuelve PagaYa
);

CREATE INDEX IF NOT EXISTS idx_pedido_cobro  ON pedido (cobro_id);
CREATE INDEX IF NOT EXISTS idx_pedido_estado ON pedido (estado);

-- ---------------------------------------------------------------------
-- Regla PROPIA del Grupo 6: inventario con stock reservado mientras el
-- cobro está PENDIENTE, devuelto si no se completa y alerta de stock bajo.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS producto (
    id            BIGSERIAL PRIMARY KEY,
    nombre        VARCHAR(80)   NOT NULL,
    marca         VARCHAR(40)   NOT NULL,
    precio        NUMERIC(10,2) NOT NULL CHECK (precio > 0),
    stock         INT           NOT NULL DEFAULT 0 CHECK (stock >= 0),       -- unidades físicas
    reservado     INT           NOT NULL DEFAULT 0 CHECK (reservado >= 0),   -- apartadas en cobros PENDIENTE
    umbral_alerta INT           NOT NULL DEFAULT 3,                         -- alerta de stock bajo
    rating        NUMERIC(2,1)  NOT NULL DEFAULT 4.5,
    categoria     VARCHAR(30)   NOT NULL,
    tipo          VARCHAR(20)   NOT NULL,
    CHECK (reservado <= stock)
);

CREATE TABLE IF NOT EXISTS linea_pedido (
    pedido_id       BIGINT        NOT NULL REFERENCES pedido(id) ON DELETE CASCADE,
    producto_id     BIGINT        NOT NULL REFERENCES producto(id),
    cantidad        INT           NOT NULL CHECK (cantidad > 0),
    precio_unitario NUMERIC(10,2) NOT NULL CHECK (precio_unitario > 0),
    PRIMARY KEY (pedido_id, producto_id)
);

CREATE INDEX IF NOT EXISTS idx_linea_producto ON linea_pedido (producto_id);

-- ---------------------------------------------------------------------
-- Registro de clientes de la tienda (el punto que faltaba en el MVP).
-- El PIN NUNCA se guarda en claro: se almacena su hash PBKDF2 y la sal
-- aleatoria usada para calcularlo (ver ClienteService.java).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS cliente (
    telefono   VARCHAR(8) PRIMARY KEY,              -- mismo celular que usa PagaYa
    nombre     VARCHAR(80)  NOT NULL,
    pin_hash   VARCHAR(64)  NOT NULL,               -- 32 bytes en hexadecimal
    salt       VARCHAR(32)  NOT NULL,               -- 16 bytes en hexadecimal
    creado_en  TIMESTAMP NOT NULL DEFAULT now()
);

-- Fase 2A: email en clientes y tabla de códigos OTP (verificación en dos pasos)
-- email es opcional y único: un cliente puede tenerlo o no; telefono sigue siendo PK.
ALTER TABLE cliente ADD COLUMN IF NOT EXISTS email VARCHAR(100);
CREATE UNIQUE INDEX IF NOT EXISTS idx_cliente_email ON cliente(email);

-- Códigos de un solo uso para verificación de identidad (OTP).
-- Nunca se almacena el código en claro: solo su hash PBKDF2-HMAC-SHA256 con sal.
CREATE TABLE IF NOT EXISTS otp_codigo (
    id         BIGSERIAL PRIMARY KEY,
    telefono   VARCHAR(8)   NOT NULL REFERENCES cliente(telefono) ON DELETE CASCADE,
    canal      VARCHAR(10)  NOT NULL CHECK (canal IN ('email', 'sms')),
    codigo_hash VARCHAR(64) NOT NULL,   -- 32 bytes en hexadecimal (PBKDF2 SHA-256)
    salt       VARCHAR(32)  NOT NULL,    -- 16 bytes en hexadecimal
    intentos   INT          NOT NULL DEFAULT 0 CHECK (intentos >= 0),
    expira_en  TIMESTAMP    NOT NULL,
    usado      BOOLEAN      NOT NULL DEFAULT FALSE,
    creado_en  TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_otp_telefono ON otp_codigo(telefono);
CREATE INDEX IF NOT EXISTS idx_otp_usado    ON otp_codigo(usado);
CREATE INDEX IF NOT EXISTS idx_otp_expira   ON otp_codigo(expira_en);

-- Poblar el catálogo después de este script: psql ... -f sql/02-inventario.sql

