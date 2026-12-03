# 8. Hardware y conexiones

## 8.1 Lista de materiales

| Pieza | Cant. | Para |
|---|---|---|
| ESP32-WROOM-32 DevKit (CP2102 o FTDI) | 2 | Sensor e indicador |
| Potenciómetro 10 kΩ (3 patas) | 1 | Simular el voltaje (pruebas) |
| Sensor de voltaje AC ZMPT101B | 1 | Medición real de la red (opcional) |
| LED (o el azul integrado en GPIO2) + resistencia 220 Ω | 1 | Brillo según el potenciómetro |
| LED RGB de 4 patas | 1 | Estado en el indicador |
| Resistencias 220 Ω | 3 | Canales del LED RGB |
| Buzzer **pasivo** | 1 | Alarma sonora |
| Protoboard, cables, 2 cables USB **de datos** | — | Montaje y programación |

## 8.2 ESP32 sensor

```mermaid
flowchart LR
    subgraph POT ["Potenciómetro 10 kΩ"]
        P1["Extremo 1"]
        PC["Centro (cursor)"]
        P2["Extremo 2"]
    end
    subgraph ESP ["ESP32 sensor"]
        V33["3V3"]
        G34["D34 (GPIO34, ADC1)"]
        GND["GND"]
        G2["D2 (GPIO2, LED)"]
    end
    P1 --- V33
    PC --- G34
    P2 --- GND
    G2 --- R["220 Ω"] --- LEDP["LED +"]
    LEDM["LED −"] --- GND
```

| Pieza | Pin del ESP32 |
|---|---|
| Potenciómetro extremo 1 | 3V3 |
| Potenciómetro **centro** | **D34** |
| Potenciómetro extremo 2 | GND |
| LED externo (opcional) | D2 → 220 Ω → LED(+); LED(−) → GND |

> **Importante (lección de las pruebas):** si la pata del centro no va a D34, la lectura solo da 0 % o 100 %.
> Al llegar al tope el potenciómetro puede unir 3V3 con GND y reiniciar el ESP32 (se desconecta del USB).
> Usa pines del **ADC1** (GPIO32–39); los del ADC2 no leen con el WiFi encendido. Nunca más de 3.3 V al pin.

### Con el sensor real ZMPT101B (versión 1)
| ZMPT101B | ESP32 |
|---|---|
| VCC | 3V3 (o 5 V si el módulo lo pide, cuidando que OUT no pase de 3.3 V) |
| GND | GND |
| OUT | D34 |

⚠️ La entrada del ZMPT101B va a 127 V AC: conectar sin energía y no tocar los bornes.

## 8.3 ESP32 indicador

| Pieza | Pin del ESP32 |
|---|---|
| LED RGB — R | D25 → 220 Ω → R |
| LED RGB — G | D26 → 220 Ω → G |
| LED RGB — B | D27 → 220 Ω → B |
| LED RGB — común (pata larga) | GND (cátodo común) o 3V3 (ánodo común + `ANODO_COMUN = true`) |
| Buzzer pasivo (+) | D23 |
| Buzzer pasivo (−) | GND |
| Botón | BOOT de la placa (GPIO0) |

Detalles y solución de problemas: [`esp32/indicador_ws/README.md`](../esp32/indicador_ws/README.md).

## 8.4 Drivers USB
| Chip USB de la placa | Driver | Cómo se resolvió |
|---|---|---|
| CP2102 (Silicon Labs) | CP210x 11.2.0.167 | Windows Update (aparece como COM5/COM11/COM12) |
| FT232 (FTDI) | FTDI 2.12.36.20 | Ya estaba; se reinstaló el puerto con `pnputil` (COM6) |
