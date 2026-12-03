package com.voltaje.esp32.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class Resumen(val total: Int, val minimo: Double?, val maximo: Double?, val promedio: Double?)

@Dao
interface LecturaDao {
    @Insert
    suspend fun insertar(lectura: Lectura): Long

    @Query(
        "SELECT * FROM lecturas WHERE timestamp BETWEEN :desde AND :hasta " +
            "AND (:dispositivo IS NULL OR dispositivo = :dispositivo) ORDER BY timestamp DESC LIMIT :limite"
    )
    fun observarRango(desde: Long, hasta: Long, dispositivo: String?, limite: Int = 5000): Flow<List<Lectura>>

    @Query(
        "SELECT COUNT(*) AS total, MIN(vrms) AS minimo, MAX(vrms) AS maximo, AVG(vrms) AS promedio " +
            "FROM lecturas WHERE timestamp BETWEEN :desde AND :hasta " +
            "AND (:dispositivo IS NULL OR dispositivo = :dispositivo)"
    )
    fun observarResumen(desde: Long, hasta: Long, dispositivo: String?): Flow<Resumen>

    @Query(
        "SELECT * FROM lecturas WHERE timestamp BETWEEN :desde AND :hasta " +
            "AND (:dispositivo IS NULL OR dispositivo = :dispositivo) ORDER BY timestamp ASC"
    )
    suspend fun obtenerRango(desde: Long, hasta: Long, dispositivo: String?): List<Lectura>

    @Query("SELECT DISTINCT dispositivo FROM lecturas ORDER BY dispositivo")
    fun observarDispositivos(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM lecturas")
    fun observarTotal(): Flow<Int>

    @Query("SELECT * FROM lecturas WHERE sincronizada = 0 ORDER BY id ASC LIMIT :limite")
    suspend fun pendientes(limite: Int): List<Lectura>

    @Query("UPDATE lecturas SET sincronizada = 1 WHERE id IN (:ids)")
    suspend fun marcarSincronizadas(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM lecturas WHERE sincronizada = 0")
    fun observarPendientes(): Flow<Int>

    /** Solo borra lecturas ya enviadas a MySQL, para no perder datos pendientes. */
    @Query("DELETE FROM lecturas WHERE timestamp < :antesDe AND sincronizada = 1")
    suspend fun borrarAnterioresA(antesDe: Long): Int

    @Query("DELETE FROM lecturas")
    suspend fun borrarTodo()
}
