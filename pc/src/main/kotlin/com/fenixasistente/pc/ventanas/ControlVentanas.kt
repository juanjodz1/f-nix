package com.fenixasistente.pc.ventanas

import com.fenixasistente.app.conversacion.Mensaje
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Qué ventanas de Fénix están abiertas. Regla de Juan: el globo se abre solo al tocar la bolita (ni la voz, ni
 * Super+F, ni un recordatorio lo abren). La pantalla grande se abre y se cierra con Super+J.
 *
 * @param hablar lo que hace Super+F (escuchar, o dejar de escuchar si ya escucha).
 */
class ControlVentanas(private val hablar: () -> Unit) {
    val globo = MutableStateFlow(false)
    val grande = MutableStateFlow(false)

    fun tocarBolita() { globo.value = !globo.value }

    fun cerrarGlobo() { globo.value = false }

    /** «Fénix, despierta»: escucha sin abrir ninguna ventana. */
    fun despertado() = Unit

    fun cerrarGrande() { grande.value = false }

    /** Una orden del buzón (los atajos de teclado de GNOME). */
    fun orden(o: String) {
        when (o) {
            "hablar" -> hablar()
            "grande" -> {
                grande.value = !grande.value
                // Encima de la pantalla grande el globo solo estorba (y ella ya muestra la conversación).
                if (grande.value) globo.value = false
            }
        }
    }
}

/**
 * Lo último que dijo el usuario y lo que Fénix respondió después (sus mensajes juntos), para la pantalla grande.
 * Si Fénix habló sin que le preguntaran (un recordatorio), solo su parte.
 */
fun ultimoIntercambio(mensajes: List<Mensaje>): Pair<Mensaje?, String?> {
    val i = mensajes.indexOfLast { it.delUsuario }
    val respuesta = mensajes.drop(i + 1).filter { !it.delUsuario }.joinToString(" ") { it.texto.trim() }
    return mensajes.getOrNull(i) to respuesta.ifEmpty { null }
}
