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

-- Poblar el catálogo después de este script: psql ... -f sql/02-inventario.sql

