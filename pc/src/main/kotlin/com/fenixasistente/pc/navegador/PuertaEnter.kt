package com.fenixasistente.pc.navegador

import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * La regla de Enter de una tarea, en el código y no en el prompt: Claude puede saltarse sus reglas si una página o un
 * correo en pantalla se lo pide, y Enter envía mensajes o corre comandos. Una acción con Enter ([pulsaEnter]) pregunta
 * «Pulsar Enter: …» hasta que Juan dice «sí» a una de esas preguntas; desde entonces ya no pregunta en esta tarea.
 * Un «sí» a un pedir_permiso de Claude no cuenta (el resumen lo escribe Claude). La usan [AgenteClaude] y AgenteCodigo.
 */
class PuertaEnter(private val idioma: IdiomaActual) {
    /** true en cuanto Juan dijo «sí» a un «Pulsar Enter» en esta tarea. */
    var permitido = false
        private set

    /** Lo último que se escribió y aún no se envió con Enter (para decir qué se enviaría). */
    private var ultimoEscrito = ""

    /** true si la acción hay que preguntarla antes de hacerla. */
    fun pregunta(accion: String, entrada: JsonObject): Boolean = pulsaEnter(accion, entrada) && !permitido

    /** Juan dijo «sí» a un «Pulsar Enter». */
    fun permitir() {
        permitido = true
    }

    /** Anota lo que se escribió (o que se envió con Enter) tras hacer la acción. */
    fun anotar(accion: String, entrada: JsonObject, resultado: ResultadoAccion) {
        if (resultado.error) return
        when {
            // Con Enter lo escrito ya se envió: queda solo lo que va después del último salto de línea.
            accion == "type" -> ultimoEscrito = texto(entrada).split('\n', '\r').last()
            pulsaEnter(accion, entrada) -> ultimoEscrito = ""
        }
    }

    /** «Pulsar Enter: <las últimas palabras escritas>», o la tecla si no se escribió nada. */
    fun resumen(accion: String, entrada: JsonObject): String {
        val t = texto(entrada)
        val escrito = (if (accion == "type") ultimasPalabras(t) else "").ifEmpty { ultimasPalabras(ultimoEscrito) }
        val que = escrito.ifEmpty { if (accion == "type") "Enter" else t.trim() }
        return idioma.t("Pulsar Enter: $que", "Premere Invio: $que", "Appuyer sur Entrée : $que", "Press Enter: $que")
    }

    /**
     * Para activar un elemento que equivale a Enter (un campo de texto, una lista desplegable): «Pulsar Enter: <lo
     * último escrito>», o [descripcion] del elemento si no se escribió nada.
     */
    fun resumenActivar(descripcion: String): String {
        val que = ultimasPalabras(ultimoEscrito).ifEmpty { descripcion.trim() }
        return idioma.t("Pulsar Enter: $que", "Premere Invio: $que", "Appuyer sur Entrée : $que", "Press Enter: $que")
    }

    /** Se activó un elemento que equivale a Enter: lo escrito ya se envió. */
    fun anotarActivado() {
        ultimoEscrito = ""
    }

    private fun texto(e: JsonObject): String = (e["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
}
