package com.voltaje.esp32.net

import org.json.JSONObject

/** Lectura tal como llega del ESP32, antes de calibrar y guardar. */
data class LecturaEntrante(
    val dispositivo: String?,
    val vrms: Double,
    val frecuencia: Double?,
)

/**
 * Interpreta los mensajes que manda el ESP32. Formatos aceptados:
 *  - JSON: {"id":"esp32-1","vrms":127.3,"freq":60.0}  (solo "vrms" es obligatorio;
 *    también se aceptan las claves "v", "voltaje" o "voltage")
 *  - Texto plano con un número: "127.3"
 * Devuelve null si el mensaje no trae un voltaje válido.
 */
object MensajeParser {
    private val CLAVES_V = listOf("vrms", "v", "voltaje", "voltage")
    private val CLAVES_F = listOf("freq", "f", "frecuencia", "hz")
    private const val V_MAX = 10_000.0

    fun parsear(texto: String): LecturaEntrante? {
        val t = texto.trim()
        if (t.isEmpty()) return null
        if (t.startsWith("{")) return parsearJson(t)
        val v = t.replace(',', '.').toDoubleOrNull() ?: return null
        return if (esValido(v)) LecturaEntrante(null, v, null) else null
    }

    private fun parsearJson(t: String): LecturaEntrante? {
        val obj = try { JSONObject(t) } catch (e: Exception) { return null }
        val v = CLAVES_V.firstNotNullOfOrNull { numero(obj, it) } ?: return null
        if (!esValido(v)) return null
        val f = CLAVES_F.firstNotNullOfOrNull { numero(obj, it) }?.takeIf { it.isFinite() && it >= 0 }
        val id = obj.optString("id", "").trim().take(40).ifEmpty { null }
        return LecturaEntrante(id, v, f)
    }

    private fun numero(obj: JSONObject, clave: String): Double? {
        if (!obj.has(clave) || obj.isNull(clave)) return null
        return when (val x = obj.get(clave)) {
            is Number -> x.toDouble()
            is String -> x.trim().replace(',', '.').toDoubleOrNull()
            else -> null
        }
    }

    private fun esValido(v: Double) = v.isFinite() && v >= 0.0 && v <= V_MAX
}
