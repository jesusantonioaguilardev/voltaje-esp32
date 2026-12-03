package com.voltaje.esp32.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voltaje.esp32.VoltajeApp
import com.voltaje.esp32.data.Ajustes
import com.voltaje.esp32.data.Lectura
import com.voltaje.esp32.data.Resumen
import com.voltaje.esp32.mysql.MySqlRepositorio
import com.voltaje.esp32.service.EstadoServidor
import com.voltaje.esp32.service.ServidorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Periodo(val etiqueta: String) { HOY("Hoy"), H24("24 h"), D7("7 días"), D30("30 días"), TODO("Todo") }

data class Filtro(val periodo: Periodo = Periodo.HOY, val dispositivo: String? = null) {
    fun rango(ahora: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val desde = when (periodo) {
            Periodo.HOY -> Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            Periodo.H24 -> ahora - 86_400_000L
            Periodo.D7 -> ahora - 7 * 86_400_000L
            Periodo.D30 -> ahora - 30 * 86_400_000L
            Periodo.TODO -> 0L
        }
        return desde to Long.MAX_VALUE
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VoltajeApp
    private val dao = app.db.lecturaDao()

    val estado = EstadoServidor.estado

    val ajustes: StateFlow<Ajustes> = app.ajustesRepo.ajustes
        .stateIn(viewModelScope, SharingStarted.Eagerly, Ajustes())

    val filtro = MutableStateFlow(Filtro())

    val lecturas: StateFlow<List<Lectura>> = filtro.flatMapLatest { f ->
        val (desde, hasta) = f.rango()
        dao.observarRango(desde, hasta, f.dispositivo)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val resumen: StateFlow<Resumen?> = filtro.flatMapLatest { f ->
        val (desde, hasta) = f.rango()
        dao.observarResumen(desde, hasta, f.dispositivo)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val dispositivos = dao.observarDispositivos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** (total guardadas en el teléfono, pendientes de enviar a MySQL) */
    val conteos = combine(dao.observarTotal(), dao.observarPendientes()) { t, p -> t to p }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0 to 0)

    val mensajePruebaMySql = MutableStateFlow<String?>(null)
    val probandoMySql = MutableStateFlow(false)

    fun iniciarServidor() = ServidorService.iniciar(app)
    fun detenerServidor() = ServidorService.detener(app)
    fun reiniciarSesion() = EstadoServidor.reiniciarSesion()

    /** Guarda los ajustes. Si cambió la IP o el puerto del ESP32, el servicio se reconecta solo. */
    fun guardarAjustes(a: Ajustes) = viewModelScope.launch {
        app.ajustesRepo.guardar(a)
    }

    fun probarMySql(a: Ajustes) = viewModelScope.launch {
        probandoMySql.value = true
        mensajePruebaMySql.value = null
        val repo = MySqlRepositorio()
        val r = repo.probar(a.mysql)
        repo.cerrar()
        mensajePruebaMySql.value = r.fold(
            onSuccess = { "✅ $it" },
            onFailure = { "❌ No se pudo conectar: ${it.message ?: it.javaClass.simpleName}" },
        )
        probandoMySql.value = false
    }

    fun sincronizarAhora() {
        if (estado.value.activo) {
            app.startService(Intent(app, ServidorService::class.java).setAction(ServidorService.ACCION_SINCRONIZAR))
        }
    }

    fun borrarHistorial() = viewModelScope.launch { dao.borrarTodo() }

    /**
     * Guarda los ajustes y pide al ESP32 indicador que toque la alarma unos segundos.
     * Devuelve false si la app no está conectada al ESP32 sensor.
     */
    fun probarAlarma(a: Ajustes): Boolean {
        if (!estado.value.conectado) return false
        viewModelScope.launch {
            app.ajustesRepo.guardar(a)
            app.startService(Intent(app, ServidorService::class.java).setAction(ServidorService.ACCION_PROBAR_ALARMA))
        }
        return true
    }

    /** Genera un CSV con las lecturas del filtro actual y devuelve un Intent para compartirlo. */
    suspend fun exportarCsv(): Intent? = withContext(Dispatchers.IO) {
        val f = filtro.value
        val (desde, hasta) = f.rango()
        val filas = dao.obtenerRango(desde, hasta, f.dispositivo)
        if (filas.isEmpty()) return@withContext null
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val dir = File(app.cacheDir, "exportes").apply { mkdirs() }
        val archivo = File(dir, "voltaje_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}.csv")
        archivo.bufferedWriter().use { w ->
            w.write("fecha,dispositivo,vrms,frecuencia,enviada_mysql\n")
            for (l in filas) {
                w.write("${fmt.format(Date(l.timestamp))},${l.dispositivo.replace(",", " ")},")
                w.write(String.format(Locale.US, "%.2f,%s,%s\n", l.vrms, l.frecuencia?.let { String.format(Locale.US, "%.2f", it) } ?: "", if (l.sincronizada) "si" else "no"))
            }
        }
        val uri: Uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", archivo)
        Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, archivo.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
