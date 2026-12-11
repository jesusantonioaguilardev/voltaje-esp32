# Página web en vivo del ESP32

Hay **dos formas** de ver los datos reales del ESP32 en un navegador:

| Forma | Dónde está | Cómo se abre |
|---|---|---|
| **1. Servida por el ESP32** (recomendada) | Dentro del firmware: `esp32/potenciometro_ws/pagina_web.h` | Escribir en el navegador `http://IP_DEL_ESP32/` (la IP sale en el Monitor Serie) |
| **2. Copia independiente** | Esta carpeta: `pagina-esp32/index.html` | Descargar el archivo y abrirlo con doble clic; escribir la IP del ESP32 y pulsar *Conectar* |

Las dos muestran lo mismo: voltaje en vivo con color según el rango, posición del potenciómetro,
mínimo/promedio/máximo, número de conectados, gráfica de 2 minutos y control de la alarma del indicador.

## Copia independiente (`index.html`)
* Es el mismo HTML de `pagina_web.h`, más un cuadro para escribir la **IP del ESP32** (se recuerda en el navegador).
* Se conecta por WebSocket a `ws://IP:8080/`; si no puede, pide `http://IP/api` cada segundo.
* La computadora debe estar en la **misma red WiFi** que el ESP32.

## ¿Por qué no funciona desde GitHub Pages?
GitHub Pages sirve las páginas por **https** (conexión segura). Los navegadores bloquean que una página
segura se conecte a un dispositivo que habla **http/ws** sin cifrar, como el ESP32 en la red local
("contenido mixto"). Por eso, en GitHub Pages esta página muestra un aviso; para usarla con el ESP32 real hay
que abrirla desde el archivo descargado o entrar directo a `http://IP_DEL_ESP32/`.

## Limitación conocida
En la copia independiente, si el WebSocket está bloqueado y la página usa el modo HTTP, los botones de
alarma pueden no funcionar, porque el ESP32 solo permite leer `/api` desde otros orígenes. En modo
WebSocket (lo normal) y en la página servida por el ESP32 funcionan siempre.
