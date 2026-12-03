# 6. Página web

Archivo: [`esp32/potenciometro_ws/pagina_web.h`](../esp32/potenciometro_ws/pagina_web.h) — HTML, CSS y
JavaScript **sin librerías externas**, servido por el ESP32 sensor en el puerto 80.

**Abrir:** `http://IP_DEL_ESP32/` (la IP sale en el Monitor Serie o en la app) o `http://esp32-pot.local/`
en computadoras. Funciona en cualquier navegador de la misma red, sin instalar nada.

---

## 6.1 Secciones de la página

| Sección | Contenido |
|---|---|
| Encabezado | Estado de la conexión: "En vivo", "En vivo (HTTP)", "Conectando…", "Sin conexión" |
| Lectura | Voltaje grande con color (verde normal, naranja cerca del límite, rojo fuera), texto del rango, barra de posición del potenciómetro, mín/promedio/máx de la sesión y número de clientes conectados |
| Gráfica | Últimos 2 minutos en un `<canvas>`, con franja del rango y botón *Reiniciar* |
| Rango normal | Mínimo y máximo para los colores de la página (se guardan en `localStorage` del navegador) |
| Alarma del indicador | Tipo (5 opciones), melodía personalizada (solfeo/RTTTL), *Guardar en el indicador*, *Probar alarma* |

Se adapta a celular (una columna) y a modo oscuro (`prefers-color-scheme`).

## 6.2 Cómo obtiene los datos

```mermaid
flowchart TD
    A[Carga la página] --> B["Intenta WebSocket ws://host:8080/"]
    B -->|abre| C["Modo WebSocket: recibe cada lectura empujada por el ESP32"]
    B -->|falla 2 veces| D["Modo HTTP: GET /api cada 1 s"]
    C -->|se cierra| B
    D --> E["Comandos por POST /api/alarma y /api/probar"]
    C --> F["Comandos por el mismo WebSocket"]
```

El modo HTTP existe porque algunos navegadores o redes bloquean el WebSocket en otro puerto (8080). Se
probó: en el navegador integrado de la herramienta de desarrollo el WebSocket estaba bloqueado y la página
cambió sola a "En vivo (HTTP)".

## 6.3 Funciones JavaScript

| Función | Qué hace |
|---|---|
| `conectar()` | Abre el WebSocket; tras 2 fallos sin haberse abierto llama a `pasarAHttp()` |
| `pasarAHttp()` | Lee `/api/alarma` y luego pide `/api` cada segundo |
| `nuevaLectura(m)` | Actualiza valor, color, barra, estadísticas y agrega el punto a la gráfica (ventana de 120 s) |
| `dibujar()` | Dibuja la gráfica en el `canvas` (escala por `devicePixelRatio`) |
| `mostrarConfig(m)` | Rellena tipo y melodía con la configuración que llega (si el usuario no está escribiendo) |
| `enviarComando(obj)` | Manda un comando por WebSocket o, en modo HTTP, por `POST` |
| `enviarConfig()` | Envía `{"cmd":"alarma","tipo","melodia"}` |

## 6.4 API para otros programas

| Ruta | Método | Ejemplo de respuesta |
|---|---|---|
| `/api` | GET | `{"id":"esp32-pot","vrms":125.88,"pos":64,"apps":3}` |
| `/api/alarma` | GET | `{"cmd":"alarma","tipo":0,"melodia":""}` |
| `/api/alarma` | POST | Cuerpo `{"cmd":"alarma","tipo":1,"melodia":""}` → `{"ok":true}` |
| `/api/probar` | POST | `{"ok":true}` |

`/api` incluye `Access-Control-Allow-Origin: *`, así que otra página puede leerlo.

Ejemplo en PowerShell:
```powershell
Invoke-RestMethod http://192.168.4.153/api
```
