package com.jarvis.movil

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.jarvis.movil.ui.ChatViewModel
import com.jarvis.movil.ui.PantallaChat
import com.jarvis.movil.ui.TemaJarvis
import com.jarvis.movil.voz.OidoAndroid
import com.jarvis.movil.voz.VozAndroid
import kotlinx.coroutines.flow.flowOf

class MainActivity : ComponentActivity() {

    // El ViewModel sobrevive a giros de pantalla; se crea una sola vez.
    private val vm: ChatViewModel by viewModels {
        viewModelFactory {
            initializer {
                ChatViewModel(
                    oido = OidoAndroid(applicationContext),
                    voz = VozAndroid(applicationContext),
                    responder = { t -> flowOf("Dijiste: $t.") },   // Paso 2: eco. En el paso 4 responde el modelo.
                    segundosConversacion = { 7 },
                )
            }
        }
    }

    private val pedirMicrofono = registerForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) vm.microfono() else vm.permisoDenegado()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaJarvis {
                val estado by vm.estado.collectAsStateWithLifecycle()
                PantallaChat(
                    estado = estado,
                    alEnviar = vm::enviarTexto,
                    alMicrofono = ::tocarMicrofono,
                    alAjustes = { Toast.makeText(this, "Los ajustes llegan en el paso 4", Toast.LENGTH_SHORT).show() },
                )
            }
        }
    }

    private fun tocarMicrofono() {
        val tiene = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (tiene) vm.microfono() else pedirMicrofono.launch(Manifest.permission.RECORD_AUDIO)
    }
}
