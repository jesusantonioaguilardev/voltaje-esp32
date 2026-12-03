package com.voltaje.esp32.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "ajustes")

data class ConfigMySql(
    val habilitado: Boolean = false,
    val host: String = "192.168.1.100",
    val puerto: Int = 3306,
    val base: String = "voltaje_esp32",
    val usuario: String = "voltaje",
    val contrasena: String = "",
)

data class Ajustes(
    /** IP del ESP32. Vacío = buscarlo automáticamente en la red (mDNS). */
    val ipEsp32: String = "",
    /** Puerto del servidor WebSocket del ESP32. */
    val puertoEsp32: Int = 8080,
    val alarmaMin: Double = 110.0,
    val alarmaMax: Double = 135.0,
    val factorCalibracion: Double = 1.0,
    /** Tiempo mínimo entre lecturas guardadas del mismo dispositivo (ms). 0 = guardar todas. */
    val intervaloGuardadoMs: Long = 1000,
    /** Borrar del teléfono lecturas ya sincronizadas más viejas que estos días. 0 = nunca. */
    val retencionDias: Int = 30,
    val mysql: ConfigMySql = ConfigMySql(),
    /** Alarma del ESP32 indicador: 0 Sirena, 1 Pitido, 2 Melodía, 3 Personalizada, 4 Solo LED. */
    val tipoAlarma: Int = 0,
    /** Melodía personalizada en solfeo (do re mi…) o RTTTL. */
    val melodiaAlarma: String = "",
)

class AjustesRepository(private val context: Context) {
    private object K {
        val IP_ESP32 = stringPreferencesKey("ip_esp32")
        val PUERTO_ESP32 = intPreferencesKey("puerto_esp32")
        val ALARMA_MIN = doublePreferencesKey("alarma_min")
        val ALARMA_MAX = doublePreferencesKey("alarma_max")
        val FACTOR = doublePreferencesKey("factor")
        val INTERVALO = longPreferencesKey("intervalo_ms")
        val RETENCION = intPreferencesKey("retencion_dias")
        val MY_ON = booleanPreferencesKey("mysql_habilitado")
        val MY_HOST = stringPreferencesKey("mysql_host")
        val MY_PUERTO = intPreferencesKey("mysql_puerto")
        val MY_BASE = stringPreferencesKey("mysql_base")
        val MY_USUARIO = stringPreferencesKey("mysql_usuario")
        val MY_PASS = stringPreferencesKey("mysql_contrasena")
        val TELEFONO_ID = stringPreferencesKey("telefono_id")
        val TIPO_ALARMA = intPreferencesKey("tipo_alarma")
        val MELODIA = stringPreferencesKey("melodia_alarma")
    }

    val ajustes: Flow<Ajustes> = context.dataStore.data.map { p: Preferences ->
        val d = Ajustes()
        val m = d.mysql
        Ajustes(
            ipEsp32 = p[K.IP_ESP32] ?: d.ipEsp32,
            puertoEsp32 = p[K.PUERTO_ESP32] ?: d.puertoEsp32,
            alarmaMin = p[K.ALARMA_MIN] ?: d.alarmaMin,
            alarmaMax = p[K.ALARMA_MAX] ?: d.alarmaMax,
            factorCalibracion = p[K.FACTOR] ?: d.factorCalibracion,
            intervaloGuardadoMs = p[K.INTERVALO] ?: d.intervaloGuardadoMs,
            retencionDias = p[K.RETENCION] ?: d.retencionDias,
            mysql = ConfigMySql(
                habilitado = p[K.MY_ON] ?: m.habilitado,
                host = p[K.MY_HOST] ?: m.host,
                puerto = p[K.MY_PUERTO] ?: m.puerto,
                base = p[K.MY_BASE] ?: m.base,
                usuario = p[K.MY_USUARIO] ?: m.usuario,
                contrasena = p[K.MY_PASS] ?: m.contrasena,
            ),
            tipoAlarma = p[K.TIPO_ALARMA] ?: d.tipoAlarma,
            melodiaAlarma = p[K.MELODIA] ?: d.melodiaAlarma,
        )
    }

    suspend fun guardar(a: Ajustes) {
        context.dataStore.edit { p ->
            p[K.IP_ESP32] = a.ipEsp32.trim()
            p[K.PUERTO_ESP32] = a.puertoEsp32
            p[K.ALARMA_MIN] = a.alarmaMin
            p[K.ALARMA_MAX] = a.alarmaMax
            p[K.FACTOR] = a.factorCalibracion
            p[K.INTERVALO] = a.intervaloGuardadoMs
            p[K.RETENCION] = a.retencionDias
            p[K.MY_ON] = a.mysql.habilitado
            p[K.MY_HOST] = a.mysql.host.trim()
            p[K.MY_PUERTO] = a.mysql.puerto
            p[K.MY_BASE] = a.mysql.base.trim()
            p[K.MY_USUARIO] = a.mysql.usuario.trim()
            p[K.MY_PASS] = a.mysql.contrasena
            p[K.TIPO_ALARMA] = a.tipoAlarma
            p[K.MELODIA] = a.melodiaAlarma
        }
    }

    /** Identificador fijo de este teléfono; evita duplicados en MySQL al reintentar envíos. */
    suspend fun telefonoId(): String {
        context.dataStore.data.first()[K.TELEFONO_ID]?.let { return it }
        val nuevo = "tel-" + UUID.randomUUID().toString().take(8)
        context.dataStore.edit { if (it[K.TELEFONO_ID] == null) it[K.TELEFONO_ID] = nuevo }
        return context.dataStore.data.first()[K.TELEFONO_ID] ?: nuevo
    }
}
