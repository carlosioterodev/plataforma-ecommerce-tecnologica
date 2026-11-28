-- =====================================================================
-- PagaYa · Billetera digital SIMULADA para Programación V (UNACHI)
-- Esquema para PostgreSQL 13+ · Versión portada del original MariaDB
-- Ejecutar conectado a la base 'pagaya' con un usuario administrador:
--   psql -h localhost -U pagaya -d pagaya -f 01-esquema-postgresql.sql
-- =====================================================================

-- Cuentas de las personas (estudiantes y docente) que pagan desde la billetera
CREATE TABLE IF NOT EXISTS usuario (
  id                 BIGINT         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  nombre             VARCHAR(80)    NOT NULL,
  telefono           CHAR(8)        NOT NULL,             -- 8 dígitos, empieza con 6 (ej. 60000001)
  pin_hash           CHAR(64)       NOT NULL,             -- SHA-256 de 'telefono:pin', nunca el PIN
  saldo              NUMERIC(12,2)  NOT NULL DEFAULT 0.00,
  intentos_fallidos  INT            NOT NULL DEFAULT 0,
  bloqueado_hasta    TIMESTAMP      NULL,
  creado_en          TIMESTAMP      NOT NULL,
  CONSTRAINT uk_usuario_telefono UNIQUE (telefono)
);

-- Negocios que cobran (cada grupo de estudiantes es un comercio)
CREATE TABLE IF NOT EXISTS comercio (
  id         BIGINT         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  nombre     VARCHAR(80)    NOT NULL,
  api_key    VARCHAR(64)    NOT NULL,                    -- secreto: solo lo conoce el SERVIDOR del comercio
  saldo      NUMERIC(12,2)  NOT NULL DEFAULT 0.00,
  creado_en  TIMESTAMP      NOT NULL,
  CONSTRAINT uk_comercio_nombre  UNIQUE (nombre),
  CONSTRAINT uk_comercio_api_key UNIQUE (api_key)
);

-- Solicitud de pago que un comercio envía al teléfono de un usuario
CREATE TABLE IF NOT EXISTS cobro (
  id                BIGINT         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  comercio_id       BIGINT         NOT NULL,
  usuario_id        BIGINT         NOT NULL,
  monto             NUMERIC(10,2)  NOT NULL,
  descripcion       VARCHAR(120)   NOT NULL,
  referencia        VARCHAR(40)    NOT NULL,             -- número de pedido en el sistema del comercio
  estado            VARCHAR(12)    NOT NULL,             -- PENDIENTE, PAGADO, RECHAZADO, ANULADO, VENCIDO, REEMBOLSADO
  idempotency_key   VARCHAR(64)    NULL,
  creado_en         TIMESTAMP      NOT NULL,
  vence_en          TIMESTAMP      NOT NULL,
  actualizado_en    TIMESTAMP      NOT NULL,
  CONSTRAINT uk_cobro_idempotencia UNIQUE (comercio_id, idempotency_key),
  CONSTRAINT fk_cobro_comercio FOREIGN KEY (comercio_id) REFERENCES comercio (id),
  CONSTRAINT fk_cobro_usuario  FOREIGN KEY (usuario_id)  REFERENCES usuario (id)
);
CREATE INDEX IF NOT EXISTS ix_cobro_usuario_estado  ON cobro (usuario_id, estado);
CREATE INDEX IF NOT EXISTS ix_cobro_comercio_estado ON cobro (comercio_id, estado);

-- Libro de movimientos: cada vez que el dinero se mueve queda una fila (nunca se borra)
CREATE TABLE IF NOT EXISTS movimiento (
  id           BIGINT         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tipo         VARCHAR(12)    NOT NULL,                  -- RECARGA, PAGO, REEMBOLSO
  usuario_id   BIGINT         NOT NULL,
  comercio_id  BIGINT         NULL,
  cobro_id     BIGINT         NULL,
  monto        NUMERIC(10,2)  NOT NULL,
  fecha        TIMESTAMP      NOT NULL,
  CONSTRAINT fk_mov_usuario  FOREIGN KEY (usuario_id)  REFERENCES usuario (id),
  CONSTRAINT fk_mov_comercio FOREIGN KEY (comercio_id) REFERENCES comercio (id),
  CONSTRAINT fk_mov_cobro    FOREIGN KEY (cobro_id)    REFERENCES cobro (id)
);
CREATE INDEX IF NOT EXISTS ix_mov_usuario  ON movimiento (usuario_id, fecha);
CREATE INDEX IF NOT EXISTS ix_mov_comercio ON movimiento (comercio_id, fecha);
