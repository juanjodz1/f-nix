package com.jarvis.movil.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.movil.JarvisApp
import com.jarvis.movil.llm.CatalogoModelos
import com.jarvis.movil.llm.EstadoMotor
import com.jarvis.movil.llm.ModeloInfo
import com.jarvis.movil.llm.Plantilla
import com.jarvis.movil.llm.Progreso
import com.jarvis.movil.llm.Rol
import com.jarvis.movil.llm.Turno
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Estado de un modelo en la lista de Ajustes. */
data class FilaModelo(
    val modelo: ModeloInfo,
    val descargado: Boolean,
    val enUso: Boolean,
    val progreso: Progreso? = null,
)

/** Ajustes: descargar/importar/borrar modelos, elegir el activo, probarlo y cambiar preferencias. */
class AjustesViewModel(app: Application) : AndroidViewModel(app) {
    private val j = app as JarvisApp
    private val progresos = MutableStateFlow<Map<String, Progreso>>(emptyMap())
    private val trabajos = mutableMapOf<String, Job>()

    private val _filas = MutableStateFlow(calcularFilas())
    val filas: StateFlow<List<FilaModelo>> = _filas.asStateFlow()

    val estadoMotor: StateFlow<EstadoMotor> = j.motor.estado
    val ciudad: StateFlow<String> = j.ajustes.ciudad.stateIn(viewModelScope, SharingStarted.Eagerly, "Cali")
    val velocidadVoz: StateFlow<Float> = j.velocidadVoz
    val segundosConversacion: StateFlow<Int> = j.segundosConversacion

    private val _prueba = MutableStateFlow("")
    val prueba: StateFlow<String> = _prueba.asStateFlow()
    private val _ramMb = MutableStateFlow(ramUsadaMb())
    val ramMb: StateFlow<Long> = _ramMb.asStateFlow()

    init {
        viewModelScope.launch { j.modeloActual.collect { refrescar() } }
    }

    private fun calcularFilas() = CatalogoModelos.todos.map { m ->
        FilaModelo(m, j.descargador.estaDescargado(m), m == j.modeloActual.value, progresos.value[m.id])
    }

    private fun refrescar() {
        _filas.value = calcularFilas()
        _ramMb.value = ramUsadaMb()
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

    fun guardarCiudad(c: String) = viewModelScope.launch { if (c.isNotBlank()) j.ajustes.guardar(ciudad = c.trim()) }
    fun guardarVelocidad(v: Float) = viewModelScope.launch { j.ajustes.guardar(velocidadVoz = v) }
    fun guardarConversacion(s: Int) = viewModelScope.launch { j.ajustes.guardar(segundosConversacion = s) }

    /** Genera hasta 64 tokens para medir velocidad y comprobar que el modelo carga. */
    fun probarModelo() {
        viewModelScope.launch {
            _prueba.value = "cargando y generando…"
            val prompt = Plantilla.chatml(
                listOf(
                    Turno(Rol.SISTEMA, "Eres Jarvis, un asistente de voz. Responde en español, breve."),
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
