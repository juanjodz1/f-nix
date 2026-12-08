package com.fenixasistente.app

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
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.activacion.ModeloVosk
import com.fenixasistente.app.activacion.ServicioEscucha
import kotlinx.coroutines.flow.first
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.fenixasistente.app.ui.AccionesAjustes
import com.fenixasistente.app.ui.AjustesViewModel
import com.fenixasistente.app.ui.PantallaAjustes
import com.fenixasistente.app.ui.PantallaApoyo
import com.fenixasistente.app.bolita.PaletaBolita
import com.fenixasistente.app.ui.PantallaChat
import com.fenixasistente.app.ui.TemaFenix
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as FenixApp
    /** La conversación es una sola para toda la app (la comparte la activación por «Fénix, despierta»). */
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

    /** «Fénix, despierta» necesita el micrófono y (Android 13+) poder mostrar su notificación fija. */
    private val pedirPermisosOye = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        ajustesVm.activarDespertar(microfonoConcedido = r[Manifest.permission.RECORD_AUDIO] ?: tienePermiso(Manifest.permission.RECORD_AUDIO))
    }

    private fun tienePermiso(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun cambiarDespertar(encender: Boolean) {
        if (!encender) { ajustesVm.desactivarDespertar(); return }
        val faltan = buildList {
            if (!tienePermiso(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33 && !tienePermiso(Manifest.permission.POST_NOTIFICATIONS)) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (faltan.isEmpty()) ajustesVm.activarDespertar(microfonoConcedido = true) else pedirPermisosOye.launch(faltan.toTypedArray())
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
        reanudarDespertar()
    }

    /**
     * Si «Fénix, despierta» está activo pero el servicio no corre (reinicio, `adb install`, Motorola lo cerró),
     * se vuelve a arrancar ahora: con la app a la vista Android sí lo permite.
     */
    private fun reanudarDespertar() = lifecycleScope.launch {
        if (app.ajustes.despertarVoz.first() && !ServicioEscucha.vivo.value && tienePermiso(Manifest.permission.RECORD_AUDIO) &&
            ModeloVosk.listo(app.dirVosk)
        ) ServicioEscucha.iniciar(this@MainActivity)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaFenix {
                var enAjustes by rememberSaveable { mutableStateOf(false) }
                var enApoyo by rememberSaveable { mutableStateOf(false) }
                if (enApoyo) {
                    PantallaApoyo(
                        disponible = app.tienda.disponible.collectAsStateWithLifecycle().value,
                        apoyador = app.apoyador.collectAsStateWithLifecycle().value,
                        productos = app.tienda.productos.collectAsStateWithLifecycle().value,
                        comprar = { id -> app.tienda.comprar(this, id) },
                        volver = { enApoyo = false },
                    )
                } else if (enAjustes) {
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
                            cambiarDespertar = ::cambiarDespertar,
                            pedirPermisoOverlay = {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                            },
                            guardarSensibilidad = { ajustesVm.guardarSensibilidad(it) },
                            guardarPaleta = { p -> lifecycleScope.launch { app.ajustes.guardar(paleta = p) } },
                            abrirApoyo = { enApoyo = true },
                        ),
                        oye = ajustesVm.oye.collectAsStateWithLifecycle().value,
                        paleta = app.ajustes.paleta.collectAsStateWithLifecycle(PaletaBolita.FUEGO).value,
                        apoyador = app.apoyador.collectAsStateWithLifecycle().value,
                        apoyoDisponible = app.tienda.disponible.collectAsStateWithLifecycle().value,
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
