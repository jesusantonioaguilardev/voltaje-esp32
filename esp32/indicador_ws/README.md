# ESP32 indicador — LED RGB + buzzer

Segundo ESP32 del sistema **Voltaje ESP32**. Se conecta por WiFi al **ESP32 sensor** y muestra con un
**LED RGB** en qué rango está el voltaje; cuando sale del rango, **suena un buzzer**.
No necesita ningún teléfono: recibe los datos directo del sensor, igual que la app.

```
 ┌──────────────────────┐   WebSocket :8080   ┌────────────────────────┐
 │ ESP32 SENSOR         │ ──────────────────▶ │ ESP32 INDICADOR        │
 │ potenciometro_ws.ino │   {"vrms":127.3}    │ indicador_ws.ino       │
 │ potenciómetro GPIO34 │                     │ LED RGB 25/26/27       │
 └──────────┬───────────┘                     │ buzzer pasivo GPIO23   │
            │ (mismo servidor)                └────────────────────────┘
            └──────────▶ apps de los teléfonos (hasta 5 conexiones en total)
```

---

## 1. Qué hace

| Voltaje recibido | LED | Buzzer |
|---|---|---|
| Dentro de 115–130 V (rango normal, lejos de los límites) | 🟢 Verde | Silencio |
| Entre 110–115 V o 130–135 V (a menos de 5 V de un límite) | 🟡 Amarillo | Silencio |
| Menor a 110 V o mayor a 135 V (fuera de rango) | 🔴 Rojo parpadeando | 🔊 Sirena de dos tonos (2200 / 1500 Hz) |
| Sin conexión con el sensor o sin datos por más de 5 s | 🔵 Azul parpadeando | Silencio |

* **Tipo de alarma** (se elige en la app, ver abajo): Sirena, Pitido intermitente, Melodía de aviso,
  Melodía personalizada o Solo LED.
* **Botón BOOT** de la placa: silencia la alarma actual. Se reactiva sola cuando el voltaje vuelve al rango.
* **Al encender:** el LED hace rojo → verde → azul y da un pitido corto (prueba de que todo está bien conectado).
* El rango (110–135 V) es el mismo que trae la app por defecto. Si lo cambias en la app, cámbialo también
  aquí (`ALARMA_MIN`, `ALARMA_MAX`).

> Con el potenciómetro de prueba (`ESCALA_POT = 60`): verde ≈ 58–66 % del giro, amarillo justo a los lados,
> rojo por debajo de ≈ 55 % o por encima de ≈ 68 %.

---

## 2. Material
| Pieza | Cantidad |
|---|---|
| ESP32-WROOM-32 (DevKit) | 1 |
| LED RGB de 4 patas (cátodo común o ánodo común) | 1 |
| Resistencias de 220 Ω | 3 |
| Buzzer **pasivo** | 1 |
| Protoboard y cables | — |

---

## 3. Conexiones

### LED RGB
La pata **más larga** es la común. Las otras tres son R, G y B (orden más común: R – común – G – B).

| LED RGB | ESP32 |
|---|---|
| R | GPIO25 (D25) → resistencia 220 Ω → R |
| G | GPIO26 (D26) → resistencia 220 Ω → G |
| B | GPIO27 (D27) → resistencia 220 Ω → B |
| Común (pata larga) | **GND** si es cátodo común · **3V3** si es ánodo común |

¿Cuál tienes? Conecta la pata larga a GND: si el LED enciende en la prueba de arranque, es **cátodo común**
(ya está configurado). Si no enciende, pásala a 3V3 y pon `ANODO_COMUN = true` en el sketch.
Si los colores salen cambiados (por ejemplo verde en vez de rojo), intercambia los cables de R, G y B.

### Buzzer pasivo
| Buzzer | ESP32 |
|---|---|
| (+) | GPIO23 (D23) |
| (−) | GND |

Un buzzer **pasivo** no suena con voltaje fijo: el ESP32 le genera el tono por PWM.

---

## 4. Configuración del sketch (`indicador_ws.ino`)

| Constante | Valor | Para qué |
|---|---|---|
| `REDES[]` | tecnm_hillo / INFINITUM1896 | WiFi conocidas. Escribe tu clave en lugar de `ESCRIBE_AQUI_LA_CLAVE` |
| `IP_SENSOR` | `192.168.26.52` | IP del ESP32 sensor, solo si la búsqueda automática (mDNS) no lo encuentra |
| `PUERTO_SENSOR` | 8080 | Puerto del servidor del sensor |
| `ALARMA_MIN` / `ALARMA_MAX` | 110 / 135 V | Rango normal (igual que la app) |
| `MARGEN` | 5 V | Distancia al límite en la que se pone amarillo |
| `PIN_R`, `PIN_G`, `PIN_B` | 25, 26, 27 | Pines del LED RGB |
| `ANODO_COMUN` | `false` | `true` si la pata común va a 3V3 |
| `PIN_BUZZER` | 23 | Pin del buzzer |
| `PIN_BOTON` | 0 | Botón BOOT para silenciar |
| `BRILLO` | 255 | Brillo máximo del LED (0–255) |

## 4.1 Elegir la alarma desde la app

En la app: **Ajustes → Alarma del indicador (segundo ESP32)**.

| Opción | Qué suena |
|---|---|
| Sirena (dos tonos) | 2200 / 1500 Hz alternando cada 250 ms |
| Pitido intermitente | Pitido corto de 2800 Hz cada 600 ms |
| Melodía de aviso | Melodía original incluida en el sketch (`MELODIA_ORIGINAL`) |
| Melodía personalizada | La que escribas en el cuadro de texto (solfeo o RTTTL) |
| Solo LED (sin sonido) | Nada; solo el LED rojo |

* **Guardar ajustes** envía la elección. **Guardar y probar alarma** además la hace sonar 6 s en el indicador.
* Recorrido: app → ESP32 sensor (la reenvía a todos) → indicador. El indicador la guarda en su memoria
  (NVS), así que se conserva aunque se apague; y el sensor se la vuelve a mandar si el indicador se reconecta.
* Si hay varios teléfonos, vale la última alarma que alguien haya guardado. Un teléfono que nunca cambió la
  alarma no la sobrescribe.

### Formato de la melodía personalizada

**Solfeo** (como se escribe a mano):

| Escribe | Significa |
|---|---|
| `do re mi fa sol la si` | Notas (octava 5). Separadas por espacio o coma; pegadas también valen (`mimi`) |
| `>re` / `<la` | Esa nota una octava arriba / abajo |
| `fa#` / `sib` | Sostenido / bemol |
| `lá`, `sí` (con acento) o `la_` | Nota larga (negra); sin acento = corchea |
| `,` | Pausa corta |
| `-` | Pausa |
| salto de línea | Pausa larga |
| `b=180` | Velocidad (negras por minuto; por defecto 150) |

Ejemplo: `do re mi, fa sol - la si >do_`

**RTTTL** (formato de tonos de celular): `nombre:d=4,o=5,b=120:c,8d,e,p,2g` — si el texto tiene dos `:`
se interpreta como RTTTL; si no, como solfeo. Máximo 1500 caracteres / 600 notas.

## 5. Cómo funciona el código

| Función | Qué hace |
|---|---|
| `setup()` | Configura PWM del LED (5 kHz) y del buzzer, hace la prueba de arranque, se conecta al WiFi y busca al sensor |
| `buscarSensor()` | Busca el servicio mDNS `_voltaje._tcp` (el que anuncia el sensor). Si no aparece, usa la última IP buena o `IP_SENSOR`. Reintenta cada 20 s mientras no esté conectado |
| `alEvento()` | Marca conectado/desconectado y, por cada mensaje, extrae el número después de `"vrms":` |
| `calcularEstado(v)` | Devuelve `NORMAL`, `CERCA` o `FUERA` según el rango y el margen |
| `actualizarSalidas()` | Pone el color y el tono de cada estado; sin datos por 5 s → azul |
| `color(r,g,b)` | Escribe los 3 canales PWM (invierte si es ánodo común) |
| `tono(f)` | `ledcWriteTone` en el buzzer; `0` = silencio |
| `sonarAlarma()` | Toca el tipo de alarma elegido (sirena, pitido o melodía) |
| `parsearSolfeo()` / `parsearRtttl()` / `parsearMelodia()` | Convierten el texto de la melodía en una lista de notas (frecuencia + duración). Entre notas deja 25 ms de silencio para que las repetidas se distingan |
| `sonarMelodia()` | Reproductor sin bloqueo: avanza una nota cada vez que se cumple su duración, así el WiFi sigue funcionando. Al terminar, pausa 0.7 s y repite |
| `procesarComando()` | Recibe `{"cmd":"alarma","tipo":N,"melodia":"…"}` (guarda en NVS con `Preferences`) y `{"cmd":"probar"}` (suena 6 s) |
| `loop()` | Atiende el WebSocket, reconecta WiFi, lee el botón BOOT, actualiza LED/buzzer e imprime el estado cada segundo |

El indicador **no** anuncia `_voltaje._tcp`, así las apps nunca lo confunden con el sensor.
Ocupa 1 de las 5 conexiones del sensor (quedan 4 para teléfonos).

---

## 6. Subirlo
1. Conecta el segundo ESP32 por USB.
2. Arduino IDE → abre `indicador_ws.ino` → Placa **ESP32 Dev Module** → su puerto COM → **Subir**.
   O por línea de comandos:
   ```powershell
   $cli = "$env:LOCALAPPDATA\Programs\arduino-ide\resources\app\lib\backend\resources\arduino-cli.exe"
   & $cli compile --fqbn esp32:esp32:esp32 -u -p COM6 indicador_ws
   ```
3. Monitor Serie a 115200. Debes ver:
   ```
   WiFi OK en "tecnm_hillo", IP del indicador: 192.168.x.x
   Intentando ESP32 sensor en 192.168.26.52:8080
   Conectado al ESP32 sensor 192.168.26.52
   127.3 V  -> NORMAL (verde)
   ```

## 7. Problemas comunes
| Síntoma | Solución |
|---|---|
| Azul parpadeando siempre | No llega al sensor: mismo WiFi, sensor encendido, revisa `IP_SENSOR` con el Monitor Serie del sensor (`Servidor listo: ws://…`) |
| El LED no enciende en la prueba | Pata común al lugar equivocado: prueba la otra opción y cambia `ANODO_COMUN` |
| Colores cambiados | Intercambia los cables R/G/B o cambia `PIN_R`, `PIN_G`, `PIN_B` |
| El buzzer no suena | Revisa polaridad; si es **activo** (suena solo con 3.3 V) cambia `tono(f)` por `digitalWrite(PIN_BUZZER, f ? HIGH : LOW)` |
| Suena muy fuerte | Pon una resistencia de 100 Ω en serie con el buzzer |
| Los teléfonos ya no se conectan | El sensor acepta hasta 5 conexiones en total (el indicador usa 1) |
