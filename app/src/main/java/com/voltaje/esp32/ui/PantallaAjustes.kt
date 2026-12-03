package com.voltaje.esp32.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voltaje.esp32.data.Ajustes
import com.voltaje.esp32.data.ConfigMySql

@Composable
fun PantallaAjustes(vm: MainViewModel, modifier: Modifier = Modifier) {
    val guardados by vm.ajustes.collectAsStateWithLifecycle()
    val probando by vm.probandoMySql.collectAsStateWithLifecycle()
    val mensaje by vm.mensajePruebaMySql.collectAsStateWithLifecycle()

    // Campos de texto editables (se validan al guardar).
    var ipEsp by remember { mutableStateOf("") }
    var puerto by remember { mutableStateOf("") }
    var alMin by remember { mutableStateOf("") }
    var alMax by remember { mutableStateOf("") }
    var factor by remember { mutableStateOf("") }
    var intervalo by remember { mutableStateOf("") }
    var retencion by remember { mutableStateOf("") }
    var myOn by remember { mutableStateOf(false) }
    var myHost by remember { mutableStateOf("") }
    var myPuerto by remember { mutableStateOf("") }
    var myBase by remember { mutableStateOf("") }
    var myUsuario by remember { mutableStateOf("") }
    var myPass by remember { mutableStateOf("") }
    var guardadoOk by remember { mutableStateOf(false) }
    var tipoAlarma by remember { mutableStateOf(0) }
    var melodia by remember { mutableStateOf("") }
    var avisoAlarma by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(guardados) {
        ipEsp = guardados.ipEsp32
        puerto = guardados.puertoEsp32.toString()
        alMin = guardados.alarmaMin.toString()
        alMax = guardados.alarmaMax.toString()
        factor = guardados.factorCalibracion.toString()
        intervalo = (guardados.intervaloGuardadoMs / 1000.0).toString()
        retencion = guardados.retencionDias.toString()
        myOn = guardados.mysql.habilitado
        myHost = guardados.mysql.host
        myPuerto = guardados.mysql.puerto.toString()
        myBase = guardados.mysql.base
        myUsuario = guardados.mysql.usuario
        myPass = guardados.mysql.contrasena
        tipoAlarma = guardados.tipoAlarma
        melodia = guardados.melodiaAlarma
    }

    fun num(s: String) = s.trim().replace(',', '.').toDoubleOrNull()
    val pPuerto = puerto.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    // IP vacía (búsqueda automática) o con formato IPv4 / nombre de host.
    val ipValida = ipEsp.isBlank() || Regex("^[A-Za-z0-9.-]+$").matches(ipEsp.trim())
    val pMin = num(alMin)
    val pMax = num(alMax)
    val pFactor = num(factor)?.takeIf { it > 0 }
    val pIntervalo = num(intervalo)?.takeIf { it >= 0 }
    val pRet = retencion.trim().toIntOrNull()?.takeIf { it >= 0 }
    val pMyPuerto = myPuerto.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    val valido = ipValida && pPuerto != null && pMin != null && pMax != null && pMin < pMax && pFactor != null &&
        pIntervalo != null && pRet != null && pMyPuerto != null && (!myOn || (myHost.isNotBlank() && myBase.isNotBlank()))

    fun construir() = Ajustes(
        ipEsp32 = ipEsp.trim(), puertoEsp32 = pPuerto!!, alarmaMin = pMin!!, alarmaMax = pMax!!, factorCalibracion = pFactor!!,
        intervaloGuardadoMs = (pIntervalo!! * 1000).toLong(), retencionDias = pRet!!,
        mysql = ConfigMySql(myOn, myHost.trim(), pMyPuerto!!, myBase.trim(), myUsuario.trim(), myPass),
        tipoAlarma = tipoAlarma, melodiaAlarma = melodia.trim(),
    )

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ESP32", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("IP del ESP32 (vacío = automático)", ipEsp, !ipValida, false, Modifier.weight(2f)) { ipEsp = it }
                    Campo("Puerto", puerto, pPuerto == null, true, Modifier.weight(1f)) { puerto = it }
                }
                Text("Déjala vacía para que la app encuentre el ESP32 sola en tu WiFi. Si no lo encuentra (o usas el emulador), escribe la IP que muestra el Monitor Serie del ESP32.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Medición", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Alarma mín (V)", alMin, pMin == null || (pMax != null && pMin >= pMax), true, Modifier.weight(1f)) { alMin = it }
                    Campo("Alarma máx (V)", alMax, pMax == null || (pMin != null && pMin >= pMax), true, Modifier.weight(1f)) { alMax = it }
                }
                Campo("Factor de calibración (×)", factor, pFactor == null, true) { factor = it }
                Text("Multiplica el Vrms recibido. Compara contra un multímetro y ajusta: factor = V_multímetro / V_app.", style = MaterialTheme.typography.bodySmall)
                Campo("Guardar como máximo 1 lectura cada (s)", intervalo, pIntervalo == null, true) { intervalo = it }
                Campo("Borrar del teléfono lo enviado hace más de (días, 0 = nunca)", retencion, pRet == null, true) { retencion = it }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Base de datos MySQL", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = myOn, onCheckedChange = { myOn = it })
                }
                Text("Las lecturas se guardan siempre en el teléfono y, si está activado, se envían a MySQL. Si MySQL no responde se reintenta sin perder datos.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("IP del servidor", myHost, myOn && myHost.isBlank(), false, Modifier.weight(2f)) { myHost = it }
                    Campo("Puerto", myPuerto, pMyPuerto == null, true, Modifier.weight(1f)) { myPuerto = it }
                }
                Campo("Base de datos", myBase, myOn && myBase.isBlank(), false) { myBase = it }
                Campo("Usuario", myUsuario, false, false) { myUsuario = it }
                OutlinedTextField(
                    value = myPass, onValueChange = { myPass = it }, label = { Text("Contraseña") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(enabled = valido && !probando, onClick = { vm.probarMySql(construir()) }) {
                    if (probando) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                    Text("Probar conexión")
                }
                mensaje?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Alarma del indicador (segundo ESP32)", style = MaterialTheme.typography.titleMedium)
                Text("Suena cuando el voltaje sale del rango. Se guarda en el indicador aunque se apague.", style = MaterialTheme.typography.bodySmall)
                TIPOS_ALARMA.forEachIndexed { i, nombre ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = tipoAlarma == i, onClick = { tipoAlarma = i }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = tipoAlarma == i, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(nombre)
                    }
                }
                if (tipoAlarma == 3) {
                    OutlinedTextField(
                        value = melodia,
                        onValueChange = { melodia = it.take(1500) },
                        label = { Text("Melodía (solfeo o RTTTL)") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Solfeo: do re mi fa sol la si, separadas por espacios o comas. " +
                            ">nota = octava arriba, <nota = octava abajo, # sostenido, b bemol (sib). " +
                            "Con acento (lá) o con _ = nota larga. Coma = pausa corta, guion = pausa, " +
                            "salto de línea = pausa larga. Velocidad opcional: b=180. " +
                            "Ejemplo: do re mi, fa sol - la si >do_\n" +
                            "También acepta RTTTL (nombre:d=4,o=5,b=120:c,d,e).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(enabled = valido, onClick = {
                    avisoAlarma = if (vm.probarAlarma(construir())) "Sonando en el indicador unos segundos…"
                    else "Conéctate al ESP32 (pestaña En vivo) para probar la alarma."
                }) { Text("Guardar y probar alarma") }
                avisoAlarma?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
        Button(
            enabled = valido,
            onClick = { vm.guardarAjustes(construir()); guardadoOk = true },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Guardar ajustes") }
        if (guardadoOk) Text("Ajustes guardados.", color = Verde)
        if (!valido) Text("Revisa los campos marcados en rojo.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun Campo(
    etiqueta: String,
    valor: String,
    error: Boolean,
    numerico: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    alCambiar: (String) -> Unit,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        isError = error,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (numerico) KeyboardType.Decimal else KeyboardType.Uri),
        modifier = modifier,
    )
}

private val TIPOS_ALARMA = listOf(
    "Sirena (dos tonos)",
    "Pitido intermitente",
    "Melodía de aviso",
    "Melodía personalizada",
    "Solo LED (sin sonido)",
)