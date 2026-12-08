package com.fenixasistente.app.ui

import android.provider.Settings
import com.fenixasistente.app.activacion.ModeloVosk
import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.app.activacion.ServicioEscucha
import com.fenixasistente.app.conversacion.Contadores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fenixasistente.app.FenixApp
import com.fenixasistente.app.llm.CatalogoModelos
import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.Plantilla
import com.fenixasistente.app.llm.Progreso
import com.fenixasistente.app.llm.Rol
import com.fenixasistente.app.llm.Turno
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.fenixasistente.app.asistente.limpiarNombre
import java.io.File

/** Estado de un modelo en la lista de Ajustes. */
/** Lo que muestra la sección «Fénix, despierta» de Ajustes. */
data class EstadoDespertar(
    val detectorListo: Boolean = false,
    val progreso: Progreso? = null,
    val activo: Boolean = false,
    val permisoOverlay: Boolean = false,
    val sensibilidad: Sensibilidad = Sensibilidad.MEDIA,
    val contadores: Contadores? = null,
    val aviso: String = "",
)

data class FilaModelo(
    val modelo: ModeloInfo,
    val descargado: Boolean,
    val enUso: Boolean,
    val progreso: Progreso? = null,
)

/** Ajustes: descargar/importar/borrar modelos, elegir el activo, probarlo y cambiar preferencias. */
class AjustesViewModel(app: Application) : AndroidViewModel(app) {
    private val j = app as FenixApp
    private val progresos = MutableStateFlow<Map<String, Progreso>>(emptyMap())
    private val trabajos = mutableMapOf<String, Job>()

    private val _filas = MutableStateFlow(calcularFilas())
    val filas: StateFlow<List<FilaModelo>> = _filas.asStateFlow()

    val estadoMotor: StateFlow<EstadoMotor> = j.motor.estado
    val ciudad: StateFlow<String> = j.ajustes.ciudad.stateIn(viewModelScope, SharingStarted.Eagerly, "Cali")
    val nombre: StateFlow<String> = j.ajustes.nombre.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val velocidadVoz: StateFlow<Float> = j.velocidadVoz
    val segundosConversacion: StateFlow<Int> = j.segundosConversacion

    private val _prueba = MutableStateFlow("")
    val prueba: StateFlow<String> = _prueba.asStateFlow()
    private val _ramMb = MutableStateFlow(ramUsadaMb())
    val ramMb: StateFlow<Long> = _ramMb.asStateFlow()

    private val _oye = MutableStateFlow(EstadoDespertar())
    val oye: StateFlow<EstadoDespertar> = _oye.asStateFlow()
    private var trabajoDetector: Job? = null

    // Antes del init: el init llama a refrescar(), que lo usa (declarado después era null → la app se cerraba).
    private val _permisoContactos = MutableStateFlow(false)
    /** Fénix puede leer los contactos (para llamar, SMS y WhatsApp por voz). */
    val permisoContactos: StateFlow<Boolean> = _permisoContactos.asStateFlow()

    init {
        viewModelScope.launch { j.modeloActual.collect { refrescar() } }
        viewModelScope.launch { j.ajustes.despertarVoz.collect { a -> _oye.update { it.copy(activo = a) } } }
        viewModelScope.launch { j.ajustes.sensibilidad.collect { s -> _oye.update { it.copy(sensibilidad = s) } } }
        viewModelScope.launch { j.conversador.contadores.collect { c -> _oye.update { it.copy(contadores = c) } } }
    }

    // ---- «Fénix, despierta» ----

    fun descargarDetector() = seguirDetector(j.descargador.descargar(ModeloVosk.ES_PEQUENO))

    fun importarDetector(uri: Uri) {
        val entrada = getApplication<Application>().contentResolver.openInputStream(uri) ?: return
        seguirDetector(j.descargador.importar(entrada, ModeloVosk.ES_PEQUENO))
    }

    /** Baja (o copia) el zip, comprueba el SHA-256 y lo descomprime; el zip se borra al final para no ocupar el doble. */
    private fun seguirDetector(flujo: Flow<Progreso>) {
        if (trabajoDetector?.isActive == true) return
        trabajoDetector = viewModelScope.launch {
            flujo.collect { p -> _oye.update { it.copy(progreso = p, aviso = "") } }
            if (_oye.value.progreso == Progreso.Listo) {
                _oye.update { it.copy(progreso = Progreso.Verificando) }
                val zip = j.descargador.ruta(ModeloVosk.ES_PEQUENO)
                val ok = withContext(Dispatchers.IO) { ModeloVosk.descomprimir(zip, j.dirVosk).also { zip.delete() } }
                _oye.update { it.copy(progreso = if (ok) null else Progreso.Fallo("el archivo no trae el modelo")) }
            }
            refrescar()
        }
    }

    fun cancelarDetector() {
        trabajoDetector?.cancel()
        _oye.update { it.copy(progreso = null) }
    }

    fun borrarDetector() {
        desactivarDespertar()
        j.dirVosk.deleteRecursively()
        refrescar()
    }

    /** Se llama con los permisos ya pedidos. Sin el modelo no se activa. */
    fun activarDespertar(microfonoConcedido: Boolean) {
        when {
            !ModeloVosk.listo(j.dirVosk) -> _oye.update { it.copy(aviso = "Falta descargar el detector.") }
            !microfonoConcedido -> _oye.update { it.copy(aviso = "Sin permiso de micrófono no puedo escuchar.") }
            else -> viewModelScope.launch {
                j.ajustes.guardar(despertarVoz = true)
                _oye.update { it.copy(aviso = "") }
                ServicioEscucha.iniciar(getApplication())
            }
        }
    }

    fun desactivarDespertar() = viewModelScope.launch {
        j.ajustes.guardar(despertarVoz = false)
        ServicioEscucha.detener(getApplication())
    }

    fun guardarSensibilidad(s: Sensibilidad) = viewModelScope.launch { j.ajustes.guardar(sensibilidad = s) }

    private fun calcularFilas() = CatalogoModelos.todos.map { m ->
        FilaModelo(m, j.descargador.estaDescargado(m), m == j.modeloActual.value, progresos.value[m.id])
    }

    /** También al volver a la app (p. ej. desde la pantalla del permiso «Mostrar sobre otras apps»). */
    fun refrescar() {
        _permisoContactos.value = androidx.core.content.ContextCompat.checkSelfPermission(
            getApplication(), android.Manifest.permission.READ_CONTACTS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        _filas.value = calcularFilas()
        _ramMb.value = ramUsadaMb()
        _oye.update {
            it.copy(detectorListo = ModeloVosk.listo(j.dirVosk), permisoOverlay = Settings.canDrawOverlays(getApplication()))
        }
    }

    fun descargar(m: ModeloInfo) = seguir(m, j.descargador.descargar(m))

    fun importar(m: ModeloInfo, uri: Uri) {
        val entrada = getApplication<Application>().contentResolver.openInputStream(uri) ?: return
        seguir(m, j.descargador.importar(entrada, m))
    }

    private fun seguir(m: ModeloInfo, flujo: Flow<Progreso>) {
        if (trabajos[m.id]?.isActive == true) return
        trabajos[m.id] = viewModelScope.launch {
            flujo.collect { p ->
                progresos.update { it + (m.id to p) }
                refrescar()
            }
            if (progresos.value[m.id] == Progreso.Listo) progresos.update { it - m.id }
            refrescar()
        }
    }

    fun cancelar(m: ModeloInfo) {
        trabajos[m.id]?.cancel()
        progresos.update { it - m.id }
        refrescar()
    }

    fun borrar(m: ModeloInfo) {
        if (m == j.modeloActual.value) j.motor.liberar()
        j.descargador.borrar(m)
        refrescar()
    }

    fun usar(m: ModeloInfo) = viewModelScope.launch { j.ajustes.guardar(modeloId = m.id) }

    fun guardarNombre(n: String) = viewModelScope.launch { j.ajustes.guardar(nombre = limpiarNombre(n)) }
    fun avisarFaltaDetector() = _oye.update { it.copy(aviso = "Falta descargar el detector.") }
    fun guardarCiudad(c: String) = viewModelScope.launch { if (c.isNotBlank()) j.ajustes.guardar(ciudad = c.trim()) }
    fun guardarVelocidad(v: Float) = viewModelScope.launch { j.ajustes.guardar(velocidadVoz = v) }
    fun guardarConversacion(s: Int) = viewModelScope.launch { j.ajustes.guardar(segundosConversacion = s) }

    /** Genera hasta 64 tokens para medir velocidad y comprobar que el modelo carga. */
    fun probarModelo() {
        viewModelScope.launch {
            _prueba.value = "cargando y generando…"
            val prompt = Plantilla.chatml(
                listOf(
                    Turno(Rol.SISTEMA, "Eres Fénix, un asistente de voz. Responde en español, breve."),
                    Turno(Rol.USUARIO, "Di hola en una frase."),
                )
            )
            val texto = StringBuilder()
            _prueba.value = runCatching {
                j.motor.generar(prompt, null, 64).collect { texto.append(it); _prueba.value = texto.toString() }
                texto.toString().trim()
            }.getOrElse { "error: ${it.message}" }
            refrescar()
        }
    }

    /** Memoria que ocupa ahora la app (incluye el modelo cargado). */
    private fun ramUsadaMb(): Long = runCatching {
        File("/proc/self/status").readLines().first { it.startsWith("VmRSS:") }
            .filter { it.isDigit() }.toLong() / 1024
    }.getOrDefault(0L)
}
