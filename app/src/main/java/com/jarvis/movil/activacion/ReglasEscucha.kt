package com.jarvis.movil.activacion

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

enum class Pantalla { APAGADA_O_BLOQUEADA, LIBRE }

/** La bolita solo sale con la pantalla encendida y desbloqueada, fuera de la app de Jarvis y con el permiso. */
fun mostrarBolita(p: Pantalla, appVisible: Boolean, permisoOverlay: Boolean): Boolean =
    p == Pantalla.LIBRE && !appVisible && permisoOverlay
