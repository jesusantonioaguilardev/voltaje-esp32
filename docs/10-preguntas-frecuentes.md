# 10. Preguntas frecuentes

Respuestas cortas a las dudas más comunes. Cada una indica dónde está el detalle.

---

## Sobre el proyecto en general

**¿Qué hace el sistema, en una frase?**
Un ESP32 mide un voltaje y lo comparte por WiFi con teléfonos, navegadores y otro ESP32 que avisa con luz y
sonido; la app guarda todo en una base de datos MySQL.

**¿Qué problema resuelve?**
Ver un voltaje desde cualquier lugar de la red, sin cables ni instalar nada en la PC, guardar su historial
y enterarse al momento cuando se sale del rango seguro (110–135 V).

**¿Necesita internet?**
No. Todo viaja por la red WiFi local (el router). Internet solo se usó para descargar herramientas y publicar
el código en GitHub.

**¿Cuántas piezas tiene?**
Cinco: ESP32 sensor, ESP32 indicador, app Android, página web y base de datos MariaDB/MySQL.
→ [02-arquitectura.md](02-arquitectura.md)

**¿Mide voltaje real de la red eléctrica?**
El firmware actual usa un **potenciómetro** para simular el voltaje de forma segura (0–3.3 V escalado ×60).
La versión 1 incluye el código para el sensor **ZMPT101B**, que mide la red de 127 V real con aislamiento
(cálculo de Vrms verdadero y frecuencia). Para usarlo en la v2 se copia `leerVrms()` al sensor.
→ [05-firmware-esp32.md §5.4](05-firmware-esp32.md)

**¿Por qué se multiplica por 60?**
Para que el giro del potenciómetro (0–3.3 V) recorra valores parecidos a la red (0–198 V) y se puedan probar
los colores y la alarma alrededor de 110–135 V. Con `ESCALA_POT = 1.0` se envían los volts reales del pin.

## Sobre la comunicación

**¿Por qué WebSocket y no HTTP?**
Con HTTP el cliente tendría que preguntar una y otra vez ("¿hay dato nuevo?"). El WebSocket deja la conexión
abierta y el ESP32 empuja cada lectura en cuanto la tiene: menos tráfico y menos retraso. La página web usa
HTTP solo como plan B si el navegador bloquea el WebSocket.

**¿Por qué no MQTT?**
MQTT necesita un programa intermediario (broker) siempre encendido en otra computadora. Con WebSocket el
propio ESP32 es el servidor y no hace falta nada más.

**¿Por qué no Bluetooth?**
Bluetooth conecta un teléfono a la vez y a pocos metros. WiFi permite varios clientes, la página web y la base
de datos en la PC.

**¿Cómo encuentra la app al ESP32 si no sabe su IP?**
Con **mDNS**: el ESP32 anuncia en la red "soy `_voltaje._tcp` en el puerto 8080". La app pregunta por ese
servicio y obtiene la IP. Es el mismo mecanismo con el que las computadoras encuentran impresoras.
→ [07-base-de-datos-y-protocolo.md §7.4](07-base-de-datos-y-protocolo.md)

**¿Y si la red bloquea mDNS?**
Se escribe la IP del ESP32 en *Ajustes → IP del ESP32*. La IP aparece en el Monitor Serie. El emulador
siempre necesita la IP escrita, porque su red está detrás de un NAT.

**¿Cuántos se pueden conectar al mismo tiempo?**
Hasta **5 clientes** WebSocket por ESP32 sensor (límite de la librería). El indicador cuenta como uno.
La página web en modo HTTP no ocupa lugar.

**¿Cada cuánto se manda una lectura?**
Una por segundo a todos los clientes. El ESP32 lee el pin 50 veces por segundo, pero solo envía el valor ya
filtrado cada segundo.

**¿Qué pasa si se cae el WiFi o se apaga el ESP32?**
El ESP32 reconecta solo a la primera red conocida disponible. La app reintenta cada 2–4 s y vuelve a buscar
al ESP32 (por si cambió de IP). El indicador se pone azul y reintenta cada 20 s.

**¿Por qué hay dos versiones (v1 y v2)?**
En la v1 el teléfono era el servidor y el ESP32 tenía escrita la IP del teléfono; en la red escolar esa IP
cambiaba varias veces al día. En la v2 se invirtieron los papeles.
→ [03-versiones.md](03-versiones.md)

## Sobre la medición

**¿Por qué la lectura necesita filtro?**
El ADC del ESP32 tiene ruido (la lectura "tiembla") y es poco preciso cerca de 0 V y 3.3 V. Además, un cable
flojo produce picos de 0 a 100 %. El filtro combina: 9 muestras, quitar la mayor y la menor, ignorar saltos
breves (>800 mV que duren menos de 200 ms) y un promedio exponencial.
→ [02-arquitectura.md §2.9](02-arquitectura.md)

**¿Por qué el pin 34?**
Es entrada analógica del **ADC1**. Los pines del ADC2 dejan de leer cuando el WiFi está encendido.

**¿Qué precisión tiene?**
El ADC es de 12 bits (4096 niveles en 3.3 V, ≈0.8 mV por nivel), pero su ruido real es de decenas de mV;
el filtro lo reduce. Con el ZMPT101B se calibra contra un multímetro (`CAL_ZMPT` o "Factor de calibración").

**¿Por qué el LED usa "corrección gamma"?**
El ojo humano no percibe el brillo de forma lineal: sin corrección, el LED se vería casi lleno a la mitad del
giro. Con `brillo = posición^2.2` el cambio se ve parejo.

## Sobre la app

**¿Qué pasa si cierro la app o apago la pantalla?**
Sigue recibiendo: un **servicio en primer plano** mantiene la conexión y muestra una notificación fija con el
último voltaje. Se detiene con el botón *Desconectar*.

**¿Dónde se guardan los datos en el teléfono?**
En una base SQLite (Room) llamada `voltaje.db`, dentro de la app. Máximo una lectura por segundo por
dispositivo (configurable). Lo ya enviado a MySQL se borra a los 30 días (configurable).

**¿Puedo ver los datos sin MySQL?**
Sí. MySQL es opcional; la pestaña *Historial* muestra lo guardado en el teléfono y se puede exportar a CSV.

**¿Cómo avisa la app?**
Con una notificación "Voltaje fuera de rango", como máximo una por minuto para no saturar.

**¿Qué versión de Android necesita?**
Android 8.0 o superior.

## Sobre la base de datos

**¿Por qué primero se guarda en el teléfono y después en MySQL?**
Para no perder nada: si la PC está apagada o la red falla, las lecturas esperan en el teléfono marcadas como
pendientes y se envían solas cuando MySQL vuelve.

**¿Cómo se evita que una lectura se guarde dos veces?**
Cada fila en MySQL lleva el identificador del teléfono y el número de la lectura en ese teléfono. La pareja es
**única** y se inserta con `INSERT IGNORE`: si se reenvía, MySQL la ignora.

**¿Por qué varios teléfonos guardan la misma lectura?**
Cada teléfono con MySQL activo envía sus propias copias. Se distinguen por `telefono_id`. Si solo se quiere
una copia, se activa MySQL en un solo teléfono.

**¿Por qué el driver MySQL es una versión vieja (5.1.49)?**
Las versiones 8.x usan partes de Java que no existen en Android. La 5.1.49 funciona y es compatible con
MariaDB y MySQL 8.0 (con `mysql_native_password`).

**¿Cómo veo los datos guardados?**
Con HeidiSQL (viene con MariaDB) o desde PowerShell:
`mariadb -u root -p -e "SELECT * FROM voltaje_esp32.lecturas ORDER BY fecha DESC LIMIT 20;"`

## Sobre la página web

**¿Dónde está alojada?**
Dentro del propio ESP32 sensor: el HTML, CSS y JavaScript (≈10 KB) están en `pagina_web.h` y se sirven en el
puerto 80. No hay servidor web aparte.

**¿Qué es "En vivo (HTTP)"?**
El modo de respaldo: si el navegador no deja abrir el WebSocket, la página pide `/api` cada segundo.
→ [06-pagina-web.md](06-pagina-web.md)

## Sobre el indicador y la alarma

**¿El indicador necesita el teléfono?**
No. Se conecta directo al ESP32 sensor como un cliente más.

**¿Qué significan los colores?**
Verde: 115–130 V. Amarillo: a menos de 5 V de un límite. Rojo parpadeando + sonido: fuera de 110–135 V.
Azul parpadeando: 5 s sin datos del sensor.

**¿Cómo se cambia la alarma?**
Desde la app (*Ajustes → Alarma del indicador*) o la página web. La app manda el comando al sensor, el sensor
lo reenvía al indicador y este lo guarda en su memoria permanente.

**¿Cómo se escribe una melodía?**
En solfeo: `do re mi fa sol la si`, `>` sube una octava, `#` sostenido, acento o `_` alarga la nota, comas y
guiones son pausas, `b=180` cambia la velocidad. También acepta RTTTL.
→ [esp32/indicador_ws/README.md](../esp32/indicador_ws/README.md)

**¿Cómo se calla?**
Con el botón **BOOT** de la placa del indicador; se reactiva cuando el voltaje vuelve al rango.

## Sobre seguridad y límites

**¿Es seguro?**
Para una red de confianza, sí. Las limitaciones conocidas son:
* la comunicación no está cifrada (`ws://`, `http://`, JDBC sin SSL);
* cualquiera en la red podría mandar comandos de alarma al ESP32;
* la contraseña de MySQL se guarda en el teléfono sin cifrar.
Medidas tomadas: usuario MySQL con permisos mínimos, `root` solo local, puerto 3306 abierto solo a la red
local y contraseñas fuera del repositorio.

**¿Qué le falta / qué se podría mejorar?**
Cifrado (WSS/HTTPS), autenticación de comandos, más de 5 clientes, hora real del ESP32 por NTP, gráficas
históricas en la página web y sensor de corriente para calcular potencia.

## Sobre cómo reproducirlo

**¿Qué necesito para armarlo?**
Dos ESP32-WROOM-32, un potenciómetro de 10 kΩ, un LED RGB, 3 resistencias de 220 Ω, un buzzer pasivo, una
protoboard, cables USB de datos, una PC con Arduino IDE, Android Studio y (opcional) MariaDB.
→ [08-hardware.md](08-hardware.md) · [09-instalacion-y-pruebas.md](09-instalacion-y-pruebas.md)

**¿Dónde descargo la app?**
En la sección *Releases* del repositorio: `VoltajeESP32.apk`.

**¿Dónde pongo la contraseña de mi WiFi?**
En `REDES[]` al inicio de cada sketch, en lugar de `ESCRIBE_AQUI_LA_CLAVE`.

**¿Qué hago si algo no funciona?**
Revisa la tabla de solución de problemas: [09-instalacion-y-pruebas.md §9.4](09-instalacion-y-pruebas.md).
