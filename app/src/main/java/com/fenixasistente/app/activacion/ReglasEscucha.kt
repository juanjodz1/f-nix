package com.fenixasistente.app.activacion

enum class Pantalla { APAGADA_O_BLOQUEADA, LIBRE }

/** La bolita solo sale con la pantalla encendida y desbloqueada, fuera de la app de Fénix y con el permiso. */
fun mostrarBolita(p: Pantalla, appVisible: Boolean, permisoOverlay: Boolean): Boolean =
    p == Pantalla.LIBRE && !appVisible && permisoOverlay

/** Llamada en curso o sonando (el timbre también: Fénix no debe hablar encima). */
fun esLlamada(modoAudio: Int): Boolean = modoAudio == android.media.AudioManager.MODE_RINGTONE ||
    modoAudio == android.media.AudioManager.MODE_IN_CALL || modoAudio == android.media.AudioManager.MODE_IN_COMMUNICATION

/** Fénix se calla solo cuando la llamada EMPIEZA; durante una llamada ya en curso se puede usar el chat. */
fun debeCallar(llamadaAntes: Boolean, llamadaAhora: Boolean, ocupado: Boolean): Boolean = !llamadaAntes && llamadaAhora && ocupado

/** Crea algo de Android que puede fallar al iniciar (p. ej. ToneGenerator) sin tumbar la app. */
fun <T> crearSeguro(fabrica: () -> T): T? = runCatching(fabrica).getOrNull()
