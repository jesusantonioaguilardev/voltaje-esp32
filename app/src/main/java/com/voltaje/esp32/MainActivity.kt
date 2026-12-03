package com.voltaje.esp32

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.voltaje.esp32.ui.MainViewModel
import com.voltaje.esp32.ui.PantallaAjustes
import com.voltaje.esp32.ui.PantallaEnVivo
import com.voltaje.esp32.ui.PantallaHistorial
import com.voltaje.esp32.ui.VoltajeTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val pedirNotificaciones = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) pedirNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)

        setContent {
            VoltajeTheme {
                var pestana by rememberSaveable { mutableIntStateOf(0) }
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(pestana == 0, { pestana = 0 }, { Icon(Icons.Default.Bolt, null) }, label = { Text("En vivo") })
                            NavigationBarItem(pestana == 1, { pestana = 1 }, { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Historial") })
                            NavigationBarItem(pestana == 2, { pestana = 2 }, { Icon(Icons.Default.Settings, null) }, label = { Text("Ajustes") })
                        }
                    },
                ) { padding ->
                    val m = Modifier.padding(padding)
                    when (pestana) {
                        0 -> PantallaEnVivo(vm, m)
                        1 -> PantallaHistorial(vm, m)
                        else -> PantallaAjustes(vm, m)
                    }
                }
            }
        }
    }
}
