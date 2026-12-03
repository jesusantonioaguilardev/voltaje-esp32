// VERSIÓN 1 (histórica) — app/src/main/java/com/voltaje/esp32/service/ServidorService.kt
// Servicio en primer plano de la v1: levantaba el SERVIDOR WebSocket en el teléfono,
// guardaba cada lectura en Room y sincronizaba con MySQL.
// Compárese con la versión actual (v2), donde el servicio es CLIENTE del ESP32.
package com.voltaje.esp32.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.voltaje.esp32.MainActivity
import com.voltaje.esp32.R
import com.voltaje.esp32.VoltajeApp
import com.voltaje.esp32.data.Ajustes
import com.voltaje.esp32.data.Lectura
import com.voltaje.esp32.mysql.MySqlRepositorio
import com.voltaje.esp32.net.IpUtils
import com.voltaje.esp32.net.MensajeParser
import com.voltaje.esp32.net.NsdAnunciador
import com.voltaje.esp32.net.VoltajeWebSocketServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Servicio en primer plano: levanta el servidor WebSocket, guarda cada lectura en Room
 * (respaldo local) y sincroniza las pendientes con MySQL.
 */
class ServidorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as VoltajeApp
    private val dao by lazy { app.db.lecturaDao() }

    private var servidor: VoltajeWebSocketServer? = null
    private var nsd: NsdAnunciador? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val ajustes = MutableStateFlow(Ajustes())
    private val ultimoGuardado = ConcurrentHashMap<String, Long>()
    private val aGuardar = Channel<Lectura>(capacity = 5000)
    private val despertarSync = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var ultimaNotificacion = 0L
    @Volatile private var ultimaAlarma = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACCION_DETENER) {
            detenerTodo()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this, ID_NOTIF, notificacion("Iniciando servidor…"),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (intent?.action == ACCION_SINCRONIZAR) despertarSync.trySend(Unit)
        if (servidor == null) iniciar()
        return START_STICKY
    }

    private fun iniciar() {
        EstadoServidor.actualizar { it.copy(iniciando = true, error = null) }
        tomarLocks()
        scope.launch { app.ajustesRepo.ajustes.collect { ajustes.value = it } }
        scope.launch {
            val a = app.ajustesRepo.ajustes.first()
            ajustes.value = a
            arrancarServidor(a.puerto)
            limpiarAntiguas()
        }
        scope.launch {
            for (l in aGuardar) {
                dao.insertar(l)
                despertarSync.trySend(Unit)
            }
        }
        scope.launch { bucleSincronizacion() }
    }

    private fun arrancarServidor(puerto: Int) {
        val s = VoltajeWebSocketServer(
            puerto = puerto,
            alIniciar = {
                EstadoServidor.actualizar {
                    it.copy(corriendo = true, iniciando = false, puerto = puerto, ip = IpUtils.ipLocal(), error = null)
                }
                nsd = NsdAnunciador(this).also { it.anunciar(puerto) }
                actualizarNotificacion(forzar = true)
            },
            alCambiarClientes = { lista -> EstadoServidor.actualizar { it.copy(clientes = lista) } },
            alRecibir = ::procesarMensaje,
            alFallar = { e ->
                EstadoServidor.actualizar {
                    it.copy(corriendo = false, iniciando = false, error = "No se pudo abrir el puerto $puerto: ${e.message}")
                }
            },
        )
        servidor = s
        s.start()
    }

    private fun procesarMensaje(direccion: String, texto: String): Boolean {
        val entrada = MensajeParser.parsear(texto) ?: return false
        val a = ajustes.value
        val ahora = System.currentTimeMillis()
        val dispositivo = entrada.dispositivo ?: direccion
        val vrms = entrada.vrms * a.factorCalibracion
        EstadoServidor.registrar(LecturaEnVivo(ahora, dispositivo, vrms, entrada.frecuencia))

        val previo = ultimoGuardado[dispositivo] ?: 0L
        if (ahora - previo >= a.intervaloGuardadoMs) {
            ultimoGuardado[dispositivo] = ahora
            aGuardar.trySend(Lectura(timestamp = ahora, dispositivo = dispositivo, vrms = vrms, frecuencia = entrada.frecuencia))
        }
        if (vrms < a.alarmaMin || vrms > a.alarmaMax) alarma(dispositivo, vrms, a)
        actualizarNotificacion()
        return true
    }

    private suspend fun bucleSincronizacion() {
        val mysql = MySqlRepositorio()
        try {
            while (scope.isActive) {
                val cfg = ajustes.value.mysql
                if (!cfg.habilitado) {
                    EstadoServidor.actualizar { it.copy(mysql = EstadoMySql()) }
                    mysql.cerrar()
                    esperar(5_000)
                    continue
                }
                val pendientes = dao.pendientes(200)
                if (pendientes.isEmpty()) {
                    EstadoServidor.actualizar { it.copy(mysql = it.mysql.copy(habilitado = true)) }
                    esperar(3_000)
                    continue
                }
                try {
                    mysql.enviar(cfg, app.ajustesRepo.telefonoId(), pendientes)
                    dao.marcarSincronizadas(pendientes.map { it.id })
                    EstadoServidor.actualizar {
                        it.copy(mysql = EstadoMySql(true, true, System.currentTimeMillis(), null))
                    }
                } catch (e: Exception) {
                    EstadoServidor.actualizar {
                        it.copy(mysql = it.mysql.copy(habilitado = true, conectado = false, error = e.message ?: e.toString()))
                    }
                    esperar(10_000)
                }
            }
        } finally {
            mysql.cerrar()
        }
    }

    /** Espera el tiempo indicado o hasta que llegue una lectura nueva / se pida sincronizar. */
    private suspend fun esperar(ms: Long) {
        withTimeoutOrNull(ms) { despertarSync.receive() }
        delay(300) // juntar varias lecturas en un mismo lote
    }

    private suspend fun limpiarAntiguas() {
        while (scope.isActive) {
            val dias = ajustes.value.retencionDias
            if (dias > 0) dao.borrarAnterioresA(System.currentTimeMillis() - dias * 86_400_000L)
            delay(3_600_000)
        }
    }

    @SuppressLint("MissingPermission")
    private fun alarma(dispositivo: String, vrms: Double, a: Ajustes) {
        val ahora = System.currentTimeMillis()
        if (ahora - ultimaAlarma < 60_000 || !puedeNotificar()) return
        ultimaAlarma = ahora
        val n = NotificationCompat.Builder(this, VoltajeApp.CANAL_ALARMA)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Voltaje fuera de rango")
            .setContentText(
                String.format(Locale.US, "%s: %.1f V (rango %.0f–%.0f V)", dispositivo, vrms, a.alarmaMin, a.alarmaMax)
            )
            .setContentIntent(abrirApp())
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(this).notify(ID_ALARMA, n)
    }

    @SuppressLint("MissingPermission")
    private fun actualizarNotificacion(forzar: Boolean = false) {
        val ahora = System.currentTimeMillis()
        if (!forzar && ahora - ultimaNotificacion < 2_000) return
        ultimaNotificacion = ahora
        if (!puedeNotificar() || servidor == null) return
        val e = EstadoServidor.estado.value
        val texto = e.ultima?.let { String.format(Locale.US, "%.1f V · %s", it.vrms, it.dispositivo) }
            ?: "Esperando ESP32 en ${e.ip ?: "?"}:${e.puerto}"
        NotificationManagerCompat.from(this).notify(ID_NOTIF, notificacion(texto))
    }

    private fun puedeNotificar() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun abrirApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notificacion(texto: String): Notification {
        val detener = PendingIntent.getService(
            this, 1, Intent(this, ServidorService::class.java).setAction(ACCION_DETENER), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, VoltajeApp.CANAL_SERVIDOR)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Servidor de voltaje activo")
            .setContentText(texto)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(abrirApp())
            .addAction(0, "Detener", detener)
            .build()
    }

    @SuppressLint("WakelockTimeout")
    private fun tomarLocks() {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wifi.createMulticastLock("voltaje-nsd").apply { setReferenceCounted(false); acquire() }
        @Suppress("DEPRECATION")
        wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "voltaje-wifi").apply {
            setReferenceCounted(false); acquire()
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "voltaje:servidor").apply {
            setReferenceCounted(false); acquire()
        }
    }

    private fun detenerTodo() {
        nsd?.detener(); nsd = null
        val s = servidor
        servidor = null
        if (s != null) Thread { try { s.stop(1000) } catch (_: Exception) {} }.start()
        try { multicastLock?.release() } catch (_: Exception) {}
        try { wifiLock?.release() } catch (_: Exception) {}
        try { wakeLock?.release() } catch (_: Exception) {}
        multicastLock = null; wifiLock = null; wakeLock = null
        EstadoServidor.actualizar { it.copy(corriendo = false, iniciando = false, clientes = emptyList()) }
    }

    override fun onDestroy() {
        detenerTodo()
        aGuardar.close()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ID_NOTIF = 1
        private const val ID_ALARMA = 2
        const val ACCION_DETENER = "com.voltaje.esp32.DETENER"
        const val ACCION_SINCRONIZAR = "com.voltaje.esp32.SINCRONIZAR"

        fun iniciar(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, ServidorService::class.java))

        fun detener(context: Context) {
            context.startService(Intent(context, ServidorService::class.java).setAction(ACCION_DETENER))
        }
    }
}
