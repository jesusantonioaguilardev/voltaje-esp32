# 7. Base de datos y protocolo de comunicación

---

## 7.1 Base local del teléfono (Room / SQLite) — `voltaje.db`, tabla `lecturas`

| Columna | Tipo | Descripción |
|---|---|---|
| `id` | INTEGER PK autoincremental | Identificador local |
| `timestamp` | INTEGER | Hora del teléfono al recibir (ms epoch) |
| `dispositivo` | TEXT | `id` del ESP32 (`esp32-pot`) o su IP |
| `vrms` | REAL | Voltaje ya multiplicado por el factor de calibración |
| `frecuencia` | REAL, nulo | Hz (solo con ZMPT101B) |
| `sincronizada` | INTEGER 0/1 | 1 cuando ya se insertó en MySQL |

Índices: `timestamp`, `dispositivo`, `sincronizada`. Funciona como **cola**: lo que no se ha enviado a MySQL
se queda con `sincronizada = 0`.

## 7.2 Base central (MariaDB / MySQL) — `voltaje_esp32.lecturas`

Script: [`mysql/crear_base.sql`](../mysql/crear_base.sql) (la app también crea la tabla si no existe).

| Columna | Tipo | Descripción |
|---|---|---|
| `id` | BIGINT AUTO_INCREMENT PK | Id en el servidor |
| `telefono_id` | VARCHAR(40) | Teléfono que la envió (`tel-xxxxxxxx`) |
| `id_local` | BIGINT | `id` en el teléfono |
| `dispositivo` | VARCHAR(40) | Nombre del ESP32 |
| `vrms` | DECIMAL(8,2) | Voltaje |
| `frecuencia` | DECIMAL(6,2) nulo | Hz |
| `fecha` | DATETIME(3) | Hora local del teléfono con milisegundos |
| `timestamp_ms` | BIGINT | Misma hora en ms epoch |
| `recibido_en` | TIMESTAMP | Hora del servidor |

* `UNIQUE (telefono_id, id_local)` + `INSERT IGNORE` → reintentar no duplica.
* Índices en `fecha` y `dispositivo`.
* Usuario `voltaje`@`%` con permisos `SELECT, INSERT, CREATE` solo sobre `voltaje_esp32`.
* `mysql/configurar_usuarios.ps1` pone contraseña a `root`, elimina `root@'%'` y crea `voltaje`
  (las contraseñas se escriben ocultas y no se guardan).

Consultas útiles:
```sql
SELECT * FROM lecturas ORDER BY fecha DESC LIMIT 50;
SELECT DATE(fecha) dia, MIN(vrms), AVG(vrms), MAX(vrms), COUNT(*) FROM lecturas GROUP BY dia;
SELECT * FROM lecturas WHERE vrms NOT BETWEEN 110 AND 135 ORDER BY fecha DESC;
```

---

## 7.3 Protocolo WebSocket (v2)

* Servidor: ESP32 sensor, `ws://IP:8080/`. Clientes: apps, indicador, página web (máx. 5).
* Texto JSON, un mensaje por evento. Heartbeat (ping/pong) cada 15 s.

### Mensajes del ESP32 → clientes
| Mensaje | Cuándo |
|---|---|
| `{"id":"esp32-pot","vrms":125.88,"pos":64,"apps":3}` | Cada segundo a todos, y uno inmediato al conectarse |
| `{"cmd":"alarma","tipo":N,"melodia":"…"}` | Reenvío de una configuración de alarma (y al conectarse si ya hay una) |
| `{"cmd":"probar"}` | Reenvío de la orden de probar la alarma |

Campos de lectura: `vrms` (obligatorio, también se aceptan `v`, `voltaje`, `voltage`), `pos` (0–100 %),
`apps` (clientes conectados), `freq` (opcional), `id` (opcional).

### Mensajes de un cliente → ESP32
| Mensaje | Efecto |
|---|---|
| `{"cmd":"alarma","tipo":0..4,"melodia":"texto"}` | El sensor lo guarda y lo reenvía; el indicador lo aplica y lo guarda en NVS |
| `{"cmd":"probar"}` | El indicador suena 6 s |

`tipo`: 0 Sirena · 1 Pitido intermitente · 2 Melodía de aviso · 3 Melodía personalizada · 4 Solo LED.

### Protocolo v1 (histórico)
El ESP32 mandaba la lectura al teléfono (servidor) y el teléfono respondía `{"ok":true}` o
`{"ok":false,"error":"formato"}`; al conectarse, `{"ok":true,"msg":"conectado"}`.

## 7.4 Descubrimiento en la red (mDNS)
| Servicio | Lo anuncia | Lo busca |
|---|---|---|
| `_voltaje._tcp` puerto 8080 | ESP32 sensor (`MDNS.addService`) | App (`NsdBuscador`), indicador (`MDNS.queryService`) |
| `_http._tcp` puerto 80 | ESP32 sensor | Navegadores con soporte mDNS |
| Host `esp32-pot.local` | ESP32 sensor | Cualquier equipo (Windows/macOS) |

## 7.5 Puertos usados
| Puerto | Protocolo | Dónde |
|---|---|---|
| 80 | HTTP | ESP32 sensor (página y API) |
| 8080 | WebSocket | ESP32 sensor |
| 3306 | MySQL | PC con MariaDB (firewall: solo red local) |
| 5353 | mDNS (UDP multicast) | Todos |
