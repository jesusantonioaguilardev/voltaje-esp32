package com.voltaje.esp32.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PantallaEnVivo(vm: MainViewModel, modifier: Modifier = Modifier) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val a by vm.ajustes.collectAsStateWithLifecycle()
    val conteos by vm.conteos.collectAsStateWithLifecycle()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Conexión con el ESP32
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Indicador(if (e.conectado) Verde else if (e.activo) Amarillo else Color.Gray)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            e.conectado -> "Conectado al ESP32"
                            e.activo -> "Buscando ESP32…"
                            else -> "Desconectado"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (e.activo && e.espDireccion != null) {
                    Text(
                        "ws://${e.espDireccion}/",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (!e.activo) {
                    Text(
                        if (a.ipEsp32.isBlank()) "Se buscará el ESP32 automáticamente en tu red WiFi."
                        else "Se conectará a ${a.ipEsp32}:${a.puertoEsp32}.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (e.activo && !e.conectado) e.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (e.activo) {
                    OutlinedButton(onClick = vm::detenerServidor) {
                        Icon(Icons.Default.Stop, null); Spacer(Modifier.width(6.dp)); Text("Desconectar")
                    }
                } else {
                    Button(onClick = vm::iniciarServidor) {
                        Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Conectar al ESP32")
                    }
                }
            }
        }

        // Lectura actual
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val u = e.ultima
                val fuera = u != null && (u.vrms < a.alarmaMin || u.vrms > a.alarmaMax)
                Text("Voltaje RMS", style = MaterialTheme.typography.labelLarge)
                Text(
                    u?.let { String.format(Locale.US, "%.1f V", it.vrms) } ?: "— V",
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (fuera) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (fuera) Text("Fuera del rango ${a.alarmaMin.toInt()}–${a.alarmaMax.toInt()} V", color = MaterialTheme.colorScheme.error)
                if (u != null) {
                    Text(
                        listOfNotNull(
                            u.frecuencia?.let { String.format(Locale.US, "%.1f Hz", it) },
                            u.dispositivo,
                            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(u.timestamp)),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Dato("Mín", e.sesionMin)
                    Dato("Prom", e.sesionPromedio)
                    Dato("Máx", e.sesionMax)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Últimos 2 minutos", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = vm::reiniciarSesion, contentPadding = ButtonDefaults.TextButtonContentPadding) {
                        Text("Reiniciar")
                    }
                }
                Spacer(Modifier.height(8.dp))
                GraficaVoltaje(e.recientes, a.alarmaMin, a.alarmaMax)
            }
        }

        // Base de datos
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Base de datos", style = MaterialTheme.typography.titleSmall)
                Text("En el teléfono: ${conteos.first} lecturas")
                val m = e.mysql
                if (!a.mysql.habilitado) {
                    Text("MySQL desactivado (actívalo en Ajustes)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Indicador(if (m.error != null) Rojo else if (m.conectado) Verde else Amarillo)
                        Spacer(Modifier.width(8.dp))
                        Text("MySQL ${a.mysql.host}/${a.mysql.base}")
                    }
                    Text("Pendientes de enviar: ${conteos.second}")
                    m.ultimoEnvio?.let {
                        Text("Último envío: " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it)))
                    }
                    m.error?.let { Text("Error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (!e.activo) Text("Conéctate al ESP32 para sincronizar.", style = MaterialTheme.typography.bodySmall)
                    else OutlinedButton(onClick = vm::sincronizarAhora) { Text("Sincronizar ahora") }
                }
            }
        }
    }
}

@Composable
private fun Indicador(color: Color) {
    Surface(Modifier.size(12.dp), shape = CircleShape, color = color) {}
}

@Composable
private fun Dato(etiqueta: String, valor: Double?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor?.let { String.format(Locale.US, "%.1f", it) } ?: "—", style = MaterialTheme.typography.titleLarge)
    }
}
