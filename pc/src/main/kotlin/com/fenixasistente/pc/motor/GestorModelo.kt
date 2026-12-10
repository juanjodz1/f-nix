package com.fenixasistente.pc.motor

import com.fenixasistente.app.llm.Descargador
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.Progreso
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Qué archivos usa el motor y la descarga del modelo desde el globo.
 * Para pruebas se puede apuntar a otros archivos con FENIX_SERVIDOR, FENIX_MODELO_PC y FENIX_PROYECTOR.
 * [vision] es la pieza opcional para mirar imágenes: sin ella el chat funciona igual.
 */
class GestorModelo(
    private val descargador: Descargador,
    val info: ModeloInfo,
    private val servidorPorDefecto: File,
    private val alcance: CoroutineScope,
    private val entorno: Map<String, String> = System.getenv(),
    private val alTerminar: () -> Unit = {},
    val vision: ModeloInfo? = null,
) {
    private val _progreso = MutableStateFlow<Progreso?>(null)
    /** null = sin descarga en curso. */
    val progreso: StateFlow<Progreso?> = _progreso.asStateFlow()
    private val _bajando = MutableStateFlow<ModeloInfo?>(null)
    /** Qué archivo se está bajando ahora (el modelo o la pieza de visión). */
    val bajando: StateFlow<ModeloInfo?> = _bajando.asStateFlow()
    private var trabajo: Job? = null

    fun binario(): File? = (entorno["FENIX_SERVIDOR"]?.let(::File) ?: servidorPorDefecto).takeIf { it.canExecute() }

    fun modelo(): File? = entorno["FENIX_MODELO_PC"]?.let(::File)?.takeIf { it.isFile }
        ?: descargador.ruta(info).takeIf { descargador.estaDescargado(info) }

    fun proyector(): File? = entorno["FENIX_PROYECTOR"]?.let(::File)?.takeIf { it.isFile }
        ?: vision?.let { v -> descargador.ruta(v).takeIf { descargador.estaDescargado(v) } }

    val faltaVision: Boolean get() = vision != null && proyector() == null

    /** Baja lo que falte: primero el modelo, después la pieza de visión. Si algo falla, se detiene ahí. */
    fun descargar() {
        if (trabajo?.isActive == true) return
        trabajo = alcance.launch {
            val faltan = buildList {
                if (modelo() == null) add(info)
                if (faltaVision) add(vision!!)
            }
            for (m in faltan) {
                _bajando.value = m
                var listo = false
                descargador.descargar(m).collect { p ->
                    if (p == Progreso.Listo) listo = true else _progreso.value = p
                }
                if (!listo) { _bajando.value = null; return@launch }
            }
            _progreso.value = null
            _bajando.value = null
            if (faltan.isNotEmpty()) alTerminar()
        }
    }
}

/** «1,2 de 4,7 GB (25 %)». */
fun textoProgreso(bytes: Long, total: Long): String {
    fun gb(b: Long) = "%.1f".format(java.util.Locale.forLanguageTag("es-CO"), b / 1e9)
    val pct = if (total > 0) (bytes * 100 / total) else 0
    return "${gb(bytes)} de ${gb(total)} GB ($pct %)"
}
