package com.voltaje.esp32.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una lectura de voltaje recibida desde un ESP32 y guardada en la base local. */
@Entity(tableName = "lecturas", indices = [Index("timestamp"), Index("dispositivo"), Index("sincronizada")])
data class Lectura(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Hora del teléfono en milisegundos (epoch) al recibir la lectura. */
    val timestamp: Long,
    /** Identificador que envía el ESP32 (campo "id"), o la IP si no lo manda. */
    val dispositivo: String,
    /** Voltaje RMS ya multiplicado por el factor de calibración. */
    val vrms: Double,
    /** Frecuencia en Hz, si el ESP32 la envía. */
    val frecuencia: Double? = null,
    /** true cuando ya se insertó en el servidor MySQL. */
    val sincronizada: Boolean = false,
)
