// VERSIÓN 1 (histórica) — app/src/main/java/com/voltaje/esp32/net/NsdAnunciador.kt
// El teléfono se anunciaba en la red como "_voltaje._tcp" para que el ESP32 lo encontrara.
// En la v2 es al revés: el ESP32 se anuncia y la app lo busca (NsdBuscador.kt).
package com.voltaje.esp32.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log

/** Anuncia el servidor en la red como "_voltaje._tcp" (mDNS) para que el ESP32 lo encuentre. */
class NsdAnunciador(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var listener: NsdManager.RegistrationListener? = null

    fun anunciar(puerto: Int) {
        detener()
        val info = NsdServiceInfo().apply {
            serviceName = "voltaje-esp32"
            serviceType = "_voltaje._tcp"
            port = puerto
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) { Log.i(TAG, "NSD registrado: ${i.serviceName}") }
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) { Log.w(TAG, "NSD falló: $e") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }
        listener = l
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) } catch (e: Exception) { Log.w(TAG, e) }
    }

    fun detener() {
        listener?.let { try { nsd.unregisterService(it) } catch (_: Exception) {} }
        listener = null
    }

    private companion object { const val TAG = "NsdAnunciador" }
}
