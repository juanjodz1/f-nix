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
import com.jarvis.movil.activacion.ModeloVosk
import com.jarvis.movil.activacion.ServicioEscucha
import kotlinx.coroutines.flow.first
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.jarvis.movil.ui.AccionesAjustes
import com.jarvis.movil.ui.AjustesViewModel
import com.jarvis.movil.ui.PantallaAjustes
import com.jarvis.movil.ui.PantallaChat
import com.jarvis.movil.ui.TemaJarvis
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as JarvisApp
    /** La conversación es una sola para toda la app (la comparte la activación por «Oye Jarvis»). */
    private val vm get() = app.conversador
    private val ajustesVm: AjustesViewModel by viewModels()

    private val pedirMicrofono = registerForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) vm.microfono() else vm.permisoDenegado()
    }

    private var importando: ModeloInfo? = null
    private val elegirArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val m = importando
        if (uri != null && m != null) {
            if (m == ModeloVosk.ES_PEQUENO) ajustesVm.importarDetector(uri) else ajustesVm.importar(m, uri)
        }
    }

    /** «Oye Jarvis» necesita el micrófono y (Android 13+) poder mostrar su notificación fija. */
    private val pedirPermisosOye = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        ajustesVm.activarOyeJarvis(microfonoConcedido = r[Manifest.permission.RECORD_AUDIO] ?: tienePermiso(Manifest.permission.RECORD_AUDIO))
    }

    private fun tienePermiso(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun cambiarOyeJarvis(encender: Boolean) {
        if (!encender) { ajustesVm.desactivarOyeJarvis(); return }
        val faltan = buildList {
            if (!tienePermiso(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33 && !tienePermiso(Manifest.permission.POST_NOTIFICATIONS)) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (faltan.isEmpty()) ajustesVm.activarOyeJarvis(microfonoConcedido = true) else pedirPermisosOye.launch(faltan.toTypedArray())
    }

    override fun onStart() {
        super.onStart()
        app.appVisible.value = true
    }

    override fun onStop() {
        app.appVisible.value = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        ajustesVm.refrescar()
        reanudarOyeJarvis()
    }

    /**
     * Si «Oye Jarvis» está activo pero el servicio no corre (reinicio, `adb install`, Motorola lo cerró),
     * se vuelve a arrancar ahora: con la app a la vista Android sí lo permite.
     */
    private fun reanudarOyeJarvis() = lifecycleScope.launch {
        if (app.ajustes.oyeJarvis.first() && !ServicioEscucha.vivo.value && tienePermiso(Manifest.permission.RECORD_AUDIO) &&
            ModeloVosk.listo(app.dirVosk)
        ) ServicioEscucha.iniciar(this@MainActivity)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
                            descargarDetector = ajustesVm::descargarDetector,
                            importarDetector = { importando = ModeloVosk.ES_PEQUENO; elegirArchivo.launch(arrayOf("*/*")) },
                            cancelarDetector = ajustesVm::cancelarDetector,
                            borrarDetector = ajustesVm::borrarDetector,
                            cambiarOyeJarvis = ::cambiarOyeJarvis,
                            pedirPermisoOverlay = {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                            },
                            guardarSensibilidad = { ajustesVm.guardarSensibilidad(it) },
                        ),
                        oye = ajustesVm.oye.collectAsStateWithLifecycle().value,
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
