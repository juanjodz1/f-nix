package com.fenixasistente.pc.pantalla

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * «Modo pantalla»: después de una pregunta sobre la pantalla, cada mensaje vuelve a tomar una foto nueva.
 * Se apaga solo a los [duracionMs] sin una nueva mirada, o con [apagar] (✕, cerrar el globo, un error).
 */
class ModoPantalla(private val alcance: CoroutineScope, private val duracionMs: Long = 120_000) {
    private val _activo = MutableStateFlow(false)
    val activo: StateFlow<Boolean> = _activo.asStateFlow()
    private var plazo: Job? = null

    @Synchronized fun activar() {
        plazo?.cancel()
        _activo.value = true
        plazo = alcance.launch { delay(duracionMs); _activo.value = false }
    }

    @Synchronized fun apagar() {
        plazo?.cancel()
        plazo = null
        _activo.value = false
    }
}
