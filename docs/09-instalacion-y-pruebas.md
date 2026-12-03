# 9. Instalación, uso y pruebas

## 9.1 Requisitos
* Windows 10/11 con **Android Studio** (incluye JDK 17 y el SDK).
* **Arduino IDE 2** con el core *esp32* de Espressif
  (`https://espressif.github.io/arduino-esp32/package_esp32_index.json`) y la librería **WebSockets** (Links2004).
* **MariaDB** (o XAMPP / MySQL 8.0) si se quiere el historial central.

## 9.2 Paso a paso

### 1) Base de datos (opcional)
```powershell
winget install --id MariaDB.Server -e
```
```powershell
powershell -ExecutionPolicy Bypass -File mysql\configurar_usuarios.ps1
```
Permitir el puerto 3306 **solo para la red local** en el firewall de Windows.

### 2) ESP32 sensor
1. Abrir `esp32/potenciometro_ws/potenciometro_ws.ino` en Arduino IDE.
2. En `REDES[]` escribir la contraseña de tu WiFi (o agregar tu red).
3. Placa **ESP32 Dev Module**, puerto COM → **Subir**.
4. Monitor Serie (115200): anotar `Servidor listo: ws://IP:8080/` y `Página web: http://IP/`.

O por línea de comandos:
```powershell
& "$env:LOCALAPPDATA\Programs\arduino-ide\resources\app\lib\backend\resources\arduino-cli.exe" compile --fqbn esp32:esp32:esp32 -u -p COM5 esp32\potenciometro_ws
```

### 3) ESP32 indicador (opcional)
Igual con `esp32/indicador_ws/indicador_ws.ino`.

### 4) App Android
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
```
```powershell
.\gradlew.bat assembleDebug
```
APK: `app\build\outputs\apk\debug\app-debug.apk` → instalar en el teléfono.
En la app: *En vivo* → **Conectar al ESP32**. MySQL: *Ajustes* → IP de la PC, base `voltaje_esp32`,
usuario `voltaje` → *Probar conexión* → *Guardar*.

### 5) Emulador
El emulador no ve mDNS: *Ajustes* → **IP del ESP32** = la del Monitor Serie → *Guardar* → *Conectar*.

### 6) Navegador
`http://IP_DEL_ESP32/`

## 9.3 Plan de pruebas y resultados

| # | Prueba | Cómo | Resultado esperado | Resultado obtenido |
|---|---|---|---|---|
| P1 | Pruebas unitarias del parser | `gradlew testDebugUnitTest` | 4/4 pasan | ✅ 4/4 |
| P2 | Lectura sin brincos | Girar el potenciómetro despacio, ver Monitor Serie | Valores graduales | ✅ 27 % → 35 % → 44 % → 54 % (tras corregir cableado) |
| P3 | App se conecta sola | *Conectar al ESP32* sin IP | Encuentra por mDNS | ✅ `ws://192.168.26.52:8080/` |
| P4 | Varios clientes | Teléfono + cliente extra | `apps:2` | ✅ `apps:2`, luego `apps:3` con indicador y emulador |
| P5 | Emulador por IP | IP manual en Ajustes | Conectado | ✅ 126.1 V en pantalla |
| P6 | MySQL sin pérdida | Lecturas con MySQL activo | Pendientes = 0 | ✅ 28 filas, 0 pendientes (v1) |
| P7 | Sin duplicados | Reenviar el mismo lote por JDBC | Mismas filas | ✅ 3 filas tras reenvío |
| P8 | Página web | Abrir `http://IP/` | Datos en vivo | ✅ "En vivo (HTTP)", 126.0 V |
| P9 | API | `GET /api` | JSON con vrms/pos/apps | ✅ `{"vrms":125.88,"pos":64,"apps":3}` |
| P10 | Alarma configurable | Enviar tipo 3 + escala de prueba | Indicador la recibe | ✅ "Melodia personalizada (19 notas)" |
| P11 | Indicador conectado | Monitor Serie del indicador | Recibe voltaje | ✅ `123.7 V -> NORMAL (verde)` |
| P12 | Reconexión | Cambiar IP en Ajustes | Se reconecta solo | ✅ |

## 9.4 Solución de problemas

| Síntoma | Causa / solución |
|---|---|
| El ESP32 no aparece como COM | Falta driver (CP210x/FTDI) o cable solo de carga |
| "Could not open COMx" | Monitor Serie abierto, o el ESP32 se reinició (revisar corto 3V3–GND) |
| "No DFU capable USB device" | Placa equivocada: elegir **ESP32 Dev Module** (no Arduino Nano ESP32) |
| App: "No encontré el ESP32" | Otra red, ESP32 apagado, o la red bloquea mDNS → escribir la IP |
| Lectura solo 0 % o 100 % | La pata central del potenciómetro no va a D34 |
| MySQL "Communications link failure" | Cambió la IP de la PC o el firewall bloquea 3306 |
| Página web "Sin conexión" | Se reintenta sola; si persiste revisar la IP |
| Indicador azul parpadeando | No encuentra al sensor (misma red, sensor encendido) |
