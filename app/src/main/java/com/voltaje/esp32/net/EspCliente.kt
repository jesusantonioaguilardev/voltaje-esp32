package com.voltaje.esp32.net

import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import java.net.URI

/**
 * Cliente WebSocket que se conecta al servidor del ESP32 (ws://IP:PUERTO/).
 * El ESP32 manda una lectura por mensaje a todas las apps conectadas.
 * Funciona con callbacks para que el servicio decida qué hacer con cada evento.
 */
class EspCliente(
    host: String,
    puerto: Int,
    private val alRecibir: (texto: String) -> Unit,
    private val alCerrar: (motivo: String) -> Unit,
) : WebSocketClient(URI("ws://$host:$puerto/")) {

    init {
        connectionLostTimeout = 20 // ping cada 20 s; cierra si el ESP32 deja de responder
    }

    override fun onOpen(handshakedata: ServerHandshake?) {}

    override fun onMessage(message: String) = alRecibir(message)

    override fun onClose(code: Int, reason: String?, remote: Boolean) =
        alCerrar(reason?.takeIf { it.isNotBlank() } ?: "conexión cerrada ($code)")

    override fun onError(ex: Exception) {
        // onClose se llama después; aquí no hace falta nada más.
    }
}
