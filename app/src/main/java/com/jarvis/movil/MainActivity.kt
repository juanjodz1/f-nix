package com.jarvis.movil

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jarvis.movil.ui.EstadoChat
import com.jarvis.movil.ui.Mensaje
import com.jarvis.movil.ui.PantallaChat
import com.jarvis.movil.ui.TemaJarvis
import com.jarvis.movil.ui.conMensaje
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaJarvis {
                // Paso 1: el estado vive aquí; en el paso 2 pasa a ChatViewModel.
                var estado by remember { mutableStateOf(EstadoChat()) }
                PantallaChat(
                    estado = estado,
                    alEnviar = { t -> estado = estado.conMensaje(Mensaje(true, t, horaAhora())) },
                    alMicrofono = { Toast.makeText(this, "La voz llega en el paso 2", Toast.LENGTH_SHORT).show() },
                    alAjustes = { Toast.makeText(this, "Los ajustes llegan en el paso 4", Toast.LENGTH_SHORT).show() },
                )
            }
        }
    }
}

private fun horaAhora(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
