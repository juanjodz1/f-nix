package com.fenixasistente.app.activacion

/** Lo que importa para decidir si el detector debe estar escuchando ahora. */
data class Situacion(
    val interruptor: Boolean,
    val modeloListo: Boolean,
    /** Llamada o videollamada en curso (modo de audio de comunicación). */
    val enLlamada: Boolean,
    /** Hay un turno de conversación en curso: el micrófono lo usa el reconocedor. */
    val conversando: Boolean,
)

fun debeEscuchar(s: Situacion): Boolean = s.interruptor && s.modeloListo && !s.enLlamada && !s.conversando

enum class Lectura { DATOS, NADA, FALLO }

/** Resultado de AudioRecord.read: negativo = error (servidor de audio reiniciado, grabación caída). */
fun clasificarLectura(n: Int): Lectura = when { n > 0 -> Lectura.DATOS; n == 0 -> Lectura.NADA; else -> Lectura.FALLO }

/** Espera antes de volver a abrir el micrófono tras un fallo: 1 s, 5 s y después cada 30 s. */
fun esperaReintento(intento: Int): Long = when (intento) { 0 -> 1_000L; 1 -> 5_000L; else -> 30_000L }
