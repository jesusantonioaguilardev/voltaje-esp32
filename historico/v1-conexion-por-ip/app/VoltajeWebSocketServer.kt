// VERSIÓN 1 (histórica) — app/src/main/java/com/voltaje/esp32/net/VoltajeWebSocketServer.kt
// En la v1 el TELÉFONO era el servidor y el ESP32 se conectaba a la IP del teléfono.
// Se conserva solo como referencia; no forma parte de la compilación actual.
package com.voltaje.esp32.net

import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress

/**
 * Servidor WebSocket que corre en el teléfono. El ESP32 se conecta como cliente a
 * ws://IP_DEL_TELEFONO:PUERTO/ y envía una lectura por mensaje.
 */
class VoltajeWebSocketServer(
    puerto: Int,
    private val alIniciar: () -> Unit,
    private val alCambiarClientes: (List<String>) -> Unit,
    private val alRecibir: (direccion: String, texto: String) -> Boolean,
    private val alFallar: (Exception) -> Unit,
) : WebSocketServer(InetSocketAddress(puerto)) {

    init {
        isReuseAddr = true
        connectionLostTimeout = 30
    }

    private fun direccion(conn: WebSocket): String =
        conn.remoteSocketAddress?.address?.hostAddress ?: "desconocido"

    private fun avisarClientes() = alCambiarClientes(connections.map { direccion(it) })

    override fun onStart() = alIniciar()

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        conn.send("""{"ok":true,"msg":"conectado"}""")
        avisarClientes()
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String?, remote: Boolean) = avisarClientes()

    override fun onMessage(conn: WebSocket, message: String) {
        val ok = alRecibir(direccion(conn), message)
        if (conn.isOpen) conn.send(if (ok) """{"ok":true}""" else """{"ok":false,"error":"formato"}""")
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        // Errores de una conexión individual no detienen el servidor.
        if (conn == null) alFallar(ex)
    }
}
