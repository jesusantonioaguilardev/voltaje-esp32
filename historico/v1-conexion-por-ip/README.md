# Versión 1 — conexión por IP (histórica)

Esta carpeta guarda el código de la **primera versión** del sistema, como referencia para comparar con la
versión actual. **No se compila** con la app actual: los archivos de `app/` aquí son copias de cómo estaban
esas clases en la v1.

> Diferencias completas y diagramas: [`docs/03-versiones.md`](../../docs/03-versiones.md)

## Cómo funcionaba

```mermaid
flowchart LR
    ESP["ESP32 (cliente WebSocket)"] -- "ws://IP_DEL_TELEFONO:8080" --> TEL["Teléfono (servidor WebSocket)"]
    TEL --> ROOM[("Room / SQLite")]
    TEL -- JDBC --> MY[("MySQL / MariaDB")]
```

* El **teléfono era el servidor**: la app abría el puerto 8080 y mostraba su IP en pantalla.
* El **ESP32 era el cliente**: había que escribir la IP del teléfono en el sketch (`IP_TELEFONO`).
  El teléfono también se anunciaba por mDNS (`_voltaje._tcp`) para que el ESP32 lo encontrara.
* Solo **un teléfono** podía recibir los datos de cada ESP32. Para mandar a un segundo destino (el emulador)
  había que agregar otro cliente en el sketch y un puente en la PC (`netsh portproxy` 8081 → adb 8090 → 8080).
* Cada vez que la red le daba otra IP al teléfono, el ESP32 dejaba de encontrarlo.

## Archivos

| Archivo | Qué era |
|---|---|
| `app/VoltajeWebSocketServer.kt` | Servidor WebSocket del teléfono (Java-WebSocket). Respondía `{"ok":true}` a cada lectura |
| `app/NsdAnunciador.kt` | Anunciaba el teléfono en la red como `_voltaje._tcp` |
| `app/IpUtils.kt` | Obtenía la IP WiFi del teléfono para mostrarla |
| `app/ServidorService.kt` | Servicio en primer plano: arrancaba el servidor, guardaba en Room y sincronizaba MySQL |
| `esp32/cliente_zmpt101b/` | Primer sketch: ESP32 + sensor **ZMPT101B** (voltaje AC real) como cliente. Calcula Vrms verdadero y frecuencia |
| `esp32/cliente_potenciometro/` | Sketch de pruebas con **potenciómetro** y LED, cliente de **dos** destinos a la vez (teléfono + emulador), con varias redes WiFi y filtro anti-picos |

## Por qué se cambió

| Problema en la v1 | Solución en la v2 |
|---|---|
| La IP del teléfono cambia (DHCP) y el ESP32 la tenía escrita en el código | El ESP32 es el servidor y se anuncia; la app lo encuentra sola |
| Solo un teléfono por ESP32 | Hasta 5 clientes a la vez (teléfonos, emulador, indicador) |
| Para cada destino nuevo había que reprogramar el ESP32 | Los clientes se conectan solos, sin tocar el firmware |
| No se podía ver desde un navegador | El ESP32 sirve una página web |
