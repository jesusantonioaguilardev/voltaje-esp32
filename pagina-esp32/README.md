# Página web en vivo del ESP32

## Archivos de esta carpeta
| Archivo | Qué es |
|---|---|
| `pagina_servida_por_esp32.html` | **El código exacto de la página que genera el ESP32.** Es el mismo texto que está dentro de `esp32/potenciometro_ws/pagina_web.h`, sacado a un archivo HTML normal para leerlo fácilmente |
| `index.html` | Copia independiente: la misma página más un cuadro para escribir la IP del ESP32 |

## Cómo el ESP32 genera la página y pone su propia IP

```mermaid
sequenceDiagram
    participant R as Router WiFi
    participant E as ESP32 sensor
    participant N as Navegador
    E->>R: Se conecta al WiFi
    R-->>E: Le asigna una IP (ej. 192.168.30.242)
    E->>E: Monitor Serie: "Página web: http://192.168.30.242/"
    N->>E: GET http://192.168.30.242/
    E-->>N: Envía la página (PAGINA_WEB guardada en su memoria)
    N->>N: JavaScript lee location.hostname = 192.168.30.242
    N->>E: WebSocket ws://192.168.30.242:8080/
    E-->>N: {"vrms":125.88,"pos":64,"apps":3} cada segundo
```

1. **El router le da la IP al ESP32.** Al conectarse al WiFi (`wifiMulti.run()`), el router asigna una IP por
   DHCP. El ESP32 la obtiene con `WiFi.localIP()` y la imprime en el Monitor Serie
   (`potenciometro_ws.ino`, función `setup()`):
   ```cpp
   Serial.printf("Página web:     http://%s/  (o http://%s.local/)\n",
                 WiFi.localIP().toString().c_str(), NOMBRE);
   ```
2. **El ESP32 sirve la página.** Cuando un navegador entra a `http://IP/`, el servidor web del puerto 80
   responde con el HTML guardado en `pagina_web.h`:
   ```cpp
   web.on("/", []() { web.send_P(200, "text/html; charset=utf-8", PAGINA_WEB); });
   ```
3. **La página "pone" la IP sola.** El HTML no trae ninguna IP escrita: usa `location.hostname`, que el
   navegador llena con la dirección desde la que se abrió la página, es decir, la IP del ESP32. Así funciona
   en cualquier red, aunque la IP cambie cada día:
   ```js
   ws = new WebSocket('ws://' + location.hostname + ':8080/');   // conexión en vivo
   fetch('/api')                                                 // respaldo por HTTP, misma IP
   ```
4. Además el ESP32 se anuncia por mDNS, así que en computadoras también funciona `http://esp32-pot.local/`.

## Formas de abrirla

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
