package com.fenixasistente.pc.escritorio

import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.agente.ContenidoMcp
import com.fenixasistente.pc.agente.HerramientaMcp
import com.fenixasistente.pc.agente.RespuestaMcp
import com.fenixasistente.pc.agente.puedePulsarEnter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicReference

private val SIN_ARGUMENTOS = buildJsonObject {
    put("type", "object")
    putJsonObject("properties") {}
    put("additionalProperties", false)
}

private val CON_NUMERO = buildJsonObject {
    put("type", "object")
    putJsonObject("properties") {
        putJsonObject("n") {
            put("type", "integer")
            put("description", "El número del elemento en la última lectura de leer_pantalla.")
        }
    }
    putJsonArray("required") { add(JsonPrimitive("n")) }
    put("additionalProperties", false)
}

/** Roles cuya acción de accesibilidad («activate») en GTK equivale a pulsar Enter. */
private val ROLES_ENTER = setOf("text", "entry", "password text", "combo box", "spin button", "terminal")

private fun activaComoEnter(e: Elemento) = e.rol in ROLES_ENTER || "editable" in e.estados

/**
 * Las herramientas para leer la pantalla como texto (van como `extra` del agente del escritorio):
 * `leer_pantalla`, `pulsar_elemento(n)` y `enfocar_elemento(n)`.
 *
 * `pulsar_elemento` usa la acción de accesibilidad del elemento. En un botón es como un clic (lo delicado lo cubre
 * `pedir_permiso`), pero en un campo de texto, una lista desplegable o algo editable la acción de GTK es «activate»,
 * que equivale a Enter: ahí pasa por la regla de Enter de la tarea ([puedePulsarEnter]).
 */
fun herramientasLectura(arbol: ArbolAccesible, idioma: IdiomaActual): List<HerramientaMcp> {
    val ultimaRef = AtomicReference<List<Elemento>>(emptyList())

    fun texto(t: String, error: Boolean = false) = RespuestaMcp(listOf(ContenidoMcp.Texto(t)), error)
    fun leerOtraVez() = texto(
        idioma.t(
            "Ese número no está en la última lectura o el elemento ya no existe. Lee la pantalla otra vez.",
            "Quel numero non è nell'ultima lettura o l'elemento non esiste più. Rileggi lo schermo.",
            "Ce numéro n'est pas dans la dernière lecture ou l'élément n'existe plus. Relis l'écran.",
            "That number isn't in the last reading or the element no longer exists. Read the screen again.",
        ),
        error = true,
    )
    fun describir(n: Int) = ultimaRef.get().firstOrNull { it.n == n }?.let { e ->
        "[${e.n}] ${e.rol}" + (e.nombre.replace(Regex("\\s+"), " ").trim().take(80).takeIf { it.isNotEmpty() }?.let { " «$it»" } ?: "")
    } ?: "[$n]"
    fun numero(a: JsonObject): Int? = (a["n"] as? JsonPrimitive)?.doubleOrNull?.toInt()

    val leer = HerramientaMcp(
        "leer_pantalla",
        "Lee la pantalla como texto (árbol de accesibilidad de GNOME): ventanas, botones, campos, textos y estados, " +
            "cada uno con un número; la ventana activa primero. Gasta mucho menos que una captura: úsala primero.",
        SIN_ARGUMENTOS,
    ) { _ ->
        val e = try {
            arbol.leer()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            null
        }
        if (e.isNullOrEmpty()) {
            ultimaRef.set(emptyList())
            return@HerramientaMcp texto(
                idioma.t(
                    "No puedo leer la pantalla como texto; usa la captura.",
                    "Non riesco a leggere lo schermo come testo; usa la cattura.",
                    "Je ne peux pas lire l'écran comme texte ; utilise la capture.",
                    "I can't read the screen as text; use the screenshot.",
                ),
                error = true,
            )
        }
        ultimaRef.set(e)
        val cortada = if (arbol.ultimaCortada) "\n" + idioma.t(
            "(Lectura cortada para no tardar: puede faltar parte de la pantalla; usa la captura si no ves lo que buscas.)",
            "(Lettura interrotta per non metterci troppo: può mancare parte dello schermo; usa la cattura se non vedi ciò che cerchi.)",
            "(Lecture coupée pour ne pas tarder : une partie de l'écran peut manquer ; utilise la capture si tu ne vois pas ce que tu cherches.)",
            "(Reading cut short to save time: part of the screen may be missing; use the screenshot if you don't see what you need.)",
        ) else ""
        texto(textoDeArbol(e) + cortada)
    }

    val pulsar = HerramientaMcp(
        "pulsar_elemento",
        "Pulsa un elemento por su número (su acción principal: botón, enlace, casilla, pestaña, menú), sin coordenadas.",
        CON_NUMERO,
    ) { a ->
        val n = numero(a) ?: return@HerramientaMcp leerOtraVez()
        val elemento = ultimaRef.get().firstOrNull { it.n == n }
        if (elemento != null && activaComoEnter(elemento) && !puedePulsarEnter(describir(n)))
            return@HerramientaMcp texto("Error: the user did not allow pressing Enter. Stop now.", error = true)
        if (!arbol.pulsar(n)) return@HerramientaMcp leerOtraVez()
        texto(
            idioma.t(
                "Pulsé ${describir(n)}. Lee la pantalla otra vez para ver qué cambió.",
                "Ho premuto ${describir(n)}. Rileggi lo schermo per vedere cosa è cambiato.",
                "J'ai appuyé sur ${describir(n)}. Relis l'écran pour voir ce qui a changé.",
                "Pressed ${describir(n)}. Read the screen again to see what changed.",
            ),
        )
    }

    val enfocar = HerramientaMcp(
        "enfocar_elemento",
        "Pone el foco del teclado en un elemento por su número (p. ej. un campo antes de usar escribir).",
        CON_NUMERO,
    ) { a ->
        val n = numero(a) ?: return@HerramientaMcp leerOtraVez()
        if (!arbol.enfocar(n)) return@HerramientaMcp leerOtraVez()
        texto(
            idioma.t(
                "El foco está en ${describir(n)}.",
                "Il focus è su ${describir(n)}.",
                "Le focus est sur ${describir(n)}.",
                "Focus is on ${describir(n)}.",
            ),
        )
    }

    return listOf(leer, pulsar, enfocar)
}
