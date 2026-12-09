package com.fenixasistente.app.llm

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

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
