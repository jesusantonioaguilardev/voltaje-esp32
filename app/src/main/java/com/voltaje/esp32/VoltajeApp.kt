package com.voltaje.esp32

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.voltaje.esp32.data.AjustesRepository
import com.voltaje.esp32.data.AppDatabase

class VoltajeApp : Application() {
    val db by lazy { AppDatabase.obtener(this) }
    val ajustesRepo by lazy { AjustesRepository(this) }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CANAL_SERVIDOR, "Servidor de lecturas", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_ALARMA, "Alarmas de voltaje", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    companion object {
        const val CANAL_SERVIDOR = "servidor"
        const val CANAL_ALARMA = "alarma"
    }
}
