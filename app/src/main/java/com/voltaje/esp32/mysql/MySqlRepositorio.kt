package com.voltaje.esp32.mysql

import com.voltaje.esp32.data.ConfigMySql
import com.voltaje.esp32.data.Lectura
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Types
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Conexión directa (JDBC) al servidor MySQL/MariaDB de la red local.
 * Crea la tabla `lecturas` si no existe e inserta por lotes. La clave única
 * (telefono_id, id_local) hace que un reintento no duplique filas.
 */
class MySqlRepositorio {
    private var conexion: Connection? = null
    private var configConexion: ConfigMySql? = null
    private var tablaVerificada = false

    init {
        Class.forName("com.mysql.jdbc.Driver")
        DriverManager.setLoginTimeout(8)
    }

    private fun url(c: ConfigMySql) =
        "jdbc:mysql://${c.host}:${c.puerto}/${c.base}" +
            "?useSSL=false&connectTimeout=8000&socketTimeout=15000" +
            "&useUnicode=true&characterEncoding=UTF-8&rewriteBatchedStatements=true"

    private fun obtenerConexion(c: ConfigMySql): Connection {
        val actual = conexion
        if (actual != null && configConexion == c && !actual.isClosed && actual.isValid(3)) return actual
        cerrar()
        return DriverManager.getConnection(url(c), c.usuario, c.contrasena).also {
            conexion = it
            configConexion = c
            tablaVerificada = false
        }
    }

    private fun asegurarTabla(cn: Connection) {
        if (tablaVerificada) return
        cn.createStatement().use { it.execute(SQL_CREAR_TABLA) }
        tablaVerificada = true
    }

    /** Prueba la conexión y la tabla. Devuelve un texto para mostrar al usuario. */
    suspend fun probar(c: ConfigMySql): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cn = obtenerConexion(c)
            asegurarTabla(cn)
            val version = cn.metaData.databaseProductVersion
            val filas = cn.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM lecturas").use { rs -> rs.next(); rs.getLong(1) }
            }
            "Conectado a ${c.host} (servidor $version). La tabla `lecturas` tiene $filas filas."
        }.onFailure { cerrar() }
    }

    /** Inserta las lecturas. Lanza excepción si falla, para que se reintente después. */
    suspend fun enviar(c: ConfigMySql, telefonoId: String, lecturas: List<Lectura>) = withContext(Dispatchers.IO) {
        if (lecturas.isEmpty()) return@withContext
        try {
            val cn = obtenerConexion(c)
            asegurarTabla(cn)
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
            cn.prepareStatement(SQL_INSERTAR).use { ps ->
                for (l in lecturas) {
                    ps.setString(1, telefonoId)
                    ps.setLong(2, l.id)
                    ps.setString(3, l.dispositivo)
                    ps.setDouble(4, l.vrms)
                    if (l.frecuencia != null) ps.setDouble(5, l.frecuencia) else ps.setNull(5, Types.DECIMAL)
                    ps.setString(6, fmt.format(Date(l.timestamp)))
                    ps.setLong(7, l.timestamp)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
        } catch (e: Exception) {
            cerrar()
            throw e
        }
    }

    fun cerrar() {
        try { conexion?.close() } catch (_: Exception) {}
        conexion = null
        configConexion = null
    }

    companion object {
        const val SQL_CREAR_TABLA = """
            CREATE TABLE IF NOT EXISTS lecturas (
              id           BIGINT AUTO_INCREMENT PRIMARY KEY,
              telefono_id  VARCHAR(40)  NOT NULL,
              id_local     BIGINT       NOT NULL,
              dispositivo  VARCHAR(40)  NOT NULL,
              vrms         DECIMAL(8,2) NOT NULL,
              frecuencia   DECIMAL(6,2) NULL,
              fecha        DATETIME(3)  NOT NULL,
              timestamp_ms BIGINT       NOT NULL,
              recibido_en  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
              UNIQUE KEY uq_origen (telefono_id, id_local),
              KEY idx_fecha (fecha),
              KEY idx_dispositivo (dispositivo)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
        """

        const val SQL_INSERTAR =
            "INSERT IGNORE INTO lecturas " +
                "(telefono_id, id_local, dispositivo, vrms, frecuencia, fecha, timestamp_ms) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)"
    }
}
