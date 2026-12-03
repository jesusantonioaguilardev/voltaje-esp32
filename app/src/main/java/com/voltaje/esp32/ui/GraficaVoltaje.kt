package com.voltaje.esp32.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.voltaje.esp32.service.Punto
import java.util.Locale

/**
 * Gráfica de línea simple (Canvas). Dibuja la franja del rango permitido y la serie de voltaje.
 */
@Composable
fun GraficaVoltaje(
    puntos: List<Punto>,
    rangoMin: Double,
    rangoMax: Double,
    modifier: Modifier = Modifier,
    alto: Dp = 200.dp,
) {
    val colorLinea = MaterialTheme.colorScheme.primary
    val colorFranja = Verde.copy(alpha = 0.12f)
    val colorTexto = MaterialTheme.colorScheme.onSurfaceVariant
    val colorGuia = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)

    if (puntos.size < 2) {
        Box(modifier.fillMaxWidth().height(alto), contentAlignment = Alignment.Center) {
            Text("Sin datos suficientes para graficar", color = colorTexto, style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    Canvas(modifier.fillMaxWidth().height(alto)) {
        val margenIzq = 44.dp.toPx()
        val margenAbajo = 8.dp.toPx()
        val ancho = size.width - margenIzq
        val altoUtil = size.height - margenAbajo

        val vMinDatos = puntos.minOf { it.vrms }
        val vMaxDatos = puntos.maxOf { it.vrms }
        var yMin = minOf(vMinDatos, rangoMin) - 5
        var yMax = maxOf(vMaxDatos, rangoMax) + 5
        if (yMax - yMin < 1) { yMin -= 1; yMax += 1 }
        val t0 = puntos.first().timestamp
        val t1 = maxOf(puntos.last().timestamp, t0 + 1)

        fun x(t: Long) = margenIzq + (t - t0).toFloat() / (t1 - t0) * ancho
        fun y(v: Double) = (altoUtil - ((v - yMin) / (yMax - yMin) * altoUtil)).toFloat()

        // Franja del rango permitido
        drawRect(
            color = colorFranja,
            topLeft = Offset(margenIzq, y(rangoMax)),
            size = androidx.compose.ui.geometry.Size(ancho, y(rangoMin) - y(rangoMax)),
        )

        val pintura = Paint().apply {
            color = colorTexto.toArgb()
            textSize = 11.dp.toPx()
            isAntiAlias = true
        }
        for (i in 0..4) {
            val v = yMin + (yMax - yMin) * i / 4
            val yy = y(v)
            drawLine(colorGuia, Offset(margenIzq, yy), Offset(size.width, yy), strokeWidth = 1f)
            drawContext.canvas.nativeCanvas.drawText(String.format(Locale.US, "%.0f V", v), 0f, yy + 4.dp.toPx(), pintura)
        }

        val path = Path()
        puntos.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(x(p.timestamp), y(p.vrms)) else path.lineTo(x(p.timestamp), y(p.vrms))
        }
        drawPath(path, colorLinea, style = Stroke(width = 2.dp.toPx()))
    }
}
