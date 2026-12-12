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
private val POR_FAVOR = mapOf(Idioma.ES to " por favor", Idioma.IT to " per favore", Idioma.FR to " s il te plait", Idioma.EN to " please")

private val ATAJO_PANTALLA = porIdioma(::atajoPantalla)

/** Preguntas claras sobre la pantalla; la pregunta va tal cual al modelo. Lo demás lo decide el modelo. */
fun atajoPantalla(texto: String, idioma: Idioma = Idioma.ES): JsonObject? {
    val s = simplificar(texto).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(POR_FAVOR.getValue(idioma))
    val regla = if (idioma == Idioma.ES) PREGUNTA_PANTALLA else PREGUNTA_PANTALLA_POR.getValue(idioma)
    return if (regla.matches(s)) JsonObject(mapOf("pregunta" to JsonPrimitive(texto.trim()))) else null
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
        "(leer un texto, explicar un error, decir qué es algo)."
    override val parametros = mapOf("pregunta" to "lo que el usuario quiere saber de su pantalla")
    override val opcionales = setOf("pregunta")
    override val ejemplos = listOf(
        "¿Qué dice esto?" to """{"pregunta": "¿Qué dice esto?"}""",
        "Tradúceme lo que hay en la pantalla" to """{"pregunta": "Tradúceme lo que hay en la pantalla"}""",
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
            ResultadoHerramienta.Ok(ver(pregunta, chica).ifBlank { idioma.t("Miré la pantalla, pero no supe qué decir. Pregúntame de otra forma.", "Ho guardato lo schermo, ma non ho saputo cosa dire. Chiedimelo in un altro modo.", "J'ai regardé l'écran, mais je n'ai pas su quoi dire. Demande-moi autrement.", "I looked at the screen, but I didn't know what to say. Ask me another way.") })
        } catch (_: SinVision) {
            ResultadoHerramienta.Error(mensajeSinVision(idioma.valor))
        } catch (e: MotorNoDisponible) {
            ResultadoHerramienta.Error(e.message ?: idioma.t("El modelo no está listo.", "Il modello non è pronto.", "Le modèle n'est pas prêt.", "The model isn't ready."))
        }
    }
}
