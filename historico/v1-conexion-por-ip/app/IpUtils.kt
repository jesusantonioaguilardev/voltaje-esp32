// VERSIÓN 1 (histórica) — app/src/main/java/com/voltaje/esp32/net/IpUtils.kt
// Obtenía la IP del teléfono para mostrarla en pantalla: el usuario la copiaba al sketch del ESP32.
package com.voltaje.esp32.net

import java.net.Inet4Address
import java.net.NetworkInterface

object IpUtils {
    /** IPv4 local del teléfono en la red WiFi (o la primera IPv4 privada disponible). */
    fun ipLocal(): String? {
        val candidatas = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().map { nif.name to it } }
                .filter { (_, ip) -> ip.isSiteLocalAddress }
        } catch (e: Exception) {
            emptyList()
        }
        // Preferir la interfaz WiFi (wlan) o el punto de acceso (ap / swlan).
        return (candidatas.firstOrNull { it.first.startsWith("wlan") }
            ?: candidatas.firstOrNull { it.first.contains("ap") || it.first.startsWith("swlan") }
            ?: candidatas.firstOrNull())?.second?.hostAddress
    }
}
