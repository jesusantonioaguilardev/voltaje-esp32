package com.voltaje.esp32.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voltaje.esp32.service.Punto
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PantallaHistorial(vm: MainViewModel, modifier: Modifier = Modifier) {
    val filtro by vm.filtro.collectAsStateWithLifecycle()
    val lecturas by vm.lecturas.collectAsStateWithLifecycle()
    val resumen by vm.resumen.collectAsStateWithLifecycle()
    val dispositivos by vm.dispositivos.collectAsStateWithLifecycle()
    val a by vm.ajustes.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmarBorrado by remember { mutableStateOf(false) }

    val fmtFecha = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }

    // Serie para la gráfica: ascendente y reducida a ~400 puntos.
    val puntos = remember(lecturas) {
        val asc = lecturas.asReversed()
        val paso = maxOf(1, asc.size / 400)
        asc.filterIndexed { i, _ -> i % paso == 0 }.map { Punto(it.timestamp, it.vrms) }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Periodo.entries.forEach { p ->
                    FilterChip(selected = filtro.periodo == p, onClick = { vm.filtro.value = filtro.copy(periodo = p) }, label = { Text(p.etiqueta) })
                }
            }
            if (dispositivos.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filtro.dispositivo == null, onClick = { vm.filtro.value = filtro.copy(dispositivo = null) }, label = { Text("Todos") })
                    dispositivos.forEach { d ->
                        FilterChip(selected = filtro.dispositivo == d, onClick = { vm.filtro.value = filtro.copy(dispositivo = d) }, label = { Text(d) })
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    val r = resumen
                    Text("${r?.total ?: 0} lecturas", style = MaterialTheme.typography.titleMedium)
                    if (r != null && r.total > 0) {
                        Text(
                            String.format(Locale.US, "Mín %.1f V · Prom %.1f V · Máx %.1f V", r.minimo, r.promedio, r.maximo),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    GraficaVoltaje(puntos, a.alarmaMin, a.alarmaMax, Modifier.padding(top = 8.dp))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        val intent = vm.exportarCsv()
                        if (intent == null) Toast.makeText(contexto, "No hay lecturas en este periodo", Toast.LENGTH_SHORT).show()
                        else contexto.startActivity(Intent.createChooser(intent, "Exportar CSV"))
                    }
                }) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Exportar CSV") }
                OutlinedButton(onClick = { confirmarBorrado = true }) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Borrar")
                }
            }
        }
        items(lecturas.take(500), key = { it.id }) { l ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(fmtFecha.format(Date(l.timestamp)), style = MaterialTheme.typography.bodyMedium)
                    Text(l.dispositivo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val fuera = l.vrms < a.alarmaMin || l.vrms > a.alarmaMax
                Text(
                    String.format(Locale.US, "%.1f V", l.vrms) + (l.frecuencia?.let { String.format(Locale.US, "  %.1f Hz", it) } ?: ""),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (fuera) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    if (l.sincronizada) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                    contentDescription = if (l.sincronizada) "Enviada a MySQL" else "Pendiente de enviar",
                    tint = if (l.sincronizada) Verde else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
        }
        if (lecturas.size > 500) {
            item { Text("Mostrando las 500 más recientes. Exporta a CSV para verlas todas.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
        }
    }

    if (confirmarBorrado) {
        AlertDialog(
            onDismissRequest = { confirmarBorrado = false },
            title = { Text("¿Borrar historial del teléfono?") },
            text = { Text("Se eliminarán todas las lecturas guardadas en el teléfono, incluidas las que aún no se envían a MySQL. Lo que ya está en MySQL no se toca. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { vm.borrarHistorial(); confirmarBorrado = false }) { Text("Borrar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmarBorrado = false }) { Text("Cancelar") } },
        )
    }
}
