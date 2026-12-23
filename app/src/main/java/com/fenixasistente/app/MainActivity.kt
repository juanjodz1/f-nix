package com.fenixasistente.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import android.widget.Toast
import com.fenixasistente.app.ui.PantallaPanel
import com.fenixasistente.app.ui.abrirEnlaceExterno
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
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.fenixasistente.app.ui.AccionesAjustes
import com.fenixasistente.app.ui.AjustesViewModel
import com.fenixasistente.app.ui.PantallaAjustes
import com.fenixasistente.app.apoyo.FormaApoyo
import com.fenixasistente.app.ui.PantallaApoyo
import com.fenixasistente.app.ui.PantallaAcercaDe
import com.fenixasistente.app.bolita.PaletaBolita
import com.fenixasistente.app.ui.PantallaChat
import com.fenixasistente.app.ui.TemaFenix
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.map
import com.fenixasistente.app.llm.CatalogoModelos
import com.fenixasistente.app.asistente.limpiarNombre
import com.fenixasistente.app.bienvenida.PantallaBienvenida
import com.fenixasistente.app.bienvenida.AccionesBienvenida

class MainActivity : ComponentActivity() {
    private val app get() = application as FenixApp
    /** La conversación es una sola para toda la app (la comparte la activación por «Fénix, despierta»). */
    private val vm get() = app.conversador
    private val ajustesVm: AjustesViewModel by viewModels()

    /** true si el permiso de micrófono se pidió desde el widget o el atajo (al concederlo, inicio rápido). */
    private var micParaInicioRapido = false

    private val pedirMicrofono = registerForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        when {
            !concedido -> vm.permisoDenegado()
            micParaInicioRapido -> vm.inicioRapido()
            else -> vm.microfono()
        }
        micParaInicioRapido = false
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

    private val pedirContactos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ajustesVm.refrescar()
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
        // Al girar la pantalla se recrea la actividad con el mismo intent: solo se atiende la primera vez.
        if (savedInstanceState == null) atenderIntent(intent)
        setContent {
            TemaFenix {
                var enAjustes by rememberSaveable { mutableStateOf(false) }
                var enApoyo by rememberSaveable { mutableStateOf(false) }
                var enAcercaDe by rememberSaveable { mutableStateOf(false) }
                var enPanel by rememberSaveable { mutableStateOf(false) }
                // «Abre mi panel» por voz (o el intent del mismo nombre): se atiende aquí y se vuelve a false.
                val pedidoPanel by app.pedirPanel.collectAsStateWithLifecycle()
                LaunchedEffect(pedidoPanel) {
                    if (pedidoPanel) {
                        enAjustes = false; enApoyo = false; enAcercaDe = false
                        enPanel = true
                        app.pedirPanel.value = false
                    }
                }
                val bienvenidaCompleta by remember { app.ajustes.bienvenidaCompleta.map<Boolean, Boolean?> { it } }
                    .collectAsStateWithLifecycle(initialValue = null)
                if (bienvenidaCompleta == null) {
                    // Leyendo los ajustes: un instante en blanco.
                } else if (bienvenidaCompleta == false) {
                    val filas by ajustesVm.filas.collectAsStateWithLifecycle()
                    PantallaBienvenida(
                        modelo = filas.firstOrNull { it.modelo == CatalogoModelos.predeterminado },
                        oye = ajustesVm.oye.collectAsStateWithLifecycle().value,
                        a = AccionesBienvenida(
                            descargarModelo = { ajustesVm.descargar(CatalogoModelos.predeterminado) },
                            importarModelo = { importando = CatalogoModelos.predeterminado; elegirArchivo.launch(arrayOf("*/*")) },
                            descargarDetector = ajustesVm::descargarDetector,
                            activarVoz = { cambiarDespertar(true) },
                            pedirPermisoOverlay = ::abrirAjustesOverlay,
                            abrirBateria = ::abrirAjustesBateria,
                            terminar = { nombre ->
                                lifecycleScope.launch {
                                    app.ajustes.guardar(nombre = limpiarNombre(nombre), bienvenidaCompleta = true)
                                    vm.revisarModelo()
                                }
                            },
                        ),
                    )
                } else if (enPanel) {
                    BackHandler { enPanel = false }
                    LaunchedEffect(Unit) { app.mostrarPanel() }
                    PantallaPanel(
                        estado = app.repoPanel.estado.collectAsStateWithLifecycle().value,
                        actualizando = app.actualizandoPanel.collectAsStateWithLifecycle().value,
                        alActualizar = app::actualizarPanel,
                        alAbrirCompleto = { url ->
                            if (!abrirEnlaceExterno(this, url)) {
                                Toast.makeText(this, "No encontré un navegador para abrir el panel.", Toast.LENGTH_LONG).show()
                            }
                        },
                        alAjustes = { enPanel = false; enAjustes = true },
                        volver = { enPanel = false },
                    )
                } else if (enAcercaDe) {
                    PantallaAcercaDe(volver = { enAcercaDe = false })
                } else if (enApoyo) {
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
                        nombre = ajustesVm.nombre.collectAsStateWithLifecycle().value,
                        permisoContactos = ajustesVm.permisoContactos.collectAsStateWithLifecycle().value,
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
                            guardarNombre = { ajustesVm.guardarNombre(it) },
                            faltaDetector = ajustesVm::avisarFaltaDetector,
                            pedirPermisoContactos = {
                                pedirContactos.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE))
                            },
                            guardarVelocidad = { ajustesVm.guardarVelocidad(it) },
                            guardarConversacion = { ajustesVm.guardarConversacion(it) },
                            descargarDetector = ajustesVm::descargarDetector,
                            importarDetector = { importando = ModeloVosk.ES_PEQUENO; elegirArchivo.launch(arrayOf("*/*")) },
                            cancelarDetector = ajustesVm::cancelarDetector,
                            borrarDetector = ajustesVm::borrarDetector,
                            cambiarDespertar = ::cambiarDespertar,
                            pedirPermisoOverlay = ::abrirAjustesOverlay,
                            guardarSensibilidad = { ajustesVm.guardarSensibilidad(it) },
                            guardarPaleta = { p -> lifecycleScope.launch { app.ajustes.guardar(paleta = p) } },
                            abrirApoyo = {
                                when (val f = app.formaApoyo.value) {
                                    is FormaApoyo.Enlace -> abrirEnlace(f.url)
                                    else -> enApoyo = true
                                }
                            },
                            abrirAcercaDe = { enAcercaDe = true },
                            guardarPanel = app::activarPanel,
                            quitarPanel = app::quitarPanel,
                        ),
                        oye = ajustesVm.oye.collectAsStateWithLifecycle().value,
                        paleta = app.ajustes.paleta.collectAsStateWithLifecycle(PaletaBolita.FUEGO).value,
                        apoyador = app.apoyador.collectAsStateWithLifecycle().value,
                        apoyoDisponible = app.formaApoyo.collectAsStateWithLifecycle().value != FormaApoyo.Ninguna,
                        apoyoExterno = app.formaApoyo.collectAsStateWithLifecycle().value is FormaApoyo.Enlace,
                        panelActivo = app.panelActivo.collectAsStateWithLifecycle().value,
                        panelIlegible = app.panelIlegible.collectAsStateWithLifecycle().value,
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
                        alPanel = if (app.panelActivo.collectAsStateWithLifecycle().value) ({ enPanel = true }) else null,
                    )
                }
            }
        }
    }

    /** Lista de optimización de batería de Android (sin pedir REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, que Play restringe). */
    private fun abrirAjustesBateria() {
        runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
    }

    /** Algunos teléfonos (Android Go) no tienen esta pantalla: se abre la ficha de la app en su lugar. */
    private fun abrirAjustesOverlay() {
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            .recoverCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            .onFailure { Log.w("Fenix", "No hay pantalla para el permiso de superposición", it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        atenderIntent(intent)
    }

    /** Widget o atajo «Hablar con Fénix»: escuchar en el acto (el modelo carga mientras hablas). */
    private fun atenderIntent(i: Intent?) {
        if (i?.action == ACCION_PANEL) {
            i.action = null
            app.pedirPanel.value = true
            return
        }
        if (i?.action != ACCION_HABLAR) return
        i.action = null
        if (tienePermiso(Manifest.permission.RECORD_AUDIO)) vm.inicioRapido()
        else {
            micParaInicioRapido = true
            pedirMicrofono.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    /** La página de donaciones (solo en el APK de GitHub) se abre en el navegador. */
    private fun abrirEnlace(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Log.w("Fenix", "No hay navegador para abrir $url", it) }
    }

    private fun tocarMicrofono() {
        val tiene = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (tiene) vm.microfono() else pedirMicrofono.launch(Manifest.permission.RECORD_AUDIO)
    }

    companion object {
        /** Acción del widget y del atajo estático (res/xml/atajos.xml). */
        const val ACCION_HABLAR = "com.fenixasistente.app.HABLAR"

        /** «Abre mi panel» por voz con la app en segundo plano. */
        const val ACCION_PANEL = "com.fenixasistente.app.PANEL"

        fun intentPanel(c: Context): Intent = Intent(c, MainActivity::class.java)
            .setAction(ACCION_PANEL)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun intentHablar(c: Context): Intent = Intent(c, MainActivity::class.java)
            .setAction(ACCION_HABLAR)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
