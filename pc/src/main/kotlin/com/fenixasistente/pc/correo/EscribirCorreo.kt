package com.fenixasistente.pc.correo

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.elegir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

private val DIRECCION = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")

/** Cuerpos más largos que esto no se leen en voz alta: se ven en el globo. */
private const val CUERPO_EN_VOZ = 200

/** Palabras que no ayudan a encontrar a alguien en lo que Fénix recuerda («mi jefe» → «jefe»). */
private val RELLENO = setOf(
    "mi", "mis", "el", "la", "los", "las", "de", "del", "a", "al", "my", "the", "to", "of",
    "mon", "ma", "mes", "le", "les", "du", "il", "lo", "gli", "di", "mio", "mia", "miei", "mie",
)

/**
 * «Escríbele a mi jefe que hoy no puedo ir»: el modelo redacta asunto y cuerpo; Fénix busca la dirección, muestra el
 * correo en el globo, lo lee y solo lo envía después del «sí» (como en la etapa 7 del diseño).
 */
class HerramientaEscribirCorreo(
    private val llavero: Llavero,
    private val cartero: Cartero,
    /** Lo que Fénix recuerda del usuario (de ahí sale «el correo de mi jefe es …»). */
    private val recuerdos: suspend () -> List<String>,
    private val idioma: IdiomaActual = IdiomaActual(),
    /**
     * Pide al modelo un correo a partir de una idea («hola, ¿cómo estás?»): devuelve «Asunto: …», línea vacía y texto.
     * Si falta o falla, la idea va tal cual.
     */
    private val redactar: (suspend (idea: String, idioma: Idioma) -> String)? = null,
) : Herramienta {
    override val nombre = "escribir_correo"
    override val descripcion = "Escribe un correo desde el Gmail del usuario y lo deja listo para que él diga si se envía. " +
        "Redacta tú el asunto y el cuerpo completos, cortos y amables, en el idioma de la conversación, a partir de lo que pidió."
    override val parametros = mapOf(
        "para" to "dirección de correo del destinatario; si el usuario nombró a alguien («mi jefe»), pon ese nombre tal cual; " +
            "si es para él mismo, pon «yo»",
        "asunto" to "asunto del correo",
        "cuerpo" to "texto completo del correo, con saludo y despedida",
    )
    override val opcionales = setOf("asunto")
    override val necesitaInternet = true
    override val ejemplos = listOf(
        "escríbele a mi jefe que hoy no puedo ir porque estoy enfermo" to
            """{"para": "mi jefe", "asunto": "No podré ir hoy", "cuerpo": "Hola,\n\nHoy amanecí enfermo y no podré ir a trabajar. Les aviso cómo sigo.\n\nGracias."}""",
        "send an email to ana@mail.com saying I'll be late" to
            """{"para": "ana@mail.com", "asunto": "Running late", "cuerpo": "Hi Ana,\n\nI'll be a little late today.\n\nThanks."}""",
    )

    // «Mándame un correo diciendo hola»: sin pasar por la decisión del modelo.
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_CORREO)?.let { (args, en) -> Atajo(args, en) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val i = idioma.valor
        val pedido = args.texto("para") ?: return error(i.elegir("¿A quién se lo mando?", "A chi la mando?",
            "À qui je l'envoie ?", "Who should I send it to?"))
        val idea = args.texto("idea")
        if (args.texto("cuerpo") == null && idea == null) return error(i.elegir("¿Qué le digo en el correo?",
            "Cosa scrivo nell'email?", "Qu'est-ce que je mets dans l'e-mail ?", "What should the email say?"))

        // Se revisa antes de pedir el «sí»: no tiene gracia confirmar un correo que luego no se puede enviar.
        val correo = llavero.leer(GMAIL_CUENTA)
        val clave = llavero.leer(GMAIL_CLAVE)
        if (correo == null || clave == null) return error(i.elegir(
            "Todavía no tengo acceso a tu Gmail. En una terminal corre: fish ~/f-nix/pc/configurar-gmail.fish",
            "Non ho ancora accesso al tuo Gmail. In un terminale esegui: fish ~/f-nix/pc/configurar-gmail.fish",
            "Je n'ai pas encore accès à ton Gmail. Dans un terminal, lance : fish ~/f-nix/pc/configurar-gmail.fish",
            "I don't have access to your Gmail yet. In a terminal run: fish ~/f-nix/pc/configurar-gmail.fish"))

        val datos = recuerdos()
        val para = when {
            esParaMi(pedido) -> correo
            '@' !in pedido -> buscarDireccion(pedido, datos) ?: return error(sinDireccion(pedido, i))
            DIRECCION.matchEntire(pedido) != null -> pedido
            else -> return error(i.elegir("«$pedido» no parece una dirección de correo.",
                "«$pedido» non sembra un indirizzo email.", "« $pedido » ne ressemble pas à une adresse e-mail.",
                "\"$pedido\" doesn't look like an email address."))
        }
        val (asunto, cuerpo) = args.texto("cuerpo")?.let { c -> (args.texto("asunto") ?: c.lineSequence().first().take(60)) to c }
            ?: redaccion(idea!!, i)
        val borrador = Borrador(para, asunto, cuerpo)
        val nueva = !para.equals(correo, ignoreCase = true) && datos.none { it.contains(para, ignoreCase = true) }
        return ResultadoHerramienta.Confirmar(AccionPendiente(tarjeta(borrador, nueva, i), lectura(borrador, i)) {
            try {
                withContext(Dispatchers.IO) { cartero.enviar(Cuenta(correo, clave), borrador) }
                i.elegir("Enviado.", "Inviata.", "Envoyé.", "Sent.")
            } catch (_: ClaveRechazada) {
                i.elegir("Gmail no aceptó la contraseña de aplicación. Crea una nueva y vuelve a correr configurar-gmail.fish.",
                    "Gmail non ha accettato la password per le app. Creane una nuova e riesegui configurar-gmail.fish.",
                    "Gmail n'a pas accepté le mot de passe d'application. Crées-en un nouveau et relance configurar-gmail.fish.",
                    "Gmail didn't accept the app password. Make a new one and run configurar-gmail.fish again.")
            } catch (e: Exception) {
                val motivo = e.message?.take(120)?.let { ": $it" }.orEmpty()
                i.elegir("No pude enviarlo$motivo", "Non sono riuscito a inviarla$motivo",
                    "Je n'ai pas pu l'envoyer$motivo", "I couldn't send it$motivo")
            }
        })
    }

    private fun error(m: String) = ResultadoHerramienta.Error(m)

    /** El modelo redacta asunto y texto; si no puede, va la idea tal cual (con mayúscula). */
    private suspend fun redaccion(idea: String, i: Idioma): Pair<String, String> {
        val hecha = redactar?.let { r -> runCatching { partirRedaccion(r(idea, i)) }.getOrNull() }
        if (hecha != null) return hecha
        val texto = idea.replaceFirstChar { it.uppercase() }
        return texto.lineSequence().first().take(60) to texto
    }
}

/**
 * La única dirección que aparece en los recuerdos que nombran a [quien] («jefe» → «El correo de mi jefe es …»).
 * Si no hay ninguna, o hay varias, null: Fénix no adivina a quién le escribe.
 */
internal fun buscarDireccion(quien: String, recuerdos: List<String>): String? {
    val claves = palabras(quien) - RELLENO
    if (claves.isEmpty()) return null
    val halladas = recuerdos.filter { palabras(it).containsAll(claves) }
        .flatMap { r -> DIRECCION.findAll(r).map { it.value } }
        .distinctBy { it.lowercase() }
    return halladas.singleOrNull()
}

private fun palabras(t: String) = simplificar(t).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()

/** «mi jefe» → «tu jefe», para responderle a Juan. */
private fun aTu(quien: String, i: Idioma): String {
    val p = quien.trim().split(Regex("\\s+"))
    val cambio = when (p.first().lowercase()) {
        "mi" -> "tu"; "mis" -> "tus"; "my" -> "your"; "mon" -> "ton"; "ma" -> "ta"; "mes" -> "tes"
        else -> null
    } ?: return quien.trim()
    return (listOf(cambio) + p.drop(1)).joinToString(" ")
}

private fun sinDireccion(quien: String, i: Idioma): String {
    val q = aTu(quien, i)
    return i.elegir(
        "No sé el correo de $q. Dime «recuerda que el correo de $q es …» y lo intento de nuevo.",
        "Non conosco l'email di $q. Dimmi «ricorda che l'email di $q è …» e riprovo.",
        "Je ne connais pas l'e-mail de $q. Dis-moi « souviens-toi que l'e-mail de $q est … » et je réessaie.",
        "I don't know $q's email. Tell me \"remember that $q's email is …\" and I'll try again.",
    )
}

/** «jefe@empresa.com» → «jefe arroba empresa punto com», para leerla en voz alta. */
internal fun direccionEnVoz(d: String, i: Idioma): String {
    val (arroba, punto, guion, bajo) = when (i) {
        Idioma.ES -> listOf("arroba", "punto", "guion", "guion bajo")
        Idioma.IT -> listOf("chiocciola", "punto", "trattino", "trattino basso")
        Idioma.FR -> listOf("arobase", "point", "tiret", "tiret bas")
        Idioma.EN -> listOf("at", "dot", "dash", "underscore")
    }
    return d.lowercase().replace("@", " $arroba ").replace(".", " $punto ").replace("_", " $bajo ").replace("-", " $guion ")
        .replace(Regex("\\s+"), " ").trim()
}

private fun tarjeta(b: Borrador, nueva: Boolean, i: Idioma) = buildString {
    append(i.elegir("Para", "A", "À", "To")).append(": ").append(b.para).append('\n')
    append(i.elegir("Asunto", "Oggetto", "Objet", "Subject")).append(": ").append(b.asunto).append("\n\n")
    append(b.cuerpo.trim())
    if (nueva) append("\n\n⚠ ").append(i.elegir("Dirección nueva: revísala antes de decir que sí.",
        "Indirizzo nuovo: controllalo prima di dire sì.", "Adresse nouvelle : vérifie-la avant de dire oui.",
        "New address: check it before you say yes."))
}

private fun lectura(b: Borrador, i: Idioma): String {
    val a = direccionEnVoz(b.para, i)
    val corto = b.cuerpo.trim().length <= CUERPO_EN_VOZ
    val dice = if (corto) i.elegir("Dice: ", "Dice: ", "Il dit : ", "It says: ") + b.cuerpo.trim().replace(Regex("\\s+"), " ")
        else i.elegir("El texto está en el globo.", "Il testo è nel fumetto.", "Le texte est dans la bulle.", "The text is in the bubble.")
    return i.elegir(
        "Le escribí un correo a $a. Asunto: ${b.asunto}. $dice ¿Lo envío?",
        "Ho scritto un'email a $a. Oggetto: ${b.asunto}. $dice La invio?",
        "J'ai écrit un e-mail à $a. Objet : ${b.asunto}. $dice Je l'envoie ?",
        "I wrote an email to $a. Subject: ${b.asunto}. $dice Shall I send it?",
    )
}
