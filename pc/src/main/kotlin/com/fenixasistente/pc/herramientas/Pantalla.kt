package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.elegir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.app.llm.MotorNoDisponible
import com.fenixasistente.pc.motor.SinVision
import com.fenixasistente.pc.pantalla.Captura
import com.fenixasistente.pc.pantalla.ModoPantalla
import com.fenixasistente.pc.pantalla.ResultadoCaptura
import com.fenixasistente.pc.pantalla.achicar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val PREGUNTA_PANTALLA = Regex(
    "^(que (dice|pone) (esto|aqui|ahi|eso)|que (dice|hay en|ves en) (mi|la) pantalla|que (ves|es esto|es eso)" +
        "|(lee|leeme|mira|revisa) (mi|la) pantalla|explicame (esto|eso|este error|lo que hay en (mi|la) pantalla))$",
)

/** Las mismas preguntas en los otros idiomas (texto ya simplificado: «what's» → «what s», «c'è» → «c e»). */
private val PREGUNTA_PANTALLA_POR = mapOf(
    Idioma.EN to Regex(
        "^(what does (this|that|it) say|what (is|s) (this|that)|what (is|s) on (my|the) screen|what do you see( on (my|the) screen)?" +
            "|(read|look at|check) (my|the) screen|explain (this|that|this error|what s on (my|the) screen))$",
    ),
    Idioma.FR to Regex(
        "^(qu est ce que (ca|cela) dit|qu est ce que c est|que dit (ceci|l ecran)|qu est ce qu il y a sur (mon|l) ecran" +
            "|qu est ce que tu vois|(lis|regarde) (mon|l) ecran|explique moi (ca|ceci|cette erreur|ce qu il y a sur (mon|l) ecran))$",
    ),
    Idioma.IT to Regex(
        "^(cosa dice (questo|qui)|che cosa dice (questo|qui)|(che )?cos e (questo|quello)|cosa c e sul(lo)? (mio )?schermo|cosa vedi" +
            "|(leggi|guarda) (lo|il mio) schermo|spiegami (questo|quest errore|questo errore|cosa c e sul(lo)? (mio )?schermo))$",
    ),
)
/**
 * Frases más sueltas («Mírame pantalla», «¿Qué opinas de este video?», «mira esto»): nombran la pantalla, o algo que se
 * ve en ella («este video», «esta página»), con un verbo de mirar/leer/explicar/opinar. Las órdenes para controlar
 * la pantalla (brillo, abrir, bloquear, captura, fondo…) quedan fuera: esas no son para mirarla.
 */
private class ReglasSueltas(val pantalla: Regex, val excluir: Regex, val verbo: Regex, val cosa: Regex, val esto: Regex) {
    fun coincide(s: String) = !excluir.containsMatchIn(s) &&
        (esto.matches(s) || ((pantalla.containsMatchIn(s) || cosa.containsMatchIn(s)) && verbo.containsMatchIn(s)))
}

private val SUELTAS = mapOf(
    Idioma.ES to ReglasSueltas(
        Regex("\\bpantalla\\b"),
        Regex("\\b(abre|abrir|cierra|brillo|apag\\w*|enciende|prende|bloque\\w*|grab\\w*|comparte|compartir|captura|pantallazo" +
            "|fondo|protector|resolucion|ajustes|configuracion|completa|pon|ponme|sube|subele|baja|bajale)\\b"),
        Regex("\\b(mira\\w*|ve|ver|ves|veme|puedes|lee|leeme|lees|revisa\\w*|explica\\w*|resum\\w*|traduc\\w*|opinas|piensas" +
            "|dime|ayuda\\w*|resuelv\\w*|corrig\\w*|analiza\\w*|trata|dice|hay|que)\\b"),
        Regex("\\b(este|esta|ese|esa|estos|estas) (videos?|imagen|foto|pagina|web|error|codigo|texto|documento|correo|mensaje" +
            "|ejercicios?|problema|grafico|tabla|pdf|articulo|archivo|meme|juego|partida|jugada)\\b"),
        Regex("^(mira|mirame|ve|veme|lee|leeme|revisa|revisame|checa) (esto|eso|aqui|ahi)$"),
    ),
    Idioma.EN to ReglasSueltas(
        Regex("\\bscreen\\b"),
        Regex("\\b(brightness|turn|lock|record|share|screenshot|wallpaper|saver|resolution|settings|fullscreen|full|open|close" +
            "|play|put)\\b"),
        Regex("\\b(look|see|read|check|explain|summari[sz]e|translate|think|tell|help|solve|fix|analy[sz]e|what|whats)\\b"),
        Regex("\\b(this|that) (videos?|image|picture|photo|page|website|error|code|text|document|email|message|exercise|problem" +
            "|chart|table|pdf|article|file|meme|game|move)\\b"),
        Regex("^(look at|read|check|see) (this|that)$"),
    ),
    Idioma.FR to ReglasSueltas(
        Regex("\\becran\\b"),
        Regex("\\b(luminosite|eteins|allume|verrouille|enregistre|partage|capture|fond|ouvre|ferme|plein|parametres|mets)\\b"),
        Regex("\\b(regarde\\w*|vois|voir|lis|lire|explique\\w*|resume\\w*|tradui\\w*|penses|dis|aide\\w*|resous|corrige" +
            "|analyse|que|qu|quoi)\\b"),
        Regex("\\b(cette|ce|cet) (videos?|image|photo|page|site|erreur|code|texte|document|mail|email|message|exercice|probleme" +
            "|graphique|tableau|pdf|article|fichier|jeu|partie)\\b"),
        Regex("^(regarde|lis|vois) (ca|ceci|cela)$"),
    ),
    Idioma.IT to ReglasSueltas(
        Regex("\\bschermo\\b"),
        Regex("\\b(luminosita|spegni|accendi|blocca|registra|condividi|screenshot|sfondo|apri|chiudi|intero|impostazioni|metti)\\b"),
        Regex("\\b(guarda\\w*|vedi|vedere|leggi\\w*|spiega\\w*|riassum\\w*|tradu\\w*|pensi|dimmi|aiuta\\w*|risolv\\w*" +
            "|correggi|analizza|cosa|che)\\b"),
        Regex("\\b(questo|questa|quest|quel|quella) (video|immagine|foto|pagina|sito|errore|codice|testo|documento|email|messaggio" +
            "|esercizio|problema|grafico|tabella|pdf|articolo|file|gioco|partita)\\b"),
        Regex("^(guarda|guardami|leggi) (questo|qui|qua)$"),
    ),
)

private val POR_FAVOR = mapOf(Idioma.ES to " por favor", Idioma.IT to " per favore", Idioma.FR to " s il te plait", Idioma.EN to " please")

private val ATAJO_PANTALLA = porIdioma(::atajoPantalla)

/** Preguntas claras sobre la pantalla; la pregunta va tal cual al modelo. Lo demás lo decide el modelo. */
fun atajoPantalla(texto: String, idioma: Idioma = Idioma.ES): JsonObject? {
    val s = simplificar(texto).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(POR_FAVOR.getValue(idioma))
    val regla = if (idioma == Idioma.ES) PREGUNTA_PANTALLA else PREGUNTA_PANTALLA_POR.getValue(idioma)
    return if (regla.matches(s) || SUELTAS.getValue(idioma).coincide(s)) JsonObject(mapOf("pregunta" to JsonPrimitive(texto.trim()))) else null
}

const val MENSAJE_PANTALLA_NEGADA = "GNOME no me dejó ver la pantalla. Si alguna vez le dijiste que no, GNOME lo recuerda: " +
    "para que vuelva a preguntar, corre en una terminal fish ~/f-nix/pc/permitir-pantalla.fish y pídemelo otra vez."
const val MENSAJE_SIN_VISION = "Para ver tu pantalla me falta una pieza (853 MB). Bájala desde el globo."

fun mensajePantallaNegada(idioma: Idioma) = idioma.elegir(
    MENSAJE_PANTALLA_NEGADA,
    "GNOME non mi ha lasciato vedere lo schermo. Se una volta gli hai detto di no, GNOME se lo ricorda: " +
        "perché te lo richieda, in un terminale esegui fish ~/f-nix/pc/permitir-pantalla.fish e chiedimelo di nuovo.",
    "GNOME ne m'a pas laissé voir l'écran. Si tu lui as déjà dit non, GNOME s'en souvient : " +
        "pour qu'il redemande, lance dans un terminal fish ~/f-nix/pc/permitir-pantalla.fish et redemande-moi.",
    "GNOME didn't let me see the screen. If you ever told it no, GNOME remembers: " +
        "to make it ask again, run fish ~/f-nix/pc/permitir-pantalla.fish in a terminal and ask me again.",
)

fun mensajeSinVision(idioma: Idioma) = idioma.elegir(
    MENSAJE_SIN_VISION,
    "Per vedere il tuo schermo mi manca un pezzo (853 MB). Scaricalo dal globo.",
    "Pour voir ton écran, il me manque une pièce (853 Mo). Télécharge-la depuis la bulle.",
    "To see your screen I'm missing a piece (853 MB). Download it from the bubble.",
)

/**
 * «¿Qué dice esto?»: esconde a Fénix, toma la foto de la pantalla, la achica y se la muestra al modelo con la pregunta.
 * La foto no se guarda ni sale del PC.
 */
class HerramientaPantalla(
    private val captura: Captura,
    private val ver: suspend (String, ByteArray) -> String,
    private val esconder: suspend (suspend () -> ResultadoCaptura) -> ResultadoCaptura,
    /** Con el modo pantalla activo, cualquier frase (que no sea orden clara de otra herramienta) mira de nuevo. */
    private val modo: ModoPantalla? = null,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "ver_pantalla"
    override val descripcion = "Mira lo que hay ahora en la pantalla del computador y responde una pregunta sobre eso " +
        "(leer un texto, explicar un error, decir qué es algo, opinar de un video o una página que el usuario tiene abierta). " +
        "Sí puedes ver la pantalla con esta herramienta: nunca digas que no puedes."
    override val parametros = mapOf("pregunta" to "lo que el usuario quiere saber de su pantalla")
    override val opcionales = setOf("pregunta")
    override val ejemplos = listOf(
        "¿Qué dice esto?" to """{"pregunta": "¿Qué dice esto?"}""",
        "Tradúceme lo que hay en la pantalla" to """{"pregunta": "Tradúceme lo que hay en la pantalla"}""",
        "¿Qué opinas de este video?" to """{"pregunta": "¿Qué opinas de este video?"}""",
    )
    // Esta herramienta va última en la lista: los atajos de las demás («pon música») se revisan antes.
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    // Con el modo activo, la frase va en el idioma que ya se habla: se marcan todos para no cambiarlo.
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_PANTALLA)?.let { (v, i) -> Atajo(v, i) }
            ?: texto.trim().takeIf { it.isNotEmpty() && modo?.activo?.value == true }
                ?.let { Atajo(JsonObject(mapOf("pregunta" to JsonPrimitive(it))), idiomas) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pregunta = args.texto("pregunta")?.trim()?.ifEmpty { null } ?: idioma.t("¿Qué hay en mi pantalla?", "Cosa c'è sul mio schermo?", "Qu'y a-t-il sur mon écran ?", "What's on my screen?")
        val resultado = mirar(pregunta)
        // Si salió bien, las siguientes frases vuelven a mirar; si falló, no repetir el mismo error en cada mensaje.
        if (resultado is ResultadoHerramienta.Ok) modo?.activar() else modo?.apagar()
        return resultado
    }

    private suspend fun mirar(pregunta: String): ResultadoHerramienta {
        val png = when (val r = esconder { captura.capturar() }) {
            is ResultadoCaptura.Ok -> r.png
            ResultadoCaptura.Negada -> return ResultadoHerramienta.Error(mensajePantallaNegada(idioma.valor))
            is ResultadoCaptura.Fallo -> return ResultadoHerramienta.Error(idioma.t("No pude tomar la foto de la pantalla: ${r.mensaje}.", "Non sono riuscito a fotografare lo schermo: ${r.mensaje}.", "Je n'ai pas pu prendre la photo de l'écran : ${r.mensaje}.", "I couldn't take the screenshot: ${r.mensaje}."))
        }
        return try {
            val chica = withContext(Dispatchers.Default) { achicar(png) }
            val visto = ver(pregunta, chica)
            // Lo que se ve en pantalla lo escribió otro (una página, un correo): se dice tal cual, pero marca la conversación.
            if (visto.isNotBlank()) ResultadoHerramienta.Ok(visto, ajeno = true)
            else ResultadoHerramienta.Ok(idioma.t("Miré la pantalla, pero no supe qué decir. Pregúntame de otra forma.", "Ho guardato lo schermo, ma non ho saputo cosa dire. Chiedimelo in un altro modo.", "J'ai regardé l'écran, mais je n'ai pas su quoi dire. Demande-moi autrement.", "I looked at the screen, but I didn't know what to say. Ask me another way."))
        } catch (_: SinVision) {
            ResultadoHerramienta.Error(mensajeSinVision(idioma.valor))
        } catch (e: MotorNoDisponible) {
            ResultadoHerramienta.Error(e.message ?: idioma.t("El modelo no está listo.", "Il modello non è pronto.", "Le modèle n'est pas prêt.", "The model isn't ready."))
        }
    }
}
