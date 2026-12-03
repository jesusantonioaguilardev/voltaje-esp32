# 0. Conceptos básicos (léase primero)

Este documento explica, sin suponer conocimientos previos, cada idea que aparece en el proyecto.
Si una palabra del resto de la documentación no queda clara, está aquí.

---

## 0.1 Electricidad

| Concepto | Explicación sencilla | En este proyecto |
|---|---|---|
| **Voltaje (V)** | La "presión" que empuja la electricidad. Se mide en volts | Se mide el voltaje que entrega el potenciómetro (0 a 3.3 V) o la red eléctrica (≈127 V con el ZMPT101B) |
| **Corriente directa (DC)** | Voltaje que no cambia de signo (pilas, USB) | El potenciómetro entrega DC |
| **Corriente alterna (AC)** | Voltaje que sube y baja como una onda, 60 veces por segundo en México | La toma de corriente; se mide con el sensor ZMPT101B (versión 1) |
| **Vrms (valor eficaz)** | El "promedio útil" de una onda AC. Cuando se dice "127 V" de una toma, es su Vrms | El campo `vrms` del mensaje. En modo de prueba es un valor simulado: posición × 3.3 × 60 |
| **Rango normal** | Entre qué valores se considera correcto el voltaje | 110 a 135 V (configurable) |
| **Potenciómetro** | Resistencia con perilla: al girarla, la pata del centro entrega un voltaje entre 0 y el de alimentación | Simula un voltaje que se puede controlar con la mano para probar el sistema |
| **GND (tierra)** | El punto de 0 V, la referencia de todo el circuito | Un extremo del potenciómetro, el común del LED y el buzzer |
| **Resistencia de 220 Ω** | Limita la corriente para no quemar un LED | Una por cada color del LED RGB |

## 0.2 El microcontrolador ESP32

| Concepto | Explicación | En este proyecto |
|---|---|---|
| **Microcontrolador** | Una computadora diminuta en un chip que ejecuta un solo programa | Se usan dos ESP32-WROOM-32 |
| **ESP32** | Microcontrolador barato con WiFi y Bluetooth integrados | Mide, crea un servidor y sirve una página web |
| **Firmware / sketch** | El programa que corre dentro del ESP32. En Arduino se llama *sketch* (`.ino`) | `potenciometro_ws.ino` (sensor) e `indicador_ws.ino` (indicador) |
| **Pin / GPIO** | Las patitas del ESP32 que leen o escriben señales | GPIO34 lee el potenciómetro; GPIO2 y 25/26/27 encienden LEDs; GPIO23 el buzzer |
| **ADC** | Convertidor analógico-digital: transforma un voltaje en un número | De 0 a 3.3 V → número de 0 a 4095 (12 bits) |
| **ADC1 / ADC2** | Los dos convertidores del ESP32. El ADC2 no funciona mientras el WiFi está encendido | Por eso se usa GPIO34, que es del ADC1 |
| **PWM** | Encender y apagar muy rápido para simular "medio encendido" | Controla el brillo de los LEDs y genera el tono del buzzer |
| **Buzzer pasivo** | Bocina pequeña que suena con la frecuencia que se le mande | Permite sirena, pitido y melodías |
| **NVS (Preferences)** | Memoria del ESP32 que no se borra al apagarlo | El indicador guarda ahí la alarma elegida |
| **Monitor Serie** | Ventana de Arduino IDE que muestra lo que el ESP32 escribe por USB | Ahí se ve la IP del ESP32 y cada lectura |

## 0.3 Redes

| Concepto | Explicación | En este proyecto |
|---|---|---|
| **Red local (LAN)** | Los dispositivos conectados al mismo router o WiFi | Todo el sistema funciona dentro de una red, sin internet |
| **Dirección IP** | El "número de casa" de un dispositivo en la red, p. ej. `192.168.4.153` | El router la asigna y **puede cambiar** (DHCP) |
| **DHCP** | El servicio del router que reparte IPs automáticamente | Por eso las IPs cambiaron entre días y redes |
| **Puerto** | Número que distingue servicios dentro de un mismo dispositivo | 8080 = WebSocket, 80 = página web, 3306 = MySQL |
| **Servidor / cliente** | El servidor espera conexiones; el cliente las inicia | El ESP32 sensor es el servidor; app, página e indicador son clientes |
| **WebSocket** | Conexión que se queda abierta para mandar mensajes en ambos sentidos al instante | Por ahí viaja cada lectura, una por segundo |
| **HTTP** | El protocolo de las páginas web: el cliente pide y el servidor responde | La página web y la API `/api` |
| **mDNS** | Forma de encontrar dispositivos por nombre en la red, sin saber su IP | El ESP32 se anuncia como `esp32-pot.local` y servicio `_voltaje._tcp` |
| **Broadcast / difusión** | Mandar el mismo mensaje a todos los conectados | `broadcastTXT` envía la lectura a todos los clientes |
| **Firewall** | Filtro de Windows que decide qué conexiones entran | Se abrió el puerto 3306 solo para la red local |

## 0.4 Datos y software

| Concepto | Explicación | En este proyecto |
|---|---|---|
| **JSON** | Formato de texto para datos: `{"clave": valor}` | Formato de todos los mensajes |
| **Base de datos** | Programa que guarda información en tablas para consultarla después | Room en el teléfono y MariaDB en la PC |
| **SQL** | Lenguaje para consultar bases de datos | `SELECT * FROM lecturas ...` |
| **MariaDB / MySQL** | Servidores de bases de datos (MariaDB es compatible con MySQL) | Guarda el historial central |
| **Room / SQLite** | Base de datos que vive dentro del teléfono | Guarda cada lectura antes de enviarla |
| **JDBC** | Forma de que un programa en Java/Kotlin hable con una base de datos | La app inserta en MariaDB por JDBC |
| **Clave única** | Regla que impide dos filas iguales | `(telefono_id, id_local)` evita duplicados |
| **Kotlin** | Lenguaje oficial para apps Android | Toda la app |
| **Jetpack Compose** | Forma moderna de dibujar pantallas en Android | Las tres pestañas |
| **MVVM** | Separar pantallas (View), lógica de pantalla (ViewModel) y datos (Model) | `ui/`, `MainViewModel`, `data/` |
| **Servicio en primer plano** | Proceso de Android que sigue funcionando con la pantalla apagada y muestra una notificación fija | `ServidorService` |
| **APK** | El archivo instalador de una app Android | `VoltajeESP32.apk` |
| **Filtro EMA** | Promedio que da más peso a lo reciente: suaviza sin retrasar mucho | `filtrado += 0.2 × (nuevo − filtrado)` |
| **Corrección gamma** | Ajuste para que el brillo se vea parejo al ojo humano | Brillo = posición^2.2 |
| **RTTTL / solfeo** | Dos formas de escribir melodías como texto | Melodías del indicador |
| **Git / GitHub** | Control de versiones del código / sitio donde se publica | Repositorio `voltaje-esp32` |
