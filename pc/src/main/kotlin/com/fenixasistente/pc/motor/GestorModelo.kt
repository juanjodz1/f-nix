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
 * Para pruebas se puede apuntar a otros archivos con FENIX_SERVIDOR y FENIX_MODELO_PC.
 */
class GestorModelo(
    private val descargador: Descargador,
    val info: ModeloInfo,
    private val servidorPorDefecto: File,
    private val alcance: CoroutineScope,
    private val entorno: Map<String, String> = System.getenv(),
    private val alTerminar: () -> Unit = {},
) {
    private val _progreso = MutableStateFlow<Progreso?>(null)
    /** null = sin descarga en curso. */
    val progreso: StateFlow<Progreso?> = _progreso.asStateFlow()
    private var trabajo: Job? = null

    fun binario(): File? = (entorno["FENIX_SERVIDOR"]?.let(::File) ?: servidorPorDefecto).takeIf { it.canExecute() }

    fun modelo(): File? = entorno["FENIX_MODELO_PC"]?.let(::File)?.takeIf { it.isFile }
        ?: descargador.ruta(info).takeIf { descargador.estaDescargado(info) }

    fun descargar() {
        if (trabajo?.isActive == true) return
        trabajo = alcance.launch {
            descargador.descargar(info).collect { p ->
                _progreso.value = p
                if (p == Progreso.Listo) { _progreso.value = null; alTerminar() }
            }
        }
    }
}

/** «1,2 de 4,7 GB (25 %)». */
fun textoProgreso(bytes: Long, total: Long): String {
    fun gb(b: Long) = "%.1f".format(java.util.Locale.forLanguageTag("es-CO"), b / 1e9)
    val pct = if (total > 0) (bytes * 100 / total) else 0
    return "${gb(bytes)} de ${gb(total)} GB ($pct %)"
}
