package com.fenixasistente.pc.mejora

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.herramientas.normalizarOrden
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Disparador (tras «Fénix,»), su «a ti mismo» opcional, los dos puntos opcionales (grupo 1) y el resto (grupo 2). */
private fun disparador(trig: String, aSiMismo: String = "") =
    Regex("^(?:$trig)(?=[ :]|$)(?: (?:$aSiMismo))?\\s*(:)?\\s*(.*)$".replace("(?: (?:))?", ""))
private val DISPARADOR = mapOf(
    Idioma.ES to disparador("mejorate|mejora te", "a ti mismo"),
    Idioma.IT to disparador("migliorati", "a te stesso"),
    Idioma.FR to disparador("ameliore toi|ajoute toi", "meme"),
    Idioma.EN to disparador("(?:upgrade|improve) yourself"),
)
/** Primera palabra que convierte lo que sigue al disparador en un pedido («mejórate y pon…», «para que…»). */
private val PALABRA_DE_PEDIDO = mapOf(
    Idioma.ES to setOf("para", "y", "con", "anade", "agrega", "pon", "haz", "quita", "cambia", "crea", "que"),
    Idioma.IT to setOf("per", "e", "con", "aggiungi", "metti", "fai", "togli", "cambia", "crea", "che"),
    Idioma.FR to setOf("pour", "et", "avec", "ajoute", "mets", "fais", "enleve", "change", "cree", "que", "qu"),
    Idioma.EN to setOf("to", "and", "with", "add", "put", "make", "remove", "change", "create", "so"),
)
/** Enlaces tras los que hace falta un pedido de verdad («mejórate y pon…» sí; «mejórate y descansa» no). */
private val Y = mapOf(Idioma.ES to "y", Idioma.IT to "e", Idioma.FR to "et", Idioma.EN to "and")
private val CON = mapOf(Idioma.ES to "con", Idioma.IT to "con", Idioma.FR to "avec", Idioma.EN to "with")
/** Verbos de pedido que pueden ir tras «y»/«con» (los de [PALABRA_DE_PEDIDO] sin los enlaces). */
private val VERBO_DE_PEDIDO = mapOf(
    Idioma.ES to setOf("anade", "agrega", "pon", "haz", "quita", "cambia", "crea", "que"),
    Idioma.IT to setOf("aggiungi", "metti", "fai", "togli", "cambia", "crea", "che"),
    Idioma.FR to setOf("ajoute", "mets", "fais", "enleve", "change", "cree", "que", "qu"),
    Idioma.EN to setOf("add", "put", "make", "remove", "change", "create", "so"),
)
/** Verbos con pronombre («ponte», «añádete»): solo valen seguidos de artículo («ponte un reloj», no «ponte bien»). */
private val VERBO_REFLEXIVO = mapOf(
    Idioma.ES to setOf("ponte", "anadete", "agregate", "hazte"),
    Idioma.IT to setOf("aggiungiti", "mettiti"),
    Idioma.FR to emptySet(),
    Idioma.EN to emptySet(),
)
private val ARTICULO = mapOf(
    Idioma.ES to setOf("un", "una", "unos", "unas", "el", "la", "los", "las"),
    Idioma.IT to setOf("un", "uno", "una", "il", "lo", "la", "l", "i", "gli", "le"),
    Idioma.FR to setOf("un", "une", "des", "le", "la", "l", "les"),
    Idioma.EN to setOf("a", "an", "the"),
)
/** Tras «con» solo artículo indeterminado: «con un botón» es un pedido, «con el tiempo» no. */
private val ARTICULO_INDETERMINADO = mapOf(
    Idioma.ES to setOf("un", "una", "unos", "unas"),
    Idioma.IT to setOf("un", "uno", "una"),
    Idioma.FR to setOf("un", "une", "des"),
    Idioma.EN to setOf("a", "an"),
)

/** ¿Es pedido lo que sigue a «y»/«con» en [palabras] (la primera es el enlace)? Otras primeras palabras: sí. */
private fun pedidoTrasEnlace(palabras: List<String>, idioma: Idioma): Boolean {
    val siguiente = palabras.getOrNull(1) ?: return false
    return when (palabras.first()) {
        Y.getValue(idioma) -> siguiente in VERBO_DE_PEDIDO.getValue(idioma) || siguiente in ARTICULO.getValue(idioma) ||
            (siguiente in VERBO_REFLEXIVO.getValue(idioma) && palabras.getOrNull(2) in ARTICULO.getValue(idioma))
        CON.getValue(idioma) -> siguiente in ARTICULO_INDETERMINADO.getValue(idioma)
        else -> true
    }
}

/** Con objeto: «añádete un reloj», «añade a tu interfaz un reloj». */
private val CON_OBJETO = mapOf(
    Idioma.ES to Regex("^(?:(?:anadete|agregate) (?:un|una|unos|unas|el|la|los|las|otro|otra|\\d+)|(?:anade|agrega|pon) (?:a|en) tu interfaz) .+$"),
    Idioma.IT to Regex("^(?:aggiungiti (?:un|uno|una|il|lo|la|i|gli|le|\\d+)|aggiungi alla tua interfaccia) .+$"),
    Idioma.FR to Regex("^ajoute a ton interface .+$"),
    Idioma.EN to Regex("^add to your interface .+$"),
)

private class TrasDisparador(val resto: String, val valido: Boolean)

/** null = no empieza por el disparador. Es pedido si lleva «:» justo detrás o el resto empieza por una palabra de pedido. */
private fun trasDisparador(orden: String, idioma: Idioma): TrasDisparador? {
    val s = simplificar(orden).replace(Regex("[^a-z0-9 :]"), " ").replace(Regex("\\s+"), " ").trim()
    val m = DISPARADOR.getValue(idioma).matchEntire(s) ?: return null
    val resto = m.groupValues[2].trim()
    val palabras = resto.split(' ')
    val valido = resto.isNotEmpty() && (m.groupValues[1].isNotEmpty() ||
        (palabras.first() in PALABRA_DE_PEDIDO.getValue(idioma) && pedidoTrasEnlace(palabras, idioma)))
    return TrasDisparador(resto, valido)
}

/** true si [pedido] no pide nada que valga: vacío, el disparador solo o con relleno («mejórate», «mejórate pronto»). */
private fun sinContenido(pedido: String): Boolean {
    val o = pedido.replaceFirst(LLAMADA, "").trim()
    if (normalizarOrden(o).isEmpty()) return true
    return Idioma.entries.any { i -> trasDisparador(o, i)?.valido == false }
}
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

/** El disparador tal como se dijo (con tildes y puntuación), y el «y» que lo enlaza con el pedido. */
private val DISPARADOR_DICHO = Regex(
    "^\\s*(?:mej[oó]rate|mejora[\\s-]+te|migliorati|am[eé]liore[\\s-]+toi|ajoute[\\s-]+toi|(?:upgrade|improve)\\s+yourself)(?!\\p{L})" +
        "(?:\\s+(?:a ti mismo|a te stesso|m[eê]me))?[\\s,:;.!-]*(?:(?:y|e|et|and)\\s+)?",
    RegexOption.IGNORE_CASE,
)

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
    val tras = trasDisparador(orden, idioma)
    return when {
        CON_OBJETO.getValue(idioma).matches(n) -> accion("mejorar", orden)
        tras != null && tras.resto.isEmpty() -> accion("mejorar")
        tras != null && tras.valido -> accion("mejorar", orden)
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
        "mejorar" -> if (mejorador.trabajando) ResultadoHerramienta.Ok(mejorador.yaTrabajando())
            else args.texto("pedido")?.takeUnless(::sinContenido)?.let(::confirmarMejora)
            ?: ResultadoHerramienta.Ok(idioma.t("¿Qué quieres que mejore?", "Cosa vuoi che migliori?",
                "Qu'est-ce que tu veux que j'améliore ?", "What do you want me to improve?"))
        "deshacer" -> confirmarDeshacer()
        "parar" -> ResultadoHerramienta.Ok(mejorador.parar())
        else -> ResultadoHerramienta.Error(idioma.t("Puedo mejorarme, deshacer la última mejora o parar la que está en curso.",
            "Posso migliorarmi, annullare l'ultimo miglioramento o fermare quello in corso.",
            "Je peux m'améliorer, annuler la dernière amélioration ou arrêter celle en cours.",
            "I can improve myself, undo the last upgrade or stop the one in progress."))
    }

    // Programar o quitar una mejora cambia a Fénix: siempre con el «sí» (ver [AccionPendiente.sinPreguntar]).
    private fun confirmarMejora(pedido: String): ResultadoHerramienta {
        // Al repetirlo sobra «mejórate: »; a Claude le llegan las palabras enteras.
        val dicho = pedido.replaceFirst(LLAMADA, "").replaceFirst(DISPARADOR_DICHO, "").trim().trimEnd('.', '!', '…', ' ')
        return ResultadoHerramienta.Confirmar(AccionPendiente(
            resumen = idioma.t("Mejora", "Miglioramento", "Amélioration", "Upgrade") + ": $dicho",
            lectura = idioma.t("Entendí que quieres que me mejore así: $dicho. ¿La hago?",
                "Ho capito che vuoi che mi migliori così: $dicho. Lo faccio?",
                "J'ai compris que tu veux que je m'améliore comme ça : $dicho. Je le fais ?",
                "I understood you want me to improve like this: $dicho. Shall I do it?"),
        ) { mejorador.empezar(pedido) })
    }

    private fun confirmarDeshacer(): ResultadoHerramienta {
        val pregunta = idioma.t("¿Deshago la última mejora?", "Annullo l'ultimo miglioramento?",
            "J'annule la dernière amélioration ?", "Shall I undo the last upgrade?")
        return ResultadoHerramienta.Confirmar(AccionPendiente(resumen = pregunta, lectura = pregunta) {
            mejorador.deshacer()
                ?: idioma.t("Deshaciendo la última mejora.", "Annullo l'ultimo miglioramento.", "J'annule la dernière amélioration.", "Undoing the last upgrade.")
        })
    }
}
