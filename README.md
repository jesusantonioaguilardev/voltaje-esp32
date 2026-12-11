# Voltaje ESP32 ⚡

Sistema para **medir voltaje con un ESP32**, verlo **en vivo** desde cualquier teléfono (app Android) o
navegador (página web) de la misma red WiFi, **guardarlo** en una base de datos MySQL/MariaDB y **alertar**
con un segundo ESP32 que cambia de color y suena cuando el voltaje sale de rango.

```mermaid
flowchart LR
    POT["Potenciómetro<br/>o ZMPT101B"] --> S["ESP32 SENSOR<br/>servidor WebSocket :8080<br/>página web :80"]
    S -->|WiFi| APP["📱 App Android<br/>(varios teléfonos)"]
    S -->|WiFi| WEB["🌐 Navegador"]
    S -->|WiFi| IND["ESP32 INDICADOR<br/>LED RGB + buzzer"]
    APP -->|JDBC| DB[("🗄️ MariaDB / MySQL")]
```

---

## ¿Qué hace?

| Parte | Funciones |
|---|---|
| **ESP32 sensor** | Lee el voltaje 50 veces por segundo con filtro anti-ruido, controla un LED, manda una lectura por segundo a todos los conectados (hasta 5), sirve una página web y se anuncia en la red para que lo encuentren solos |
| **App Android** | Encuentra el ESP32 sola, muestra el voltaje en vivo con gráfica, guarda historial, exporta CSV, avisa fuera de rango, envía todo a MySQL sin perder datos y configura la alarma del indicador |
| **Página web** | Lo mismo en vivo desde cualquier navegador, sin instalar nada |
| **ESP32 indicador** | Verde = normal, amarillo = cerca del límite, rojo + alarma = fuera de rango (110–135 V). Alarma elegible: sirena, pitido, melodía o melodía propia en solfeo |
| **Base de datos** | Historial central en MariaDB/MySQL, sin duplicados |

## Documentación

| # | Documento | Contenido |
|---|---|---|
| 0 | [Conceptos básicos](docs/00-conceptos.md) | Voltaje, ADC, PWM, IP, WebSocket, mDNS, JSON, bases de datos… explicados desde cero |
| 1 | [Especificación de requisitos (ERS)](docs/01-especificacion.md) | Alcance, requisitos funcionales y no funcionales, casos de uso, criterios de aceptación |
| 2 | [Arquitectura y diagramas](docs/02-arquitectura.md) | Contexto, despliegue, capas, secuencias, estados, flujo de datos, modelo ER, decisiones |
| 3 | [Versiones: v1 por IP vs v2 por la red](docs/03-versiones.md) | Cómo funcionaba antes, por qué se cambió y qué cambió en el código |
| 4 | [App Android](docs/04-app-android.md) | Cada archivo, clase y función de la app |
| 5 | [Firmware ESP32](docs/05-firmware-esp32.md) | Sensor, indicador y sketches de la v1 |
| 6 | [Página web](docs/06-pagina-web.md) | Secciones, modo WebSocket/HTTP, API |
| 7 | [Base de datos y protocolo](docs/07-base-de-datos-y-protocolo.md) | Tablas, mensajes JSON, mDNS, puertos |
| 8 | [Hardware](docs/08-hardware.md) | Materiales y conexiones |
| 9 | [Instalación y pruebas](docs/09-instalacion-y-pruebas.md) | Paso a paso, plan de pruebas con resultados, problemas comunes |
| 10 | [Preguntas frecuentes](docs/10-preguntas-frecuentes.md) | Por qué cada decisión, qué pasa si algo falla, límites, seguridad, cómo reproducirlo |
| 11 | [Uso de inteligencia artificial](docs/11-uso-de-ia.md) | Qué herramienta se usó, qué hizo el alumno y qué hizo la IA, cómo se verificó y qué límites se respetaron |

📄 **Todo en un solo archivo:** [`docs/Voltaje_ESP32_Documentacion.pdf`](docs/Voltaje_ESP32_Documentacion.pdf)
(los 12 documentos con sus diagramas, listo para imprimir o entregar).

🌐 **Páginas web**
| Página | Para qué | Enlace |
|---|---|---|
| Presentación interactiva | Explicar el proyecto: simulador, arquitectura, recorrido, alarma, conceptos y preguntas. Funciona sin el ESP32 | [Abrir en línea](https://jesusantonioaguilardev.github.io/voltaje-esp32/presentacion-web/) · [`presentacion-web/`](presentacion-web/) |
| Panel en vivo del ESP32 | Ver los datos reales del ESP32 y controlar la alarma | `http://IP_DEL_ESP32/` (servida por el ESP32) · copia: [`pagina-esp32/`](pagina-esp32/) |

**¿Por dónde empezar?** Conceptos (0) → Especificación (1) → Arquitectura (2) → Preguntas frecuentes (10).

## Estructura del repositorio

```
VoltajeESP32/
├── app/                         App Android (Kotlin + Jetpack Compose)
│   └── src/main/java/com/voltaje/esp32/
│       ├── data/                Base local Room y ajustes
│       ├── net/                 Cliente WebSocket, búsqueda mDNS, lectura de mensajes
│       ├── mysql/               Envío a MySQL por JDBC
│       ├── service/             Servicio en segundo plano y estado en vivo
│       └── ui/                  Pantallas En vivo, Historial y Ajustes
├── esp32/
│   ├── potenciometro_ws/        ESP32 SENSOR (servidor + página web)  ← versión actual
│   └── indicador_ws/            ESP32 INDICADOR (LED RGB + buzzer)
├── presentacion-web/            Página interactiva para presentar el proyecto
├── pagina-esp32/                Copia independiente del panel en vivo del ESP32
├── historico/v1-conexion-por-ip/  Código de la primera versión (por IP), solo referencia
├── mysql/                       Script SQL y configuración de usuarios
├── docs/                        Documentación completa
└── gradle/, build.gradle.kts …  Compilación de la app
```

## Inicio rápido

1. **ESP32 sensor:** abrir `esp32/potenciometro_ws/potenciometro_ws.ino`, escribir la clave del WiFi en
   `REDES[]`, subir a un *ESP32 Dev Module*. Conectar un potenciómetro: extremos a 3V3 y GND, centro a D34.
2. **App:** `gradlew.bat assembleDebug` → instalar `app-debug.apk` → *Conectar al ESP32*.
3. **Web:** abrir en el navegador `http://IP_DEL_ESP32/` (la IP sale en el Monitor Serie).
4. **Opcional:** MySQL con `mysql/configurar_usuarios.ps1`; indicador con `esp32/indicador_ws/`.

Detalles: [docs/09-instalacion-y-pruebas.md](docs/09-instalacion-y-pruebas.md).

## Tecnologías

**ESP32:** Arduino (C++), WiFiMulti, WebSockets (Links2004), WebServer, mDNS, Preferences, PWM (LEDC).
**App:** Kotlin, Jetpack Compose, MVVM, Coroutines/Flow, Room, DataStore, Java-WebSocket, NSD, JDBC.
**Web:** HTML, CSS y JavaScript sin librerías (WebSocket + fetch).
**Base de datos:** MariaDB 13 / MySQL.

## Seguridad
* Las contraseñas (WiFi, MySQL) **no están en el repositorio**: los sketches traen `ESCRIBE_AQUI_LA_CLAVE`.
* Comunicación sin cifrar: usar solo en redes de confianza. El puerto 3306 debe abrirse solo a la red local.
