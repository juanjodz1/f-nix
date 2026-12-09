package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.DetectorFrase
import com.fenixasistente.app.activacion.Situacion
import com.fenixasistente.app.activacion.debeEscuchar
import com.fenixasistente.pc.ajustes.AjustesPc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Decide cuándo corre el detector de «Fénix, despierta»: con el ajuste encendido, el modelo Vosk instalado y sin
 * conversación en curso (así Fénix no se oye a sí mismo ni pelea por el micrófono). Cada detección llama a
 * [alDespertar]; el detector se para solo al detectar y vuelve cuando termina la conversación.
 */
class ControlEscucha(
    private val detector: DetectorFrase,
    ajustes: StateFlow<AjustesPc>,
    private val voskListo: () -> Boolean,
    ocupado: StateFlow<Boolean>,
    alcance: CoroutineScope,
    alDespertar: suspend () -> Unit,
) {
    /** Sube tras cada despertar, para revisar de nuevo aunque ni los ajustes ni [ocupado] hayan cambiado. */
    private val revisar = MutableStateFlow(0)

    init {
        alcance.launch {
            combine(ajustes, ocupado, revisar) { a, o, _ ->
                Situacion(interruptor = a.escucharFrase, modeloListo = voskListo(), enLlamada = false, conversando = o)
            }.collect { s -> if (debeEscuchar(s)) detector.empezar() else detector.parar() }
        }
        alcance.launch {
            detector.detecciones.collect {
                try { alDespertar() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                revisar.update { it + 1 }
            }
        }
    }
}
