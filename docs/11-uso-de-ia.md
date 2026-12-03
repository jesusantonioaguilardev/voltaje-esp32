# 11. Uso de inteligencia artificial en el proyecto

Este documento explica, con transparencia, **cómo se usó la inteligencia artificial (IA)** para desarrollar
Voltaje ESP32: qué herramienta fue, qué hizo la IA, qué hizo el alumno, cómo se verificó el resultado y qué
límites se respetaron.

---

## 11.1 Herramienta utilizada

| Dato | Valor |
|---|---|
| Herramienta | **Claude Code** (aplicación de escritorio para Windows, pestaña *Code*) |
| Empresa | Anthropic |
| Modelo | Claude Opus 5.5 |
| Periodo de trabajo | 30 de noviembre al 2 de diciembre de 2026 |
| Forma de trabajo | Conversación en español: el alumno daba instrucciones y la IA proponía, programaba, ejecutaba y reportaba resultados en la computadora del alumno |

Claude Code es un **asistente de programación con agente**: además de escribir código, puede ejecutar
comandos en la computadora (compilar, subir firmware al ESP32, instalar programas) **siempre con los permisos
que el usuario autoriza**. Las acciones delicadas (descargas, permisos de administrador, publicar en GitHub)
requirieron la aprobación explícita del alumno.

## 11.2 Reparto del trabajo

### Lo que decidió y realizó el alumno
El alumno dirigió el proyecto: definió qué se quería, eligió entre las opciones que se le presentaron, armó el
hardware y probó todo en físico.

| Área | Decisiones y trabajo del alumno |
|---|---|
| **Objetivo** | Una app que midiera voltaje desde un ESP32, con base de datos y conexión a la red local |
| **Comunicación** | Eligió WebSocket (frente a HTTP y MQTT) |
| **Base de datos** | Pidió MySQL; eligió conexión directa (JDBC) y conservar una copia local como respaldo |
| **Cambio de arquitectura (v2)** | Pidió que *“cualquier persona con la app pueda conectarse directamente al ESP32”*, lo que llevó a convertir al ESP32 en servidor |
| **Funciones** | Pidió el modo potenciómetro, el LED, el uso del emulador, el segundo ESP32 con LED RGB y buzzer, que la alarma fuera seleccionable y la página web |
| **Hardware** | Armó los circuitos en la protoboard, conectó ambos ESP32 y **corrigió el cableado del potenciómetro** después del diagnóstico |
| **Hardware elegido** | Indicó el tipo de LED (RGB de 4 patas) y de buzzer (pasivo) |
| **Credenciales** | Escribió **él mismo** las contraseñas del WiFi y de MySQL; la IA nunca las vio ni las guardó en el repositorio |
| **Pruebas físicas** | Giró el potenciómetro durante las pruebas, revisó LEDs y sonido, instaló la app en su teléfono |
| **Supervisión** | Aprobó o rechazó cada acción importante; detuvo una descarga demasiado grande y pidió una alternativa más rápida |
| **Entrega** | Decidió publicar el repositorio como público y pidió la documentación, la presentación y la página |

### Lo que hizo la IA
| Área | Trabajo de la IA |
|---|---|
| **Código** | Escribió la app Android (Kotlin), los sketches de los dos ESP32 (C++), la página web y los scripts SQL/PowerShell |
| **Compilación y carga** | Compiló el APK con Gradle y subió el firmware al ESP32 con `arduino-cli` |
| **Configuración** | Instaló MariaDB y el driver USB del ESP32 (con permiso), creó la base y la tabla, configuró el firewall solo para la red local |
| **Depuración** | Diagnosticó problemas leyendo el Monitor Serie, la red y la app (ver 11.4) |
| **Documentación** | Redactó los documentos de `docs/`, los diagramas, el PDF, la presentación y la página interactiva |
| **Explicación** | Explicó cada decisión técnica y propuso alternativas con sus ventajas y desventajas |

## 11.3 Cómo fue el proceso

```mermaid
flowchart LR
    A["Alumno: pide una función"] --> B["IA: pregunta lo que falta<br/>(conexión, hardware, rango…)"]
    B --> C["Alumno: elige"]
    C --> D["IA: programa, compila y sube"]
    D --> E["Prueba real en el hardware"]
    E -->|"falla"| F["IA: diagnostica<br/>Alumno: corrige cables / da datos"]
    F --> D
    E -->|"funciona"| G["Siguiente función"]
```

Cronología resumida:

| Etapa | Qué se pidió | Resultado |
|---|---|---|
| 1 | App que mida voltaje de un ESP32, con base de datos y red local | App v1 (teléfono como servidor), Room, ESP32 cliente con ZMPT101B |
| 2 | Conectar a MySQL | MariaDB instalado, usuarios con permisos mínimos, sincronización sin pérdidas |
| 3 | Conectarse al ESP32 físico | Driver USB, soporte ESP32, firmware cargado |
| 4 | Modo potenciómetro, LED, emulador | Sketch de pruebas, puente para el emulador |
| 5 | Que el potenciómetro funcione de verdad | Diagnóstico de cableado + filtro anti-picos |
| 6 | Que cualquiera con la app se conecte al ESP32 | Arquitectura v2: ESP32 servidor, app cliente con mDNS |
| 7 | Segundo ESP32 con LED RGB y buzzer | Indicador con colores por rango y alarma |
| 8 | Alarma seleccionable desde la app | 5 tipos, melodías en solfeo/RTTTL, guardado en NVS |
| 9 | Página web | Servida por el ESP32, con respaldo HTTP |
| 10 | Repositorio, documentación, presentación, página interactiva, PDF | Este repositorio |

## 11.4 Problemas reales que se resolvieron juntos

Estos problemas aparecieron con el hardware real; no se resolvieron solo con código, sino combinando el
diagnóstico de la IA con las acciones del alumno.

| Problema | Diagnóstico | Solución |
|---|---|---|
| El ESP32 no aparecía como puerto COM | Faltaba el driver CP210x (error 28 en Windows) | Se instaló desde Windows Update con permiso del alumno |
| La lectura saltaba de 0 a 100 % | Se grabaron 400 lecturas crudas: 397 eran 0 y el resto 4095. Indicaba que la pata central del potenciómetro no iba a D34 | **El alumno corrigió los pines**; además se agregó un filtro anti-picos |
| El ESP32 no conectaba al WiFi | La PC y el ESP32 estaban en otra red (casa vs escuela) | Soporte para varias redes WiFi; el alumno escribió su clave |
| La app dejaba de encontrar al teléfono/ESP32 | La red escolar cambiaba las IPs cada día | Se rediseñó la arquitectura (v2) con descubrimiento mDNS |
| El ESP32 se desconectaba del USB | Probable corto 3V3–GND por el cableado del potenciómetro | Se resolvió con la corrección del cableado |
| Placa equivocada en Arduino IDE ("No DFU capable USB device") | Estaba seleccionada *Arduino Nano ESP32* | Seleccionar *ESP32 Dev Module* |
| El WebSocket de la página no conectaba en un navegador | El navegador bloqueaba el puerto 8080 | La página cambia sola a modo HTTP |

## 11.5 Errores de la IA y cómo se corrigieron

La IA también cometió errores; se documentan porque forman parte del proceso real:

* Un archivo de configuración de Gradle se escribió con un escape incorrecto y la primera compilación falló;
  se detectó en el registro y se corrigió.
* Estimó que el soporte del ESP32 pesaba ~500 MB, pero el paquete completo superaba 1.4 GB. El alumno pidió una
  alternativa y se instalaron solo los componentes necesarios para el ESP32-WROOM-32.
* Algunas órdenes se interrumpieron a medias; en cada caso se revisó el estado real antes de continuar.

## 11.6 Cómo se verificó que todo funcionara

Nada se dio por bueno solo porque la IA lo escribió. Todo se comprobó con pruebas reales:

* **Pruebas unitarias** del intérprete de mensajes: 4/4 pasan.
* **Pruebas con hardware**: lecturas del ESP32 en el Monitor Serie, conexión de la app en el teléfono,
  3 clientes simultáneos, indicador recibiendo el voltaje.
* **Base de datos**: 28 lecturas enviadas a MariaDB con 0 pendientes; reenvío sin duplicados.
* **Página web**: abierta en un navegador mostrando datos en vivo.
* **Documentación**: el PDF se generó comprobando que los 17 diagramas se dibujaran sin errores.

El detalle está en [09-instalacion-y-pruebas.md](09-instalacion-y-pruebas.md).

## 11.7 Límites éticos y de seguridad que se respetaron

* **Contraseñas:** la IA no escribió ni leyó las claves del WiFi ni de MySQL; el alumno las tecleó. El
  repositorio no contiene ninguna (los sketches traen `ESCRIBE_AQUI_LA_CLAVE`).
* **Permisos:** cada descarga, instalación con permisos de administrador y publicación en GitHub se hizo
  solo con la autorización del alumno.
* **Seguridad:** la IA detectó y eliminó un usuario `root` de MariaDB sin contraseña accesible desde la red, y
  limitó el firewall a la red local.
* **Derechos de autor:** cuando se pidió usar como alarma canciones con derechos de autor, la IA no transcribió
  esas melodías. En su lugar construyó un intérprete de solfeo y RTTTL para que el usuario cargue la melodía
  que elija. Las melodías incluidas en el proyecto son originales.

## 11.8 Lo que el alumno puede explicar del proyecto

Usar IA no sustituye entender el sistema. Estos temas forman parte del conocimiento que el proyecto requiere y
están explicados en la documentación para poder defenderlos:

* Por qué el ESP32 es el servidor y cómo lo encuentra la app (mDNS) → [00](00-conceptos.md), [03](03-versiones.md)
* Cómo se filtra la lectura del ADC y por qué se usa GPIO34 → [02 §2.9](02-arquitectura.md), [08](08-hardware.md)
* Cómo se evita perder o duplicar datos en MySQL → [07](07-base-de-datos-y-protocolo.md)
* Cómo funciona la alarma y el formato de las melodías → [05](05-firmware-esp32.md)
* Qué límites de seguridad tiene y cómo se mejorarían → [10](10-preguntas-frecuentes.md)

## 11.9 Conclusión

La IA funcionó como un **asistente de desarrollo**: aceleró la programación, la configuración y la
documentación. Las decisiones sobre **qué construir**, el **armado del hardware**, las **pruebas físicas**, la
**corrección del cableado** y la **aprobación de cada paso** fueron del alumno. El resultado se verificó con
pruebas reales y está documentado de forma abierta en este repositorio.
