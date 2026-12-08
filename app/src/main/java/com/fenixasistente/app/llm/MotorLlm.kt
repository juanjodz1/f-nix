package com.fenixasistente.app.llm

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface EstadoMotor {
    data object SinModelo : EstadoMotor
    data object Cargando : EstadoMotor
    data class Listo(val modelo: ModeloInfo, val tokensPorSegundo: Float) : EstadoMotor
    data class Fallo(val mensaje: String) : EstadoMotor
}

/** Se lanza al generar cuando no hay modelo usable; el mensaje se puede decir tal cual. */
class MotorNoDisponible(mensaje: String) : Exception(mensaje)

interface MotorLlm {
    val estado: StateFlow<EstadoMotor>
    /** Carga el modelo si hace falta. Devuelve false (y deja el estado en Fallo) si no se pudo. */
    suspend fun asegurarCargado(): Boolean
    /** Genera texto en trozos. Lanza [MotorNoDisponible] si no hay modelo. */
    fun generar(prompt: String, gramatica: String?, maxTokens: Int = 256): Flow<String>
    fun liberar()
}

private const val HILOS = 4                 // los 4 núcleos grandes (Cortex-A78) del Snapdragon 7s Gen 2
private const val CONTEXTO = 4096
private const val INACTIVIDAD_MS = 5 * 60 * 1000L

/**
 * Motor basado en llama.cpp. Carga el modelo bajo demanda y lo libera tras 5 minutos sin uso,
 * para no gastar RAM ni batería cuando no hablas con Fénix.
 */
class MotorLlama(
    private val nativo: Nativo,
    private val rutaModelo: () -> File?,
    private val modelo: () -> ModeloInfo,
    private val alcance: CoroutineScope,
    private val despacho: CoroutineDispatcher = Dispatchers.Default,
) : MotorLlm {
    private val _estado = MutableStateFlow<EstadoMotor>(EstadoMotor.SinModelo)
    override val estado: StateFlow<EstadoMotor> = _estado.asStateFlow()

    private val candado = Mutex()       // una sola carga/generación a la vez
    private var ptr = 0L
    private var temporizador: Job? = null

    override suspend fun asegurarCargado(): Boolean = candado.withLock { cargarSinCandado() }

    private suspend fun cargarSinCandado(): Boolean {
        if (ptr != 0L) return true
        val ruta = rutaModelo()
        if (ruta == null) {
            _estado.value = EstadoMotor.Fallo("falta descargar el modelo")
            return false
        }
        _estado.value = EstadoMotor.Cargando
        val p = withContext(despacho) { runCatching { nativo.cargar(ruta.path, HILOS, CONTEXTO) }.getOrDefault(0L) }
        if (p == 0L) {
            _estado.value = EstadoMotor.Fallo("No pude cargar el modelo; prueba el de 1.5B en Ajustes")
            return false
        }
        ptr = p
        _estado.value = EstadoMotor.Listo(modelo(), 0f)
        programarLiberacion()
        return true
    }

    override fun generar(prompt: String, gramatica: String?, maxTokens: Int): Flow<String> = channelFlow {
        candado.withLock {
            if (!cargarSinCandado()) {
                throw MotorNoDisponible((_estado.value as? EstadoMotor.Fallo)?.mensaje ?: "el modelo no está listo")
            }
            temporizador?.cancel()
            val inicio = System.nanoTime()
            val n = withContext(despacho) {
                nativo.generar(ptr, prompt, gramatica, maxTokens) { bytes ->
                    trySendBlocking(String(bytes, Charsets.UTF_8)).isSuccess && isActive
                }
            }
            val segundos = (System.nanoTime() - inicio) / 1e9f
            if (n > 0 && segundos > 0f) _estado.value = EstadoMotor.Listo(modelo(), n / segundos)
            programarLiberacion()
        }
    }

    override fun liberar() {
        temporizador?.cancel()
        alcance.launch {
            candado.withLock {
                if (ptr != 0L) {
                    nativo.liberar(ptr)
                    ptr = 0L
                }
                _estado.value = EstadoMotor.SinModelo
            }
        }
    }

    private fun programarLiberacion() {
        temporizador?.cancel()
        temporizador = alcance.launch {
            delay(INACTIVIDAD_MS)
            liberar()
        }
    }
}
