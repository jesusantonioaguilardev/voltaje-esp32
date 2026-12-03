# 4. App Android — documentación por archivo

Ruta base del código: `app/src/main/java/com/voltaje/esp32/`
Lenguaje: **Kotlin** · Interfaz: **Jetpack Compose (Material 3)** · Patrón: **MVVM**

---

## 4.1 Tecnologías y versiones

| Componente | Versión | Uso |
|---|---|---|
| Kotlin | 2.1.0 | Lenguaje |
| Android Gradle Plugin / Gradle | 8.13.2 / 8.13 | Compilación |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 | Android 8.0+ |
| Compose BOM | 2024.12.01 | Interfaz |
| Room (+ KSP 2.1.0-1.0.29) | 2.6.1 | Base de datos local |
| DataStore Preferences | 1.1.1 | Ajustes |
| Java-WebSocket | 1.5.7 | Cliente WebSocket |
| mysql-connector-java | 5.1.49 | JDBC a MySQL/MariaDB |
| JUnit / org.json | 4.13.2 / 20240303 | Pruebas |

## 4.2 Mapa de archivos

```
app/src/main/java/com/voltaje/esp32/
├── VoltajeApp.kt            Application: BD, ajustes, canales de notificación
├── MainActivity.kt          Única actividad, 3 pestañas
├── data/
│   ├── Lectura.kt           Entidad Room "lecturas"
│   ├── LecturaDao.kt        Consultas a la BD local
│   ├── AppDatabase.kt       Base Room (singleton)
│   └── Ajustes.kt           Ajustes (DataStore) + id del teléfono
├── net/
│   ├── EspCliente.kt        Cliente WebSocket hacia el ESP32
│   ├── NsdBuscador.kt       Descubre el ESP32 por mDNS
│   └── MensajeParser.kt     Interpreta los mensajes JSON / texto
├── mysql/
│   └── MySqlRepositorio.kt  Inserción por lotes en MySQL (JDBC)
├── service/
│   ├── ServidorService.kt   Servicio en primer plano: conexión, guardado, sincronización
│   └── EstadoServidor.kt    Estado compartido en vivo (StateFlow)
└── ui/
    ├── MainViewModel.kt     Puente entre interfaz y datos
    ├── PantallaEnVivo.kt    Pestaña "En vivo"
    ├── PantallaHistorial.kt Pestaña "Historial"
    ├── PantallaAjustes.kt   Pestaña "Ajustes"
    ├── GraficaVoltaje.kt    Gráfica de línea (Canvas)
    └── Theme.kt             Colores y tema claro/oscuro
```

---

## 4.3 Arranque

### `VoltajeApp.kt`
Clase `Application`, se crea una vez por proceso.
| Miembro | Descripción |
|---|---|
| `db` | Instancia única de `AppDatabase` (perezosa) |
| `ajustesRepo` | Repositorio de ajustes |
| `onCreate()` | Crea los canales de notificación `servidor` (prioridad baja, notificación fija) y `alarma` (alta) |

### `MainActivity.kt`
Única actividad. Pide permiso de notificaciones (Android 13+), dibuja un `Scaffold` con `NavigationBar` de 3
pestañas (*En vivo*, *Historial*, *Ajustes*) y pasa el `MainViewModel` a cada pantalla. La pestaña activa se
conserva al girar la pantalla (`rememberSaveable`).

---

## 4.4 Datos (`data/`)

### `Lectura.kt`
Entidad Room de la tabla `lecturas` (ver [07](07-base-de-datos-y-protocolo.md)): `id`, `timestamp`,
`dispositivo`, `vrms`, `frecuencia`, `sincronizada`. Índices en `timestamp`, `dispositivo`, `sincronizada`.

### `LecturaDao.kt`
| Función | SQL / propósito |
|---|---|
| `insertar(l)` | Inserta una lectura |
| `observarRango(desde, hasta, disp, limite)` | Lecturas del periodo (más nuevas primero), reactivo |
| `observarResumen(...)` | `COUNT, MIN, MAX, AVG` del periodo → `Resumen` |
| `obtenerRango(...)` | Lista ascendente para CSV |
| `observarDispositivos()` | Nombres distintos para filtros |
| `observarTotal()` / `observarPendientes()` | Conteos para la pantalla |
| `pendientes(n)` | Las primeras `n` con `sincronizada = 0` |
| `marcarSincronizadas(ids)` | `UPDATE ... SET sincronizada = 1` |
| `borrarAnterioresA(t)` | Retención: borra **solo** lo ya sincronizado |
| `borrarTodo()` | Vacía la base local |

### `AppDatabase.kt`
`@Database(version = 1, exportSchema = true)`. `obtener(context)` crea el singleton `voltaje.db`.
El esquema exportado está en `app/schemas/.../1.json`.

### `Ajustes.kt`
* `ConfigMySql`: `habilitado, host, puerto, base, usuario, contrasena`.
* `Ajustes` (valores por defecto):

| Campo | Defecto | Uso |
|---|---|---|
| `ipEsp32` | `""` | IP del ESP32; vacío = búsqueda automática |
| `puertoEsp32` | 8080 | Puerto del servidor del ESP32 |
| `alarmaMin` / `alarmaMax` | 110 / 135 V | Rango normal |
| `factorCalibracion` | 1.0 | Multiplica el valor recibido |
| `intervaloGuardadoMs` | 1000 | Mínimo entre lecturas guardadas por dispositivo |
| `retencionDias` | 30 | Borrar lo sincronizado más viejo (0 = nunca) |
| `mysql` | desactivado | Conexión MySQL |
| `tipoAlarma` | 0 (Sirena) | Alarma del indicador |
| `melodiaAlarma` | `""` | Melodía personalizada |

* `AjustesRepository`: `ajustes` (Flow), `guardar(a)`, `telefonoId()` (genera una sola vez `tel-xxxxxxxx`).

---

## 4.5 Red (`net/`)

### `EspCliente.kt`
Hereda de `WebSocketClient` (Java-WebSocket) y se conecta a `ws://host:puerto/`.
* `connectionLostTimeout = 20`: ping periódico; cierra si el ESP32 no responde.
* `onMessage` → callback `alRecibir(texto)`; `onClose` → `alCerrar(motivo)`.

### `NsdBuscador.kt`
`suspend fun buscar(timeoutMs = 6000): EspEncontrado?`
1. `NsdManager.discoverServices("_voltaje._tcp")`.
2. Al encontrar un servicio, `resolveService` obtiene IP y puerto.
3. Devuelve `EspEncontrado(host, puerto, nombre)` o `null` si se acaba el tiempo; siempre detiene la búsqueda.

### `MensajeParser.kt`
`parsear(texto): LecturaEntrante?`
* JSON: busca el voltaje en `vrms`, `v`, `voltaje` o `voltage`; frecuencia en `freq`, `f`, `frecuencia`, `hz`;
  `id` opcional (máx. 40 caracteres).
* Texto plano: un número (acepta coma decimal).
* Rechaza vacío, JSON roto, sin voltaje, negativo, `NaN`, infinito o > 10 000 V.
* Los comandos `{"cmd":...}` no traen voltaje → devuelve `null` (se ignoran).

---

## 4.6 MySQL (`mysql/MySqlRepositorio.kt`)

| Función | Descripción |
|---|---|
| `url(c)` | `jdbc:mysql://host:puerto/base?useSSL=false&connectTimeout=8000&socketTimeout=15000&characterEncoding=UTF-8&rewriteBatchedStatements=true` |
| `obtenerConexion(c)` | Reutiliza la conexión si sigue válida y la configuración no cambió |
| `asegurarTabla(cn)` | `CREATE TABLE IF NOT EXISTS lecturas` (una vez por conexión) |
| `probar(c)` | Conecta, verifica la tabla y cuenta filas (botón *Probar conexión*) |
| `enviar(c, telefonoId, lote)` | `INSERT IGNORE` por lotes; si falla cierra la conexión y lanza el error |
| `cerrar()` | Cierra la conexión |

Todo corre en `Dispatchers.IO`.

---

## 4.7 Servicio (`service/`)

### `EstadoServidor.kt`
Objeto singleton con un `StateFlow<Estado>` que comparten servicio e interfaz.

| Campo de `Estado` | Significado |
|---|---|
| `activo` | Servicio encendido |
| `buscando` / `conectado` | Estado de la conexión con el ESP32 |
| `espDireccion` | `IP:puerto` del ESP32 |
| `ultima` | Última `LecturaEnVivo` |
| `recientes` | Puntos de los últimos 2 min (máx. 2000) |
| `sesionTotal/Min/Max/Suma` | Estadísticas de la sesión; `sesionPromedio` calculado |
| `error` | Último error de conexión |
| `mysql` | `EstadoMySql(habilitado, conectado, ultimoEnvio, error)` |

`registrar(l)` agrega un punto y actualiza estadísticas; `reiniciarSesion()` las limpia.

### `ServidorService.kt` (servicio en primer plano, tipo `dataSync`)
| Parte | Descripción |
|---|---|
| `onStartCommand` | Acciones: conectar (por defecto), `DETENER`, `SINCRONIZAR`, `PROBAR_ALARMA`. `START_STICKY` |
| `iniciar()` | Toma *locks*, observa ajustes (reconecta si cambia IP/puerto; envía la alarma si cambió), lanza las corrutinas |
| `bucleConexion()` | Bucle infinito: destino = IP de Ajustes → mDNS → última IP buena; `connectBlocking(6 s)`; espera cierre o cambio de ajustes con `select`; reintenta en 2–4 s |
| `procesarMensaje()` | Parsea, aplica calibración, actualiza estado en vivo, encola para Room según el intervalo, revisa alarma |
| Canal `aGuardar` | Cola de hasta 5000 lecturas; una corrutina las inserta en Room |
| `bucleSincronizacion()` | Envía pendientes a MySQL en lotes de 200; espera 3 s sin pendientes, 10 s tras error |
| `enviarConfigAlarma()` | Manda `{"cmd":"alarma","tipo","melodia"}` al sensor; si no hay conexión queda pendiente |
| `limpiarAntiguas()` | Cada hora aplica la retención |
| `alarma()` | Notificación "Voltaje fuera de rango" (máx. 1 por minuto) |
| `actualizarNotificacion()` | Notificación fija con el último voltaje (cada 2 s) y botón *Desconectar* |
| `tomarLocks()` | `MulticastLock` (mDNS), `WifiLock` de alto rendimiento, `WakeLock` parcial |
| `detenerTodo()` | Cierra el cliente y libera los *locks* |

---

## 4.8 Interfaz (`ui/`)

### `MainViewModel.kt`
Expone `estado`, `ajustes`, `filtro`, `lecturas`, `resumen`, `dispositivos`, `conteos` (total, pendientes).
Acciones: `iniciarServidor()`, `detenerServidor()`, `reiniciarSesion()`, `guardarAjustes()`, `probarMySql()`,
`sincronizarAhora()`, `probarAlarma()`, `borrarHistorial()`, `exportarCsv()` (genera
`voltaje_AAAAMMDD_HHMM.csv` y lo comparte con `FileProvider`). `Periodo` y `Filtro.rango()` traducen
"Hoy / 24 h / 7 días / 30 días / Todo" a fechas.

### `PantallaEnVivo.kt`
1. Tarjeta de conexión: indicador de color, `ws://IP:puerto/`, errores, botón *Conectar/Desconectar*.
2. Voltaje grande (rojo fuera de rango), frecuencia, dispositivo, hora, mín/prom/máx.
3. Gráfica de 2 minutos con *Reiniciar*.
4. Base de datos: lecturas locales, estado MySQL, pendientes, último envío, *Sincronizar ahora*.

### `PantallaHistorial.kt`
Filtros por periodo y dispositivo, resumen, gráfica (reducida a ~400 puntos), *Exportar CSV*, *Borrar*
(con confirmación) y lista de hasta 500 lecturas con ícono ✔ enviada / ↑ pendiente.

### `PantallaAjustes.kt`
Tarjetas: **ESP32** (IP, puerto), **Medición** (alarma mín/máx, calibración, intervalo, retención),
**MySQL** (interruptor, IP, puerto, base, usuario, contraseña oculta, *Probar conexión*),
**Alarma del indicador** (5 tipos, melodía, *Guardar y probar alarma*). Valida todo y marca en rojo lo inválido.

### `GraficaVoltaje.kt`
Gráfica en `Canvas` sin librerías: franja verde del rango, 5 líneas guía con etiquetas, línea del voltaje.

### `Theme.kt`
Esquemas de color claro (ámbar) y oscuro (amarillo sobre azul marino); colores `Amarillo`, `Verde`, `Rojo`.

---

## 4.9 Recursos y manifiesto

| Archivo | Contenido |
|---|---|
| `AndroidManifest.xml` | Permisos, `VoltajeApp`, `MainActivity`, `ServidorService` (`dataSync`), `FileProvider` |
| `res/values/strings.xml` | Nombre "Voltaje ESP32" |
| `res/drawable/ic_frente.xml`, `ic_notificacion.xml` | Ícono (rayo) |
| `res/mipmap-anydpi-v26/ic_launcher.xml` | Ícono adaptativo |
| `res/xml/file_paths.xml` | Carpeta `cache/exportes/` para el CSV |

**Permisos:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` (mDNS),
`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK`.

## 4.10 Pruebas
`app/src/test/.../MensajeParserTest.kt` — 4 pruebas: JSON completo, claves alternativas, texto plano y
mensajes inválidos. Ejecutar: `gradlew.bat testDebugUnitTest`.
