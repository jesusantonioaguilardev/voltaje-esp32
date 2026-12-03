# ESP32 sensor (`potenciometro_ws`)

ESP32 que **mide** (potenciómetro en GPIO34), controla un LED (GPIO2) y es el **servidor** del sistema:

* **WebSocket** en `ws://IP:8080/`: manda una lectura por segundo a todas las apps, la página web y el
  indicador (hasta 5 clientes).
* **Página web** en `http://IP/` (archivo `pagina_web.h`) y API JSON en `/api`.
* Se anuncia por **mDNS** como `_voltaje._tcp` y `esp32-pot.local`.
* Reenvía la configuración de alarma que mandan la app o la web al ESP32 indicador.

## Archivos
| Archivo | Contenido |
|---|---|
| `potenciometro_ws.ino` | WiFi, lectura filtrada, LED, WebSocket, servidor web, mDNS |
| `pagina_web.h` | Página web completa (HTML + CSS + JS) en una cadena guardada en flash |

## Antes de subir
Cambia `ESCRIBE_AQUI_LA_CLAVE` por la contraseña de tu WiFi en `REDES[]`. Placa: **ESP32 Dev Module**.
Librería: **WebSockets** (Links2004).

## Conexiones
| Potenciómetro | ESP32 |
|---|---|
| Extremo 1 | 3V3 |
| Centro | D34 |
| Extremo 2 | GND |

Documentación completa: [`docs/05-firmware-esp32.md`](../../docs/05-firmware-esp32.md) ·
[`docs/06-pagina-web.md`](../../docs/06-pagina-web.md)
