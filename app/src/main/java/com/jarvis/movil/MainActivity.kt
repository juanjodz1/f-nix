package com.jarvis.movil

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.jarvis.movil.llm.ModeloInfo
import com.jarvis.movil.ui.AccionesAjustes
import com.jarvis.movil.ui.AjustesViewModel
import com.jarvis.movil.ui.ChatViewModel
import com.jarvis.movil.ui.PantallaAjustes
import com.jarvis.movil.ui.PantallaChat
import com.jarvis.movil.ui.TemaJarvis
import com.jarvis.movil.voz.OidoAndroid
import com.jarvis.movil.voz.VozAndroid
import com.jarvis.movil.asistente.Asistente
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as JarvisApp
    private val voz by lazy { VozAndroid(applicationContext) }
    private val asistente by lazy {
        Asistente(
            motor = app.motor,
            herramientas = app.herramientas,
            memoria = { app.memoria.recientes() },
            hayInternet = { false },     // paso 10: herramientas con internet
        )
    }

    // El ViewModel sobrevive a giros de pantalla; se crea una sola vez.
    private val vm: ChatViewModel by viewModels {
        viewModelFactory {
            initializer {
                ChatViewModel(
                    oido = OidoAndroid(applicationContext),
                    voz = voz,
                    responder = asistente::turno,
                    segundosConversacion = { app.segundosConversacion.value },
                    faltaModelo = { !app.hayModelo() },
                )
            }
        }
    }
    private val ajustesVm: AjustesViewModel by viewModels()

    private val pedirMicrofono = registerForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) vm.microfono() else vm.permisoDenegado()
    }

    private var importando: ModeloInfo? = null
    private val elegirArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val m = importando
        if (uri != null && m != null) ajustesVm.importar(m, uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch { app.velocidadVoz.collect { voz.velocidad = it } }
        setContent {
            TemaJarvis {
                var enAjustes by rememberSaveable { mutableStateOf(false) }
                if (enAjustes) {
                    val volver = { enAjustes = false; vm.revisarModelo() }
                    BackHandler(onBack = volver)
                    PantallaAjustes(
                        filas = ajustesVm.filas.collectAsStateWithLifecycle().value,
                        estadoMotor = ajustesVm.estadoMotor.collectAsStateWithLifecycle().value,
                        ramMb = ajustesVm.ramMb.collectAsStateWithLifecycle().value,
                        prueba = ajustesVm.prueba.collectAsStateWithLifecycle().value,
                        ciudad = ajustesVm.ciudad.collectAsStateWithLifecycle().value,
                        velocidad = ajustesVm.velocidadVoz.collectAsStateWithLifecycle().value,
                        segundos = ajustesVm.segundosConversacion.collectAsStateWithLifecycle().value,
                        a = AccionesAjustes(
                            volver = volver,
                            descargar = ajustesVm::descargar,
                            importar = { m -> importando = m; elegirArchivo.launch(arrayOf("*/*")) },
                            cancelar = ajustesVm::cancelar,
                            borrar = ajustesVm::borrar,
                            usar = { ajustesVm.usar(it) },
                            probar = ajustesVm::probarModelo,
                            guardarCiudad = { ajustesVm.guardarCiudad(it) },
                            guardarVelocidad = { ajustesVm.guardarVelocidad(it) },
                            guardarConversacion = { ajustesVm.guardarConversacion(it) },
                        ),
                    )
                } else {
                    val estado by vm.estado.collectAsStateWithLifecycle()
                    PantallaChat(
                        estado = estado,
                        alEnviar = vm::enviarTexto,
                        alMicrofono = ::tocarMicrofono,
                        alAjustes = { enAjustes = true },
                        alConfirmar = vm::confirmar,
                        alCancelar = vm::cancelar,
                    )
                }
            }
        }
    }

    private fun tocarMicrofono() {
        val tiene = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (tiene) vm.microfono() else pedirMicrofono.launch(Manifest.permission.RECORD_AUDIO)
    }
}
