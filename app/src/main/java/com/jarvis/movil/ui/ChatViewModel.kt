package com.jarvis.movil.ui

/** Un mensaje de la conversación. `deJuan` = lo dijo el usuario; si no, lo dijo Jarvis. */
data class Mensaje(val deJuan: Boolean, val texto: String, val hora: String)

/**
 * Todo lo que la pantalla necesita para dibujarse. Es inmutable: cada cambio crea una copia nueva
 * (así Compose sabe exactamente cuándo redibujar).
 */
data class EstadoChat(
    val estado: String = "listo",
    val mensajes: List<Mensaje> = emptyList(),
    val escuchando: Boolean = false,
)

private const val MAX_MENSAJES = 60

/** Devuelve una copia con el mensaje añadido al final, conservando solo los últimos 60. */
fun EstadoChat.conMensaje(m: Mensaje): EstadoChat = copy(mensajes = (mensajes + m).takeLast(MAX_MENSAJES))
