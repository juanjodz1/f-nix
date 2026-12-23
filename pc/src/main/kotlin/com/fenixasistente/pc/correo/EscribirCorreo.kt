package com.fenixasistente.pc.correo

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.elegir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/** Cuerpos más largos que esto no se leen en voz alta: se ven en el globo. */
private const val CUERPO_EN_VOZ = 200

/** «Ana a ana@x.com», «Ana <ana@x.com>»: el nombre y la dirección dichos en la misma orden. */
private val NOMBRE_Y_DIRECCION = Regex(
    "^(?<nombre>[^@]+?)\\s*(?:[,:<(]|\\s(?:a|al correo|al email|a la direcci[oó]n|to|at|à|all'indirizzo)\\s)\\s*[<(]?" +
        "(?<dir>${DIRECCION.pattern})[>)]?$",
    RegexOption.IGNORE_CASE,
)

/**
 * «Escríbele a mi jefe que hoy no puedo ir»: el modelo redacta asunto y cuerpo. La dirección sale solo de la lista de
 * contactos o de la orden misma, nunca de las notas libres. A un contacto se envía con 10 s para cancelar (si la orden
 * fue directa y la conversación está limpia); a una dirección dicha en la orden, solo después del «sí».
 */
class HerramientaEscribirCorreo(
    private val llavero: Llavero,
    private val cartero: Cartero,
    private val contactos: Contactos,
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
        "nombre" to "solo si el usuario dio una dirección y además dijo de quién es: ese nombre",
        "asunto" to "asunto del correo",
        "cuerpo" to "texto completo del correo, con saludo y despedida",
    )
    override val opcionales = setOf("nombre", "asunto")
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

        // Contacto de la lista, o dirección dicha en la orden (con o sin el nombre de la persona).
        var contacto: Contacto? = null
        var quien = args.texto("nombre")
        val para = if (esParaMi(pedido)) correo else {
            val hallados = contactos.buscar(pedido)
            val unido = unirSignos(pedido)
            val conNombre = NOMBRE_Y_DIRECCION.matchEntire(unido)
            when {
                '@' !in pedido && hallados.size == 1 -> hallados.single().also { contacto = it }.correo
                '@' !in pedido && hallados.size > 1 -> return error(cuales(hallados, i))
                DIRECCION.matches(unido) -> unido
                conNombre != null -> conNombre.groups["dir"]!!.value.also { quien = conNombre.groups["nombre"]!!.value.trim() }
                '@' !in pedido && !DIRECCION.containsMatchIn(unido) -> return error(sinDireccion(pedido, i))
                else -> return error(i.elegir("«$pedido» no parece una dirección de correo.",
                    "«$pedido» non sembra un indirizzo email.", "« $pedido » ne ressemble pas à une adresse e-mail.",
                    "\"$pedido\" doesn't look like an email address."))
            }
        }
        val (asunto, cuerpo) = args.texto("cuerpo")?.let { c -> (args.texto("asunto") ?: c.lineSequence().first().take(60)) to c }
            ?: redaccion(idea!!, i)
        val borrador = Borrador(para, asunto, cuerpo)
        val nueva = !para.equals(correo, ignoreCase = true) && contactos.todos().none { it.correo.equals(para, ignoreCase = true) }
        var enviado = false
        // Solo se ofrece guardar una dirección nueva, con nombre, y si de verdad salió.
        val guardable = quien?.takeIf { nueva && palabrasDeNombre(it).isNotEmpty() && !esParaMi(it) }
        // Sin «sí» solo si la orden nombra al contacto entero: «Ana» no basta para «la mamá de Ana».
        val exacto = contacto?.takeIf { palabrasDeNombre(it.nombre) == palabrasDeNombre(pedido) }
        val aviso = exacto?.let { c ->
            val n = aTu(c.nombre, i)
            i.elegir("Envío el correo a $n en 10 segundos; di «cancela» para pararlo.",
                "Invio l'email a $n tra 10 secondi; di «annulla» per fermarla.",
                "J'envoie l'e-mail à $n dans 10 secondes ; dis « annule » pour l'arrêter.",
                "I'll send the email to $n in 10 seconds; say \"cancel\" to stop it.")
        }
        return ResultadoHerramienta.Confirmar(AccionPendiente(
            tarjeta(borrador, nueva, i), lectura(borrador, i),
            siguiente = { guardable?.takeIf { enviado }?.let { ofrecerContacto(contactos, it, para, i) } },
            sinPreguntar = if (exacto != null) SinPreguntar.CON_AVISO else SinPreguntar.NUNCA,
            aviso = aviso,
        ) {
            try {
                withContext(Dispatchers.IO) { cartero.enviar(Cuenta(correo, clave), borrador) }
                enviado = true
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

private fun cuales(hallados: List<Contacto>, i: Idioma): String {
    val nombres = hallados.joinToString(", ") { it.nombre }
    return i.elegir("Tengo varios contactos así: $nombres. ¿A cuál?", "Ho più contatti così: $nombres. A quale?",
        "J'ai plusieurs contacts comme ça : $nombres. Lequel ?", "I have several contacts like that: $nombres. Which one?")
}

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
    val dicho = quien.trim()
    return i.elegir(
        "No sé el correo de $q. Dime «guarda el correo de $dicho: …» y lo intento de nuevo.",
        "Non conosco l'email di $q. Dimmi «salva l'email di $dicho: …» e riprovo.",
        "Je ne connais pas l'e-mail de $q. Dis-moi « enregistre l'e-mail de $dicho : … » et je réessaie.",
        "I don't know $q's email. Tell me \"save the email of $dicho: …\" and I'll try again.",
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
