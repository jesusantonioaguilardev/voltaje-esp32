package com.voltaje.esp32.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Un ESP32 encontrado en la red. */
data class EspEncontrado(val host: String, val puerto: Int, val nombre: String)

/**
 * Busca en la red local el servicio mDNS "_voltaje._tcp" que anuncia el ESP32
 * y devuelve su IP y puerto. Devuelve null si no aparece dentro del tiempo dado.
 */
class NsdBuscador(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    suspend fun buscar(timeoutMs: Long = 6_000): EspEncontrado? {
        val resultado = CompletableDeferred<EspEncontrado?>()

        val alResolver = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                Log.w(TAG, "No se pudo resolver ${info.serviceName}: $error")
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                val ip = info.host?.hostAddress ?: return
                resultado.complete(EspEncontrado(ip, info.port, info.serviceName))
            }
        }

        val alDescubrir = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { resultado.complete(null) }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (resultado.isCompleted) return
                @Suppress("DEPRECATION")
                try { nsd.resolveService(info, alResolver) } catch (e: Exception) { Log.w(TAG, e) }
            }
        }

        return try {
            nsd.discoverServices(TIPO, NsdManager.PROTOCOL_DNS_SD, alDescubrir)
            withTimeoutOrNull(timeoutMs) { resultado.await() }
        } catch (e: Exception) {
            Log.w(TAG, e)
            null
        } finally {
            try { nsd.stopServiceDiscovery(alDescubrir) } catch (_: Exception) {}
        }
    }

    private companion object {
        const val TAG = "NsdBuscador"
        const val TIPO = "_voltaje._tcp"
    }
}
