package com.fenixasistente.pc.mejora

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.herramientas.normalizarOrden
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val MEJORAR = mapOf(
    Idioma.ES to Regex("^(?:mejorate|mejora te|actualizate)(?: .+)?$|^(?:anadete|agregate|ponte (?:un|una|unos|unas|el|la)|(?:anade|agrega|pon) (?:a|en) tu interfaz) .+$"),
    Idioma.IT to Regex("^(?:migliorati|aggiungiti|aggiungi alla tua interfaccia)(?: .+)?$"),
    Idioma.FR to Regex("^(?:ameliore toi(?: meme)?|ajoute toi|ajoute a ton interface)(?: .+)?$"),
    Idioma.EN to Regex("^(?:upgrade|improve) yourself(?: .+)?$|^add to your interface .+$"),
)
private val DESHACER = mapOf(
    Idioma.ES to Regex("^(?:deshaz|deshacer|quita|revierte|anula) la ultima mejora(?: por favor)?$"),
    Idioma.IT to Regex("^annulla l ultimo miglioramento(?: per favore)?$"),
    Idioma.FR to Regex("^annule la derniere amelioration(?: s il te plait)?$"),
    Idioma.EN to Regex("^undo (?:the )?last upgrade(?: please)?$"),
)
private val PARAR = mapOf(
    Idioma.ES to Regex("^(?:para|deten|cancela) la mejora(?: por favor)?$"),
    Idioma.IT to Regex("^(?:ferma|annulla) il miglioramento(?: per favore)?$"),
    Idioma.FR to Regex("^(?:arrete|annule) l amelioration(?: s il te plait)?$"),
    Idioma.EN to Regex("^(?:stop|cancel) the upgrade(?: please)?$"),
)

/** El nombre de Fénix, tal como lo suele oír Whisper («Fénix», «Phoenix», «Félix», «Feliz»…), con su coma o dos puntos. */
private val LLAMADA = Regex("^\\s*(?:f[eé]nix|phoenix|f[eé]lix|feliz)(?=[\\s,:;.!]|$)[\\s,:;.!]*", RegexOption.IGNORE_CASE)

private fun accion(a: String, pedido: String? = null) =
    JsonObject(buildMap {
        put("accion", JsonPrimitive(a))
        if (pedido != null) put("pedido", JsonPrimitive(pedido))
    })

/**
 * «Fénix, mejórate: pon luces» → `{"accion":"mejorar","pedido":"mejórate: pon luces"}` (las palabras de Juan, sin el nombre delante);
 * «deshaz la última mejora» → `{"accion":"deshacer"}`; «para la mejora» → `{"accion":"parar"}`. Preguntas y otras frases → null.
 */
fun atajoMejora(t: String, idioma: Idioma = Idioma.ES): JsonObject? {
    if ('?' in t) return null
    val orden = t.replaceFirst(LLAMADA, "").trim()
    val n = normalizarOrden(orden)
    return when {
        MEJORAR.getValue(idioma).matches(n) -> accion("mejorar", orden)
        DESHACER.getValue(idioma).matches(n) -> accion("deshacer")
        PARAR.getValue(idioma).matches(n) -> accion("parar")
        else -> null
    }
}

private val ATAJO_MEJORA = porIdioma(::atajoMejora)

/** «Mejórate: …» (programar una mejora de Fénix con Claude Code), «deshaz la última mejora» y «para la mejora». */
class HerramientaMejora(
    private val mejorador: Mejorador,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "mejorarse"
    override val descripcion = "Fénix se mejora a sí mismo: cuando el usuario pida cambiar o añadirle algo a Fénix (un botón, un reloj, una función), " +
        "accion \"mejorar\" con en \"pedido\" lo que quiere; \"deshacer\" quita la última mejora y \"parar\" cancela la que está en curso."
    override val parametros = mapOf("accion" to "mejorar, deshacer o parar", "pedido" to "qué mejora hacer")
    override val opcionales = setOf("pedido")
    override val ejemplos = listOf(
        "¿Puedes agregarte un reloj?" to """{"accion": "mejorar", "pedido": "agrégate un reloj"}""",
        "Quiero que tengas un botón para apagar el PC" to """{"accion": "mejorar", "pedido": "ten un botón para apagar el PC"}""",
        "Can you add a clock to yourself?" to """{"accion": "mejorar", "pedido": "add a clock to yourself"}""",
        "Deshaz la última mejora" to """{"accion": "deshacer"}""",
    )

    override fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? =
        coincidir(texto, idiomas, ATAJO_MEJORA)?.let { (args, i) -> Atajo(args, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta = when (args.texto("accion")?.trim()?.lowercase()) {
        "mejorar" -> args.texto("pedido")?.let { ResultadoHerramienta.Ok(mejorador.empezar(it)) }
            ?: ResultadoHerramienta.Error(idioma.t("Dime qué quieres que mejore.", "Dimmi cosa vuoi che migliori.",
                "Dis-moi ce que tu veux que j'améliore.", "Tell me what you want me to improve."))
        "deshacer" -> ResultadoHerramienta.Ok(mejorador.deshacer()
            ?: idioma.t("Deshaciendo la última mejora.", "Annullo l'ultimo miglioramento.", "J'annule la dernière amélioration.", "Undoing the last upgrade."))
        "parar" -> ResultadoHerramienta.Ok(mejorador.parar())
        else -> ResultadoHerramienta.Error(idioma.t("Puedo mejorarme, deshacer la última mejora o parar la que está en curso.",
            "Posso migliorarmi, annullare l'ultimo miglioramento o fermare quello in corso.",
            "Je peux m'améliorer, annuler la dernière amélioration ou arrêter celle en cours.",
            "I can improve myself, undo the last upgrade or stop the one in progress."))
    }
}
