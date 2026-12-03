# 3. Historial de versiones: v1 (por IP) y v2 (por la red WiFi)

El proyecto tuvo dos arquitecturas. La v1 se conserva en [`historico/v1-conexion-por-ip/`](../historico/v1-conexion-por-ip/).

---

## 3.1 Versión 1 — "el ESP32 se conecta a la IP del teléfono"

```mermaid
flowchart LR
    subgraph v1 ["Versión 1"]
        E1["ESP32<br/>CLIENTE WebSocket"] -- "ws://IP_DEL_TELEFONO:8080<br/>(IP escrita en el sketch)" --> T1["Teléfono<br/>SERVIDOR WebSocket"]
        E1 -. "o por mDNS: busca _voltaje._tcp<br/>que anuncia el teléfono" .-> T1
        T1 -->|"{ok:true}"| E1
        E1 -- "2º cliente en el sketch" --> PC1["PC: netsh 8081 → adb 8090"] --> EMU1["Emulador :8080"]
    end
```

**Cómo se usaba**
1. Abrir la app → *Iniciar servidor* → la app mostraba `ws://192.168.x.x:8080/`.
2. Escribir esa IP en el sketch del ESP32 (`IP_TELEFONO`) y subirlo.
3. El ESP32 mandaba cada lectura y el teléfono respondía `{"ok":true}`.

**Archivos de la v1**
| Lado | Archivo |
|---|---|
| App | `VoltajeWebSocketServer.kt` (servidor), `NsdAnunciador.kt` (anuncio mDNS del teléfono), `IpUtils.kt` (IP del teléfono), `ServidorService.kt` (arranca el servidor) |
| ESP32 | `cliente_zmpt101b.ino` (sensor de voltaje AC real), `cliente_potenciometro.ino` (pruebas, 2 destinos) |

**Problemas encontrados en pruebas reales**
* En la red de la escuela la IP del teléfono cambiaba (192.168.5.135 → 192.168.25.27 → …) y había que
  reprogramar el ESP32.
* Con la pantalla apagada Android deja de anunciar mDNS: el ESP32 no encontraba al teléfono.
* Un solo destino por cliente WebSocket: para el emulador hubo que agregar otro cliente al firmware y un
  puente de puertos en la PC.
* Para que "cualquier persona" se conectara habría que cambiar el firmware cada vez.

## 3.2 Versión 2 — "todos se conectan al ESP32 por la red WiFi" (actual)

```mermaid
flowchart LR
    subgraph v2 ["Versión 2"]
        R(("Router / red WiFi"))
        E2["ESP32 sensor<br/>SERVIDOR :8080 + web :80<br/>se anuncia por mDNS"]
        T2a["Teléfono A"] & T2b["Teléfono B"] & EM2["Emulador (IP manual)"] & I2["ESP32 indicador"] & N2["Navegador"]
        E2 --- R
        T2a --- R
        T2b --- R
        EM2 --- R
        I2 --- R
        N2 --- R
        T2a -. "busca _voltaje._tcp y se conecta" .-> E2
    end
```

**Cómo se usa**
1. Encender el ESP32: se conecta a la WiFi conocida y se anuncia como `esp32-pot`.
2. En cualquier teléfono con la app: *Conectar al ESP32* (lo encuentra solo).
3. En cualquier navegador: `http://IP_DEL_ESP32/`.

## 3.3 Comparación

| Aspecto | v1 (por IP) | v2 (por la red WiFi) |
|---|---|---|
| Servidor WebSocket | Teléfono | ESP32 sensor |
| Quién conoce la IP de quién | El ESP32 debía conocer la IP del teléfono | Los clientes descubren al ESP32 por mDNS |
| Clientes por ESP32 | 1 por cada cliente programado en el sketch | Hasta 5 simultáneos, sin reprogramar |
| Si cambia la IP | Reprogramar el ESP32 | Nada (mDNS); solo el emulador usa IP manual |
| Página web | No | Sí, en el puerto 80 |
| Segundo ESP32 (indicador) | No | Sí, como cliente más |
| Respuesta a cada lectura | `{"ok":true}` del teléfono | Difusión del ESP32; los clientes no responden |
| Emulador | Puente `netsh portproxy` + `adb forward` | Conexión directa por IP |
| Redes WiFi | Una fija | Varias (`WiFiMulti`) |
| Lectura del potenciómetro | Promedio simple | Mediana recortada + anti-picos + EMA |

## 3.4 Cambios en el código de la app (v1 → v2)

| Archivo v1 | Archivo v2 | Cambio |
|---|---|---|
| `net/VoltajeWebSocketServer.kt` | `net/EspCliente.kt` | De servidor a cliente WebSocket |
| `net/NsdAnunciador.kt` | `net/NsdBuscador.kt` | De anunciarse a buscar al ESP32 |
| `net/IpUtils.kt` | — | Ya no hace falta mostrar la IP del teléfono |
| `service/ServidorService.kt` | `service/ServidorService.kt` | `arrancarServidor()` → `bucleConexion()` con reconexión; envío de comandos de alarma |
| `service/EstadoServidor.kt` | igual | `corriendo/iniciando/ip/puerto/clientes` → `activo/buscando/conectado/espDireccion` |
| `data/Ajustes.kt` | igual | `puerto` → `ipEsp32` + `puertoEsp32`; nuevos `tipoAlarma`, `melodiaAlarma` |
| `ui/PantallaEnVivo.kt` | igual | "Iniciar servidor" → "Conectar al ESP32" |
| `ui/PantallaAjustes.kt` | igual | Campo IP del ESP32; tarjeta "Alarma del indicador" |

## 3.5 Línea de tiempo

| Fecha | Cambio |
|---|---|
| 30/11/2026 | v1: app servidor + Room + MySQL (MariaDB). ESP32 cliente con ZMPT101B |
| 30/11/2026 | Pruebas con potenciómetro, LED PWM, varias redes WiFi, filtro anti-picos |
| 01/12/2026 | **v2**: ESP32 servidor, app cliente con mDNS |
| 01/12/2026 | Segundo ESP32 indicador (LED RGB + buzzer) |
| 01/12/2026 | Alarma configurable desde la app (5 tipos, melodías en solfeo/RTTTL) |
| 01/12/2026 | Página web servida por el ESP32 (WebSocket + respaldo HTTP) |
