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
import com.voltaje.esp32.net.EspCliente
import com.voltaje.esp32.net.MensajeParser
import com.voltaje.esp32.net.NsdBuscador
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Servicio en primer plano: se conecta como CLIENTE al servidor WebSocket del ESP32
 * (lo busca por mDNS o usa la IP de Ajustes), guarda cada lectura en Room (respaldo
 * local) y sincroniza las pendientes con MySQL. Varias apps pueden conectarse al
 * mismo ESP32 a la vez.
 */
class ServidorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as VoltajeApp
    private val dao by lazy { app.db.lecturaDao() }

    @Volatile private var cliente: EspCliente? = null
    @Volatile private var iniciado = false
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val ajustes = MutableStateFlow(Ajustes())
    private val ultimoGuardado = ConcurrentHashMap<String, Long>()
    private val aGuardar = Channel<Lectura>(capacity = 5000)
    private val despertarSync = Channel<Unit>(Channel.CONFLATED)
    /** Se completa cuando hay que reconectar ya (cambiaron los ajustes). */
    @Volatile private var reconectarYa = CompletableDeferred<Unit>()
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
            this, ID_NOTIF, notificacion("Buscando ESP32…"),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (intent?.action == ACCION_SINCRONIZAR) despertarSync.trySend(Unit)
        if (!iniciado) iniciar()
        if (intent?.action == ACCION_PROBAR_ALARMA) scope.launch {
            delay(400) // deja que llegue a ajustes.value lo recién guardado
            enviarConfigAlarma()
            enviar("""{"cmd":"probar"}""")
        }
        return START_STICKY
    }

    // ---------------- Configuración de la alarma del ESP32 indicador ----------------
    // Solo se envía cuando el usuario la cambia (o pulsa Probar) para que un teléfono
    // que nunca la tocó no le quite al indicador la alarma que eligió otro teléfono.
    @Volatile private var configPendiente = false

    private fun enviar(texto: String): Boolean {
        val c = cliente ?: return false
        return try { if (c.isOpen) { c.send(texto); true } else false } catch (e: Exception) { false }
    }

    private fun enviarConfigAlarma() {
        val a = ajustes.value
        val json = org.json.JSONObject()
            .put("cmd", "alarma")
            .put("tipo", a.tipoAlarma)
            .put("melodia", a.melodiaAlarma)
            .toString()
        configPendiente = !enviar(json) // si no hay conexión, se manda al reconectar
    }

    private fun iniciar() {
        iniciado = true
        EstadoServidor.actualizar { it.copy(activo = true, buscando = true, error = null) }
        tomarLocks()
        scope.launch {
            var previo: Pair<String, Int>? = null
            var alarmaPrevia: Pair<Int, String>? = null
            app.ajustesRepo.ajustes.collect { a ->
                ajustes.value = a
                val destino = a.ipEsp32 to a.puertoEsp32
                if (previo != null && destino != previo) reconectarYa.complete(Unit)
                previo = destino
                val alarma = a.tipoAlarma to a.melodiaAlarma
                if (alarmaPrevia != null && alarma != alarmaPrevia) enviarConfigAlarma()
                alarmaPrevia = alarma
            }
        }
        scope.launch {
            ajustes.value = app.ajustesRepo.ajustes.first()
            limpiarAntiguas()
        }
        scope.launch {
            for (l in aGuardar) {
                dao.insertar(l)
                despertarSync.trySend(Unit)
            }
        }
        scope.launch { bucleConexion() }
        scope.launch { bucleSincronizacion() }
    }

    /**
     * Mantiene la conexión con el ESP32: lo busca (IP de Ajustes o mDNS), se conecta,
     * espera a que se cierre y vuelve a empezar. Nunca se rinde mientras el servicio esté activo.
     */
    private suspend fun bucleConexion() {
        val buscador = NsdBuscador(this)
        var ultimaIpBuena: String? = null
        while (scope.isActive && iniciado) {
            reconectarYa = CompletableDeferred()
            val a = ajustes.value
            EstadoServidor.actualizar { it.copy(buscando = true, conectado = false) }
            actualizarNotificacion(forzar = true)

            // 1) ¿A dónde conectarse?
            val destino: Pair<String, Int>? = when {
                a.ipEsp32.isNotBlank() -> a.ipEsp32.trim() to a.puertoEsp32
                else -> buscador.buscar(6_000)?.let { it.host to it.puerto }
                    ?: ultimaIpBuena?.let { it to a.puertoEsp32 }
            }
            if (destino == null) {
                EstadoServidor.actualizar {
                    it.copy(espDireccion = null, error = "No encontré el ESP32 en la red. Revisa que esté encendido y en el mismo WiFi, o escribe su IP en Ajustes.")
                }
                esperarOReconectar(4_000)
                continue
            }
            val (host, puerto) = destino
            EstadoServidor.actualizar { it.copy(espDireccion = "$host:$puerto") }

            // 2) Conectar
            val cerrado = CompletableDeferred<String>()
            val c = EspCliente(host, puerto, alRecibir = { procesarMensaje(host, it) }, alCerrar = { cerrado.complete(it) })
            val ok = withContext(Dispatchers.IO) {
                try { c.connectBlocking(6, TimeUnit.SECONDS) } catch (e: Exception) { false }
            }
            if (!ok) {
                try { c.close() } catch (_: Exception) {}
                EstadoServidor.actualizar { it.copy(error = "No se pudo conectar a ws://$host:$puerto/") }
                esperarOReconectar(3_000)
                continue
            }
            cliente = c
            ultimaIpBuena = host
            if (configPendiente) enviarConfigAlarma()
            EstadoServidor.actualizar { it.copy(buscando = false, conectado = true, error = null) }
            actualizarNotificacion(forzar = true)

            // 3) Esperar a que se cierre o a que cambien los ajustes
            val motivo = select {
                cerrado.onAwait { it }
                reconectarYa.onAwait { "ajustes cambiados" }
            }
            try { c.close() } catch (_: Exception) {}
            cliente = null
            EstadoServidor.actualizar {
                it.copy(conectado = false, error = if (motivo == "ajustes cambiados") null else "Se perdió la conexión: $motivo")
            }
            esperarOReconectar(2_000)
        }
    }

    private suspend fun esperarOReconectar(ms: Long) {
        withTimeoutOrNull(ms) { reconectarYa.await() }
    }

    private fun procesarMensaje(direccion: String, texto: String) {
        val entrada = MensajeParser.parsear(texto) ?: return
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
    }

    private suspend fun bucleSincronizacion() {
        val mysql = MySqlRepositorio()
        try {
            while (scope.isActive) {
                val cfg = ajustes.value.mysql
                if (!cfg.habilitado) {
                    EstadoServidor.actualizar { it.copy(mysql = EstadoMySql()) }
                    mysql.cerrar()
                    esperarSync(5_000)
                    continue
                }
                val pendientes = dao.pendientes(200)
                if (pendientes.isEmpty()) {
                    EstadoServidor.actualizar { it.copy(mysql = it.mysql.copy(habilitado = true)) }
                    esperarSync(3_000)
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
                    esperarSync(10_000)
                }
            }
        } finally {
            mysql.cerrar()
        }
    }

    /** Espera el tiempo indicado o hasta que llegue una lectura nueva / se pida sincronizar. */
    private suspend fun esperarSync(ms: Long) {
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
        if (!puedeNotificar() || !iniciado) return
        val e = EstadoServidor.estado.value
        val texto = when {
            e.conectado && e.ultima != null ->
                String.format(Locale.US, "%.1f V · %s", e.ultima.vrms, e.ultima.dispositivo)
            e.conectado -> "Conectado a ${e.espDireccion}"
            else -> "Buscando ESP32…"
        }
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
            .setContentTitle("Voltaje ESP32")
            .setContentText(texto)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(abrirApp())
            .addAction(0, "Desconectar", detener)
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
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "voltaje:cliente").apply {
            setReferenceCounted(false); acquire()
        }
    }

    private fun detenerTodo() {
        iniciado = false
        reconectarYa.complete(Unit)
        val c = cliente
        cliente = null
        if (c != null) Thread { try { c.close() } catch (_: Exception) {} }.start()
        try { multicastLock?.release() } catch (_: Exception) {}
        try { wifiLock?.release() } catch (_: Exception) {}
        try { wakeLock?.release() } catch (_: Exception) {}
        multicastLock = null; wifiLock = null; wakeLock = null
        EstadoServidor.actualizar { it.copy(activo = false, buscando = false, conectado = false) }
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
        const val ACCION_PROBAR_ALARMA = "com.voltaje.esp32.PROBAR_ALARMA"

        fun iniciar(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, ServidorService::class.java))

        fun detener(context: Context) {
            context.startService(Intent(context, ServidorService::class.java).setAction(ACCION_DETENER))
        }
    }
}
