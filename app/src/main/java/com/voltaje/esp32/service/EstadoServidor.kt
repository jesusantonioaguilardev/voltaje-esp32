package com.voltaje.esp32.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Punto(val timestamp: Long, val vrms: Double)

data class LecturaEnVivo(val timestamp: Long, val dispositivo: String, val vrms: Double, val frecuencia: Double?)

data class EstadoMySql(
    val habilitado: Boolean = false,
    val conectado: Boolean = false,
    val ultimoEnvio: Long? = null,
    val error: String? = null,
)

data class Estado(
    /** El servicio está encendido (intentando conectarse o conectado al ESP32). */
    val activo: Boolean = false,
    /** Buscando el ESP32 en la red o intentando conectar. */
    val buscando: Boolean = false,
    /** Conectado al servidor WebSocket del ESP32. */
    val conectado: Boolean = false,
    /** Dirección del ESP32 ("192.168.x.x:8080") cuando se conoce. */
    val espDireccion: String? = null,
    val ultima: LecturaEnVivo? = null,
    /** Puntos de los últimos 2 minutos para la gráfica en vivo. */
    val recientes: List<Punto> = emptyList(),
    val sesionTotal: Int = 0,
    val sesionMin: Double? = null,
    val sesionMax: Double? = null,
    val sesionSuma: Double = 0.0,
    val error: String? = null,
    val mysql: EstadoMySql = EstadoMySql(),
) {
    val sesionPromedio: Double? get() = if (sesionTotal > 0) sesionSuma / sesionTotal else null
}

/** Estado compartido entre el servicio y la interfaz. */
object EstadoServidor {
    private const val VENTANA_MS = 120_000L
    private val _estado = MutableStateFlow(Estado())
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    fun actualizar(f: (Estado) -> Estado) = _estado.update(f)

    fun registrar(l: LecturaEnVivo) = _estado.update { e ->
        val corte = l.timestamp - VENTANA_MS
        e.copy(
            ultima = l,
            recientes = (e.recientes.filter { it.timestamp >= corte } + Punto(l.timestamp, l.vrms)).takeLast(2000),
            sesionTotal = e.sesionTotal + 1,
            sesionMin = minOf(e.sesionMin ?: l.vrms, l.vrms),
            sesionMax = maxOf(e.sesionMax ?: l.vrms, l.vrms),
            sesionSuma = e.sesionSuma + l.vrms,
        )
    }

    fun reiniciarSesion() = _estado.update {
        it.copy(recientes = emptyList(), sesionTotal = 0, sesionMin = null, sesionMax = null, sesionSuma = 0.0)
    }
}
