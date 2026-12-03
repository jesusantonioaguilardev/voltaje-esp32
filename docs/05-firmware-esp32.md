# 5. Firmware de los ESP32 — documentación por archivo

Placa: **ESP32-WROOM-32** ("ESP32 Dev Module" en Arduino IDE) · Core: Espressif 2.x/3.x/4.x
Librería externa: **WebSockets** de Markus Sattler (Links2004). El resto viene con el core (`WiFi`,
`WiFiMulti`, `ESPmDNS`, `WebServer`, `Preferences`).

| Carpeta | Sketch | Papel | Versión |
|---|---|---|---|
| `esp32/potenciometro_ws/` | `potenciometro_ws.ino` + `pagina_web.h` | **Sensor**: mide, sirve WebSocket y página web | v2 (actual) |
| `esp32/indicador_ws/` | `indicador_ws.ino` | **Indicador**: LED RGB + buzzer | v2 (actual) |
| `historico/v1-conexion-por-ip/esp32/cliente_zmpt101b/` | `cliente_zmpt101b.ino` | Sensor AC real como cliente | v1 |
| `historico/v1-conexion-por-ip/esp32/cliente_potenciometro/` | `cliente_potenciometro.ino` | Potenciómetro, cliente de 2 destinos | v1 |

> **Antes de subir:** en `REDES[]` cambia `ESCRIBE_AQUI_LA_CLAVE` por la contraseña de tu WiFi.
> La clave nunca se sube al repositorio.

---

## 5.1 Sensor — `esp32/potenciometro_ws/potenciometro_ws.ino`

### Configuración
| Constante | Valor | Descripción |
|---|---|---|
| `REDES[]` | `tecnm_hillo` (abierta), `INFINITUM1896` | Redes conocidas; `WiFiMulti` elige la de mejor señal |
| `NOMBRE` | `esp32-pot` | Id en los mensajes, hostname y `esp32-pot.local` |
| `PUERTO` | 8080 | Servidor WebSocket |
| `PIN_POT` | 34 | Entrada analógica (ADC1) |
| `PIN_LED` | 2 | LED PWM (el azul de la placa) |
| `ESCALA_POT` | 60.0 | 3.3 V × 60 ≈ 198 "V" (1.0 = volts reales del pin) |
| `INTERVALO_MS` | 1000 | Una lectura por segundo |

### Objetos globales
`WiFiMulti wifiMulti`, `WebSocketsServer servidor(8080)`, `WebServer web(80)`, `mvFiltrado`,
`crudoUltimo`, `ultimaConfigAlarma`.

### Funciones
| Función | Qué hace |
|---|---|
| `muestrearPot()` | Cada 20 ms: 9 lecturas en mV, descarta la mayor y la menor, promedia 7. **Anti-picos:** un cambio > 800 mV solo se acepta si dura 10 muestras (200 ms). **EMA:** `filtrado += 0.2·(nuevo − filtrado)` |
| `posicionPot()` | `(mV − 150) / 3000` limitada a 0–1 (ignora los extremos donde el ADC no es lineal) |
| `leerPotenciometro()` | `posición × 3.3 × ESCALA_POT` |
| `actualizarLed()` | `ledcWrite(PIN_LED, posición^2.2 × 255)` — corrección gamma para que el brillo se vea parejo |
| `mensaje()` | `{"id":"esp32-pot","vrms":125.88,"pos":64,"apps":3}` |
| `alEvento()` | Conexión: manda la lectura actual y la última configuración de alarma. Texto con `"cmd"`: lo reenvía a todos (`broadcastTXT`) y guarda el último `alarma` |
| `setup()` | ADC 12 bits / 11 dB, PWM 5 kHz, WiFi, WebSocket (heartbeat 15 s), mDNS (`_voltaje._tcp`, `_http._tcp`), rutas web |
| `loop()` | Muestrea, LED, `servidor.loop()`, `web.handleClient()`, reconexión WiFi y difusión cada segundo |

### Rutas HTTP
| Ruta | Método | Respuesta |
|---|---|---|
| `/` | GET | Página web (`PAGINA_WEB`) |
| `/api` | GET | `mensaje()` en JSON |
| `/api/alarma` | GET | Última configuración de alarma |
| `/api/alarma` | POST | Recibe `{"cmd":"alarma",...}`, la guarda y la reenvía |
| `/api/probar` | POST | Reenvía `{"cmd":"probar"}` |
| otra | — | Redirige a `/` |

### Salida del Monitor Serie (115200)
```
WiFi OK en "tecnm_hillo"
Servidor listo: ws://192.168.4.153:8080/  (o esp32-pot.local)
Página web:     http://192.168.4.153/  (o http://esp32-pot.local/)
App #0 conectada desde 192.168.4.20 (total: 1)
{"id":"esp32-pot","vrms":125.88,"pos":64,"apps":1}  pot: 64% crudo:2380  apps:1  ip:192.168.4.153
```

---

## 5.2 Página web — `esp32/potenciometro_ws/pagina_web.h`
HTML + CSS + JavaScript en una cadena `PAGINA_WEB` (≈10 KB) guardada en flash. Ver [06-pagina-web.md](06-pagina-web.md).

---

## 5.3 Indicador — `esp32/indicador_ws/indicador_ws.ino`
Documentación completa (conexiones, colores, alarmas, formato de melodías): [`esp32/indicador_ws/README.md`](../esp32/indicador_ws/README.md).

### Configuración
| Constante | Valor | Descripción |
|---|---|---|
| `IP_SENSOR` / `PUERTO_SENSOR` | IP de respaldo / 8080 | Solo si mDNS no encuentra al sensor |
| `ALARMA_MIN` / `ALARMA_MAX` / `MARGEN` | 110 / 135 / 5 V | Rango y zona amarilla |
| `PIN_R/G/B` | 25 / 26 / 27 | LED RGB (PWM) |
| `ANODO_COMUN` | `false` | Invierte el PWM si la pata común va a 3V3 |
| `PIN_BUZZER` / `PIN_BOTON` | 23 / 0 | Buzzer pasivo / botón BOOT |

### Funciones
| Función | Qué hace |
|---|---|
| `color(r,g,b)` / `tono(f)` | PWM del LED / tono del buzzer (`ledcWriteTone`, 0 = silencio) |
| `calcularEstado(v)` | `NORMAL`, `CERCA` o `FUERA` |
| `actualizarSalidas()` | Color y sonido según el estado; azul si no hay datos en 5 s; modo "probar" 6 s |
| `sonarAlarma()` | Sirena (2200/1500 Hz), pitido (2800 Hz), melodía o nada |
| `parsearRtttl()` | Convierte RTTTL (`nombre:d=4,o=5,b=120:notas`) en notas |
| `parsearSolfeo()` | Convierte solfeo (`do re mi`, `>re`, `sib`, `lá`, comas, guiones, saltos de línea, `b=180`) en notas |
| `parsearMelodia()` | RTTTL si tiene dos `:`; si no, solfeo |
| `agregarNota()` | Agrega la nota y 25 ms de silencio para separar notas repetidas |
| `sonarMelodia()` | Reproductor **sin bloqueo**: avanza una nota cuando se cumple su duración (el WiFi sigue funcionando) |
| `procesarComando()` | `{"cmd":"alarma"}` → guarda en NVS (`Preferences`); `{"cmd":"probar"}` → suena 6 s |
| `buscarSensor()` | mDNS `_voltaje._tcp`; si falla, última IP buena o `IP_SENSOR`; cada 20 s sin conexión |
| `loop()` | WebSocket, WiFi, botón BOOT (silenciar), salidas y log cada segundo |

---

## 5.4 Versión 1 (histórica)

### `cliente_zmpt101b.ino` — sensor de voltaje AC real
* Muestrea durante 10 ciclos de red (≈167 ms a 60 Hz).
* **Pasada 1:** promedio = offset de DC (el ZMPT101B entrega la senoidal centrada en ~VCC/2).
* **Pasada 2:** `Vrms_pin = √(Σ(x − offset)² / n)`; frecuencia contando cruces por cero ascendentes con
  histéresis de 20 mV.
* `Vrms_red = Vrms_pin(V) × CAL_ZMPT` (calibración con multímetro).
* Envía `{"id":"esp32-1","vrms":127.30,"freq":60.00}` al teléfono (servidor).

### `cliente_potenciometro.ino`
Potenciómetro + LED con el mismo filtrado que la v2, pero como **cliente** de dos destinos (teléfono y
emulador vía puente en la PC), con búsqueda mDNS del teléfono.

Para usar el ZMPT101B con la v2: copiar `leerVrms()` de `cliente_zmpt101b.ino` al sensor y llamarla en
lugar de `leerPotenciometro()`.
