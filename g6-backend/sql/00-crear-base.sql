-- =====================================================================
-- G6 TechStore · Paso 1 (una sola vez): crear la base de datos de la tienda
-- Ejecutar conectado a la instancia de PostgreSQL (host localhost, puerto 5433
-- en el Docker; la base PAGAYA es otra y ya la crea el docker-compose).
--   psql -h localhost -p 5433 -U pagaya -d pagaya -f 00-crear-base.sql
-- =====================================================================
CREATE DATABASE tienda_g6;
