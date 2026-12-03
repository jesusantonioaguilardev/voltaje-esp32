# 2. Arquitectura y diagramas

Todos los diagramas están en **Mermaid**: GitHub los dibuja automáticamente al abrir este archivo.

---

## 2.1 Diagrama de contexto

```mermaid
flowchart TB
    POT["Potenciómetro / ZMPT101B"] -->|voltaje analógico GPIO34| S
    S["ESP32 SENSOR<br/>potenciometro_ws.ino"]
    S -->|"WebSocket :8080<br/>{vrms,pos,apps}"| APP["App Android<br/>Voltaje ESP32"]
    S -->|"WebSocket :8080 / HTTP /api"| WEB["Navegador<br/>pagina_web.h"]
    S -->|"WebSocket :8080"| IND["ESP32 INDICADOR<br/>indicador_ws.ino"]
    IND --> LED["LED RGB"]
    IND --> BUZ["Buzzer pasivo"]
    APP -->|"JDBC :3306"| DB[("MariaDB<br/>voltaje_esp32.lecturas")]
    APP --> ROOM[("Room / SQLite<br/>voltaje.db")]
    APP -. "cmd alarma" .-> S
    WEB -. "cmd alarma" .-> S
    S -. "reenvía cmd" .-> IND
```

## 2.2 Diagrama de despliegue (dónde corre cada pieza)

```mermaid
flowchart LR
    subgraph ESP32_1 ["ESP32-WROOM-32 #1 (sensor)"]
        WS["WebSocketsServer :8080"]
        HTTP["WebServer :80"]
        MDNS["mDNS esp32-pot.local<br/>_voltaje._tcp, _http._tcp"]
    end
    subgraph ESP32_2 ["ESP32-WROOM-32 #2 (indicador)"]
        WSC["WebSocketsClient"]
        NVS[("NVS Preferences")]
    end
    subgraph Telefono ["Teléfono Android (1 a 4)"]
        SVC["ServidorService<br/>(cliente WebSocket)"]
        R[("Room")]
    end
    subgraph PC ["PC Windows"]
        MARIA[("MariaDB :3306")]
        EMU["Emulador Android<br/>(misma app)"]
        NAV["Navegador"]
    end
    WSC --> WS
    SVC --> WS
    EMU --> WS
    NAV --> HTTP
    NAV --> WS
    SVC --> MARIA
```

## 2.3 Arquitectura de la app Android (capas)

```mermaid
flowchart TB
    subgraph UI ["ui/ (Jetpack Compose)"]
        MA["MainActivity<br/>3 pestañas"]
        PV["PantallaEnVivo"]
        PH["PantallaHistorial"]
        PA["PantallaAjustes"]
        GR["GraficaVoltaje"]
        VM["MainViewModel"]
    end
    subgraph SERVICE ["service/"]
        SS["ServidorService<br/>(primer plano)"]
        EST["EstadoServidor<br/>(StateFlow)"]
    end
    subgraph NET ["net/"]
        EC["EspCliente<br/>WebSocket"]
        NB["NsdBuscador<br/>mDNS"]
        MP["MensajeParser"]
    end
    subgraph DATA ["data/"]
        AJ["AjustesRepository<br/>DataStore"]
        DAO["LecturaDao"]
        DBR[("AppDatabase<br/>Room")]
    end
    subgraph MYSQL ["mysql/"]
        MR["MySqlRepositorio<br/>JDBC"]
    end
    MA --> PV & PH & PA
    PV & PH & PA --> VM
    PV & PH --> GR
    VM --> EST
    VM --> DAO
    VM --> AJ
    VM -->|inicia / detiene| SS
    SS --> EC & NB & MP
    SS --> EST
    SS --> DAO
    SS --> AJ
    SS --> MR
    DAO --> DBR
```

**Patrón:** MVVM. La interfaz solo observa `StateFlow` (estado en vivo) y `Flow` de Room (historial);
toda la red y la base de datos viven en el servicio y los repositorios.

## 2.4 Secuencia: conexión de la app y recepción de lecturas

```mermaid
sequenceDiagram
    actor U as Usuario
    participant UI as PantallaEnVivo
    participant S as ServidorService
    participant N as NsdBuscador
    participant E as ESP32 sensor
    participant R as Room
    U->>UI: Conectar al ESP32
    UI->>S: startForegroundService()
    alt IP escrita en Ajustes
        S->>S: destino = IP de Ajustes
    else IP vacía
        S->>N: buscar("_voltaje._tcp", 6 s)
        N-->>S: 192.168.x.x:8080
    end
    S->>E: WebSocket connect ws://IP:8080/
    E-->>S: lectura inmediata {"vrms":..,"pos":..,"apps":..}
    loop cada segundo
        E-->>S: {"id":"esp32-pot","vrms":125.9,"pos":64,"apps":3}
        S->>S: MensajeParser + factor de calibración
        S->>UI: EstadoServidor.registrar() (pantalla en vivo)
        S->>R: insertar() si pasó el intervalo de guardado
        opt fuera de rango
            S->>U: notificación "Voltaje fuera de rango"
        end
    end
    E--xS: conexión perdida
    S->>S: espera 2 s y vuelve a buscar/conectar
```

## 2.5 Secuencia: sincronización con MySQL

```mermaid
sequenceDiagram
    participant S as ServidorService
    participant R as Room
    participant M as MySqlRepositorio
    participant DB as MariaDB
    loop mientras el servicio está activo
        S->>R: pendientes(200)
        alt no hay pendientes
            S->>S: espera 3 s o una lectura nueva
        else hay pendientes
            S->>M: enviar(config, telefonoId, lote)
            M->>DB: CREATE TABLE IF NOT EXISTS (1 vez)
            M->>DB: INSERT IGNORE ... (executeBatch)
            alt OK
                S->>R: marcarSincronizadas(ids)
            else error de red / credenciales
                S->>S: guarda el error, espera 10 s y reintenta
            end
        end
    end
```

## 2.6 Secuencia: cambiar la alarma del indicador

```mermaid
sequenceDiagram
    actor U as Usuario
    participant A as App o Página web
    participant S as ESP32 sensor
    participant I as ESP32 indicador
    U->>A: elige tipo / melodía → Guardar y probar
    A->>S: {"cmd":"alarma","tipo":3,"melodia":"do re mi…"}
    S->>S: guarda ultimaConfigAlarma
    S-->>I: reenvía el mismo JSON (broadcast)
    I->>I: guarda en NVS, convierte la melodía en notas
    A->>S: {"cmd":"probar"}
    S-->>I: reenvía
    I->>I: suena 6 s
    Note over S,I: Si el indicador se conecta después,<br/>el sensor le manda ultimaConfigAlarma
```

## 2.7 Estados de la conexión en la app

```mermaid
stateDiagram-v2
    [*] --> Desconectado
    Desconectado --> Buscando: Conectar al ESP32
    Buscando --> Conectando: IP encontrada / escrita
    Buscando --> Buscando: no encontrado (reintenta 4 s)
    Conectando --> Conectado: handshake OK
    Conectando --> Buscando: falla (reintenta 3 s)
    Conectado --> Buscando: conexión perdida (2 s)
    Conectado --> Buscando: cambió IP/puerto en Ajustes
    Buscando --> Desconectado: Desconectar
    Conectado --> Desconectado: Desconectar
```

## 2.8 Estados del indicador (LED y buzzer)

```mermaid
stateDiagram-v2
    [*] --> SIN_CONEXION
    SIN_CONEXION: Azul parpadeando, sin sonido
    NORMAL: Verde
    CERCA: Amarillo (a menos de 5 V de un límite)
    FUERA: Rojo parpadeando + alarma elegida
    SIN_CONEXION --> NORMAL: llega lectura en rango
    NORMAL --> CERCA: v < min+5 o v > max-5
    CERCA --> NORMAL
    CERCA --> FUERA: v < 110 o v > 135
    NORMAL --> FUERA
    FUERA --> CERCA
    FUERA --> NORMAL
    NORMAL --> SIN_CONEXION: 5 s sin datos
    CERCA --> SIN_CONEXION
    FUERA --> SIN_CONEXION
    FUERA --> FUERA: botón BOOT = silenciar
```

## 2.9 Flujo de procesamiento de una lectura en el ESP32 sensor

```mermaid
flowchart TD
    A["Cada 20 ms: 9 muestras analogReadMilliVolts(GPIO34)"] --> B["Quitar la mayor y la menor<br/>promediar las 7 restantes"]
    B --> C{"¿Cambio > 800 mV<br/>respecto al filtrado?"}
    C -- "sí y aún no dura 10 muestras" --> D["Ignorar (posible falso contacto)"]
    C -- "no, o ya duró 200 ms" --> E["EMA: filtrado += 0.2 × (nuevo − filtrado)"]
    E --> F["Posición = (mV − 150) / 3000, limitada a 0..1"]
    F --> G["LED GPIO2: brillo = posición^2.2 × 255"]
    F --> H["Cada 1 s: vrms = posición × 3.3 × ESCALA_POT"]
    H --> I["broadcastTXT a todos los clientes"]
```

## 2.10 Modelo de datos (entidad-relación)

```mermaid
erDiagram
    LECTURA_LOCAL {
        INTEGER id PK
        INTEGER timestamp
        TEXT dispositivo
        REAL vrms
        REAL frecuencia "nulo"
        INTEGER sincronizada "0 o 1"
    }
    LECTURA_MYSQL {
        BIGINT id PK
        VARCHAR telefono_id "UNIQUE con id_local"
        BIGINT id_local
        VARCHAR dispositivo
        DECIMAL vrms
        DECIMAL frecuencia "nulo"
        DATETIME fecha
        BIGINT timestamp_ms
        TIMESTAMP recibido_en
    }
    LECTURA_LOCAL ||--o| LECTURA_MYSQL : "se copia como (telefono_id, id_local)"
```

## 2.11 Decisiones de diseño

| Decisión | Alternativas | Por qué |
|---|---|---|
| ESP32 como **servidor** WebSocket (v2) | Teléfono como servidor (v1), MQTT | No depende de la IP del teléfono, admite varios clientes y no requiere broker |
| **WebSocket** | HTTP polling, MQTT, Bluetooth | Tiempo real con poca carga; la web tiene respaldo HTTP |
| **mDNS** para descubrir | IP fija | En redes escolares la IP cambia y no se puede reservar |
| **Room** como cola local | Enviar directo a MySQL | No se pierden datos si MySQL o la red fallan |
| **JDBC directo** a MySQL | API PHP intermedia | Menos piezas en la red local (decisión del usuario) |
| Driver **mysql-connector 5.1.49** | 8.x | El 8.x usa clases que no existen en Android |
| **Foreground service** | WorkManager | Necesita conexión continua y recibir cada segundo |
| Indicador como **otro cliente** del sensor | Que la app le reenvíe | Funciona aunque no haya ningún teléfono abierto |
