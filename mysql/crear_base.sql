-- ============================================================
--  Voltaje ESP32 - base de datos MySQL / MariaDB
--  Ejecutar UNA vez en la PC servidor (phpMyAdmin > SQL, o
--  mysql -u root -p < crear_base.sql)
-- ============================================================

CREATE DATABASE IF NOT EXISTS voltaje_esp32
  CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

USE voltaje_esp32;

-- La app también crea esta tabla automáticamente si no existe.
CREATE TABLE IF NOT EXISTS lecturas (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  telefono_id  VARCHAR(40)  NOT NULL,          -- qué teléfono la envió
  id_local     BIGINT       NOT NULL,          -- id en la base del teléfono
  dispositivo  VARCHAR(40)  NOT NULL,          -- "id" que manda el ESP32 (o su IP)
  vrms         DECIMAL(8,2) NOT NULL,          -- voltaje RMS ya calibrado
  frecuencia   DECIMAL(6,2) NULL,              -- Hz, si el ESP32 la manda
  fecha        DATETIME(3)  NOT NULL,          -- hora local del teléfono
  timestamp_ms BIGINT       NOT NULL,          -- misma hora en milisegundos (epoch)
  recibido_en  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_origen (telefono_id, id_local),-- evita duplicados al reintentar
  KEY idx_fecha (fecha),
  KEY idx_dispositivo (dispositivo)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ------------------------------------------------------------
-- Usuario para la app (cambia la contraseña).
-- '%' permite conectarse desde cualquier equipo de la red local.
-- Puedes limitarlo a tu red, p. ej. 'voltaje'@'192.168.1.%'.
-- ------------------------------------------------------------

-- XAMPP / MariaDB:
CREATE USER IF NOT EXISTS 'voltaje'@'%' IDENTIFIED BY 'CambiaEstaClave123';

-- MySQL 8.0 (en lugar de la línea anterior). El driver de la app
-- necesita el método mysql_native_password:
-- CREATE USER IF NOT EXISTS 'voltaje'@'%' IDENTIFIED WITH mysql_native_password BY 'CambiaEstaClave123';

GRANT SELECT, INSERT, CREATE ON voltaje_esp32.* TO 'voltaje'@'%';
FLUSH PRIVILEGES;

-- Consultas útiles:
-- SELECT * FROM lecturas ORDER BY fecha DESC LIMIT 50;
-- SELECT DATE(fecha) dia, MIN(vrms), AVG(vrms), MAX(vrms), COUNT(*) FROM lecturas GROUP BY dia;
