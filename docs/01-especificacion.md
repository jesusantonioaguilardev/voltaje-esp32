# 1. Especificación de Requisitos de Software (ERS)

**Proyecto:** Voltaje ESP32 — Sistema de monitoreo de voltaje con ESP32, app Android, página web y base de datos
**Versión del documento:** 2.0 · **Fecha:** diciembre 2026
**Basado en:** IEEE 830 (estructura simplificada)

---

## 1.1 Introducción

### Propósito
Este documento describe **qué hace** el sistema Voltaje ESP32, **para quién** y **con qué restricciones**.
Está pensado para que un evaluador (maestro) entienda el alcance completo sin leer el código.

### Alcance
El sistema mide un voltaje con un microcontrolador **ESP32**, lo transmite por **WiFi** a cualquier
dispositivo de la misma red y permite:

* verlo **en vivo** en una **app Android** o en una **página web**;
* **guardar** el historial en el teléfono y en una base de datos **MySQL/MariaDB**;
* **alertar** cuando el voltaje sale de un rango: notificación en el teléfono y un **segundo ESP32**
  con LED RGB y buzzer que cambia de color y suena.

### Definiciones y abreviaturas

| Término | Significado |
|---|---|
| **ESP32** | Microcontrolador con WiFi (modelo usado: ESP32-WROOM-32) |
| **Sensor** | ESP32 que mide el voltaje (potenciómetro o sensor ZMPT101B) y es el servidor |
| **Indicador** | Segundo ESP32 con LED RGB y buzzer que muestra el estado |
| **Vrms** | Voltaje eficaz (RMS). En el modo de prueba es el valor escalado del potenciómetro |
| **WebSocket** | Protocolo de comunicación bidireccional en tiempo real sobre TCP |
| **mDNS / NSD** | Descubrimiento de servicios en la red local sin conocer la IP (`_voltaje._tcp`) |
| **Room** | Base de datos SQLite local de Android |
| **JDBC** | Conexión directa de Java/Kotlin a una base de datos (aquí MySQL) |
| **RTTTL** | Formato de texto para melodías de tonos de celular |
| **Solfeo** | Notación musical en español (do, re, mi, fa, sol, la, si) |
| **ADC** | Convertidor analógico-digital del ESP32 (12 bits, 0–4095) |
| **PWM** | Modulación por ancho de pulso (brillo del LED, tono del buzzer) |

### Referencias
* Arquitectura y diagramas: [02-arquitectura.md](02-arquitectura.md)
* Comparación de versiones: [03-versiones.md](03-versiones.md)
* Documentación por archivo: [04](04-app-android.md), [05](05-firmware-esp32.md), [06](06-pagina-web.md), [07](07-base-de-datos-y-protocolo.md)
* Hardware: [08-hardware.md](08-hardware.md) · Instalación y pruebas: [09-instalacion-y-pruebas.md](09-instalacion-y-pruebas.md)

---

## 1.2 Descripción general

### Perspectiva del producto
Sistema distribuido en una red WiFi local, sin servicios en internet:

```mermaid
flowchart LR
    subgraph Red WiFi local
        S["ESP32 Sensor<br/>servidor WebSocket :8080<br/>página web :80"]
        A1["App Android<br/>(teléfonos / emulador)"]
        W["Navegador web"]
        I["ESP32 Indicador<br/>LED RGB + buzzer"]
        DB[("MariaDB / MySQL<br/>en una PC")]
    end
    S -- lecturas --> A1
    S -- lecturas --> W
    S -- lecturas --> I
    A1 -- "INSERT (JDBC)" --> DB
    A1 -- "configuración de alarma" --> S
    W -- "configuración de alarma" --> S
    S -- "reenvía configuración" --> I
```

### Funciones principales
1. Medir el voltaje y filtrarlo (ESP32 sensor).
2. Difundir cada lectura a todos los clientes conectados (hasta 5).
3. Mostrar lecturas, estadísticas y gráficas (app y web).
4. Guardar historial local y enviarlo a MySQL sin perder datos.
5. Avisar fuera de rango: notificación, LED rojo y alarma sonora configurable.

### Usuarios
| Usuario | Qué hace |
|---|---|
| Operador | Ve el voltaje en la app o la web, recibe alarmas |
| Administrador | Configura rango, calibración, MySQL, tipo de alarma; instala firmware |
| Evaluador / maestro | Revisa datos en MySQL, documentación y código |

### Entorno de operación
* Android 8.0 (API 26) o superior.
* ESP32-WROOM-32 con Arduino core de Espressif 2.x, 3.x o 4.x.
* Red WiFi 2.4 GHz donde los dispositivos puedan verse entre sí.
* PC con MariaDB 10+ o MySQL 8.0 (opcional, para el historial central).

### Restricciones
* Comunicación sin cifrar (`ws://`, `http://`, JDBC sin SSL): solo para redes de confianza.
* El ESP32 sensor acepta como máximo **5 clientes WebSocket** simultáneos.
* El ADC del ESP32 es poco lineal en los extremos (se compensa en software).
* El emulador Android no puede usar mDNS (está detrás de un NAT): requiere la IP escrita a mano.

### Suposiciones
* Todos los dispositivos están en la misma red y la red permite tráfico entre ellos.
* La hora de cada lectura es la del dispositivo que la recibe.

---

## 1.3 Requisitos funcionales

| ID | Requisito | Componente | Prioridad |
|---|---|---|---|
| RF-01 | Leer el voltaje del pin GPIO34 50 veces por segundo y filtrarlo (mediana recortada + anti-picos + EMA) | Sensor | Alta |
| RF-02 | Enviar una lectura por segundo en JSON a todos los clientes WebSocket conectados | Sensor | Alta |
| RF-03 | Anunciarse en la red por mDNS como `_voltaje._tcp` y `esp32-pot.local` | Sensor | Alta |
| RF-04 | Conectarse a la primera red WiFi disponible de una lista y reconectar si se cae | Sensor / Indicador | Alta |
| RF-05 | Ajustar el brillo de un LED según la posición del potenciómetro (corrección gamma) | Sensor | Media |
| RF-06 | Servir una página web en el puerto 80 con datos en vivo, gráfica y control de alarma | Sensor | Alta |
| RF-07 | Ofrecer `/api` (lectura actual), `/api/alarma` (GET/POST) y `/api/probar` (POST) | Sensor | Media |
| RF-08 | Reenviar a todos los clientes los comandos de configuración de alarma y recordar el último | Sensor | Alta |
| RF-09 | La app encuentra el ESP32 automáticamente (mDNS) o usa la IP escrita en Ajustes | App | Alta |
| RF-10 | La app se reconecta sola si se pierde la conexión | App | Alta |
| RF-11 | Mostrar voltaje actual, mín/prom/máx de la sesión y gráfica de 2 minutos | App / Web | Alta |
| RF-12 | Guardar lecturas en la base local (máx. 1 por segundo por dispositivo, configurable) | App | Alta |
| RF-13 | Enviar las lecturas pendientes a MySQL en lotes de 200, sin duplicados, reintentando si falla | App | Alta |
| RF-14 | Historial con filtros (hoy, 24 h, 7 días, 30 días, todo; por dispositivo), gráfica y lista | App | Media |
| RF-15 | Exportar el historial filtrado a CSV y compartirlo | App | Media |
| RF-16 | Notificar cuando el voltaje sale del rango (máx. 1 aviso por minuto) | App | Alta |
| RF-17 | Configurar rango de alarma, factor de calibración, intervalo de guardado, retención y MySQL | App | Alta |
| RF-18 | Elegir el tipo de alarma del indicador (5 tipos) y probarla | App / Web | Media |
| RF-19 | Aceptar melodías personalizadas en solfeo o RTTTL | Indicador | Media |
| RF-20 | El indicador muestra verde/amarillo/rojo según el rango y azul sin conexión | Indicador | Alta |
| RF-21 | El indicador suena fuera de rango y se puede silenciar con el botón BOOT | Indicador | Alta |
| RF-22 | El indicador conserva la configuración de alarma tras apagarse (NVS) | Indicador | Media |
| RF-23 | Seguir recibiendo datos con la pantalla del teléfono apagada (servicio en primer plano) | App | Alta |
| RF-24 | Borrar lecturas locales ya enviadas con más de N días (retención) | App | Baja |

## 1.4 Requisitos no funcionales

| ID | Requisito | Cómo se cumple |
|---|---|---|
| RNF-01 Rendimiento | Latencia sensor → pantalla < 1.5 s | Envío cada 1 s por WebSocket; la web cae a HTTP cada 1 s si no hay WebSocket |
| RNF-02 Disponibilidad | No perder lecturas si MySQL no responde | Room como cola: `sincronizada = 0` hasta confirmar el INSERT |
| RNF-03 Integridad | Sin duplicados en MySQL al reintentar | Clave única `(telefono_id, id_local)` + `INSERT IGNORE` |
| RNF-04 Usabilidad | Interfaz en español, una pantalla por tarea, validación visible | 3 pestañas; campos inválidos en rojo |
| RNF-05 Portabilidad | Android 8+; Arduino core 2.x–4.x | `minSdk 26`; `#if ESP_ARDUINO_VERSION_MAJOR` |
| RNF-06 Mantenibilidad | Código separado por capas y documentado | Paquetes `data`, `net`, `mysql`, `service`, `ui`; comentarios en cada archivo |
| RNF-07 Escalabilidad | Varios clientes por sensor | Hasta 5 clientes WebSocket; difusión `broadcastTXT` |
| RNF-08 Robustez | Recuperarse de caídas de WiFi y de red | Reconexión automática en app, sensor e indicador |
| RNF-09 Seguridad | No exponer credenciales | Claves fuera del repositorio; usuario MySQL con permisos mínimos; firewall solo red local |
| RNF-10 Consumo | Funcionar en segundo plano | WakeLock parcial + WifiLock solo mientras el servicio está activo |

## 1.5 Casos de uso

```mermaid
flowchart LR
    OP(["Operador"]) --> CU1["CU-01 Ver voltaje en vivo"]
    OP --> CU2["CU-02 Consultar historial"]
    OP --> CU3["CU-03 Recibir alarma"]
    OP --> CU7["CU-07 Ver desde el navegador"]
    AD(["Administrador"]) --> CU4["CU-04 Configurar app y MySQL"]
    AD --> CU5["CU-05 Elegir y probar alarma"]
    AD --> CU6["CU-06 Exportar CSV"]
    AD --> CU8["CU-08 Programar los ESP32"]
```

| CU | Flujo principal | Flujo alterno |
|---|---|---|
| **CU-01 Ver voltaje en vivo** | 1. Abrir app → *En vivo* → *Conectar al ESP32*. 2. La app busca el ESP32 por mDNS. 3. Se conecta y muestra cada lectura | 2a. No lo encuentra → escribir IP en Ajustes. 3a. Se cae → reconexión automática |
| **CU-02 Consultar historial** | 1. *Historial*. 2. Elegir periodo/dispositivo. 3. Ver resumen, gráfica y lista | Sin datos → "Sin datos suficientes para graficar" |
| **CU-03 Recibir alarma** | 1. El voltaje sale de 110–135 V. 2. Notificación en el teléfono. 3. Indicador en rojo + sonido | 3a. Botón BOOT silencia hasta volver al rango |
| **CU-04 Configurar** | 1. *Ajustes*. 2. Editar campos. 3. *Probar conexión* (MySQL). 4. *Guardar* | Campo inválido → se marca en rojo y no deja guardar |
| **CU-05 Alarma** | 1. Ajustes → *Alarma del indicador*. 2. Elegir tipo / escribir melodía. 3. *Guardar y probar* | Sin conexión → mensaje "Conéctate al ESP32" |
| **CU-06 Exportar** | 1. *Historial* → *Exportar CSV*. 2. Elegir app para compartir | Sin lecturas → aviso |
| **CU-07 Navegador** | 1. Abrir `http://IP_DEL_ESP32/`. 2. Ver datos en vivo | WebSocket bloqueado → modo HTTP automático |
| **CU-08 Programar** | 1. Abrir sketch en Arduino IDE. 2. Escribir clave WiFi. 3. Subir | Puerto COM ocupado → cerrar Monitor Serie |

## 1.6 Criterios de aceptación
* Con un teléfono conectado, el valor en pantalla cambia en menos de 2 s al girar el potenciómetro.
* Con MySQL detenido, las lecturas se acumulan como "pendientes" y se envían todas al volver, sin duplicados.
* Dos teléfonos y el indicador conectados a la vez reciben la misma lectura (`apps:3`).
* Fuera de 110–135 V el indicador se pone rojo y suena la alarma elegida.
* La página web muestra datos en vivo en un navegador de la misma red sin instalar nada.
* Las 4 pruebas unitarias de `MensajeParser` pasan (`gradlew testDebugUnitTest`).
