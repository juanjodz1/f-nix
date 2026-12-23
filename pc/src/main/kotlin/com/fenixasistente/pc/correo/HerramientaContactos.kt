package com.fenixasistente.pc.correo

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.elegir
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.time.LocalDate

private val FENIX = Regex("^f[eé]nix[,.:]?\\s+", RegexOption.IGNORE_CASE)

private fun reglas(vararg r: String) = r.map { Regex(it, RegexOption.IGNORE_CASE) }

private const val SEPARA = "\\s*[:,]\\s*"

/** «guarda el correo de <nombre>: <correo>» (o «… que es <correo>»). */
private val GUARDAR = mapOf(
    Idioma.ES to reglas(
        "^(?:guarda|gu[aá]rdame|guardar) (?:el )?(?:correo(?: electr[oó]nico)?|e-?mail|mail) de " +
            "(?<nombre>[^:,]+?)(?:$SEPARA|,?\\s+que es[:,]?\\s+)(?<correo>.+)$",
    ),
    Idioma.EN to reglas(
        "^save (?:the )?(?:e-?mail|mail)(?: address)? of (?<nombre>[^:,]+?)(?:$SEPARA|,?\\s+which is[:,]?\\s+)(?<correo>.+)$",
        "^save (?<nombre>[^:,]+?)['’]s (?:e-?mail|mail)(?: address)?(?:$SEPARA|,?\\s+which is[:,]?\\s+)(?<correo>.+)$",
    ),
    Idioma.FR to reglas(
        "^(?:enregistre|sauvegarde|garde) (?:l['’ ]\\s?)?(?:e-?mail|mail|courriel|adresse(?: e-?mail| mail)?) de " +
            "(?<nombre>[^:,]+?)(?:$SEPARA|,?\\s+qui est[:,]?\\s+)(?<correo>.+)$",
    ),
    Idioma.IT to reglas(
        "^(?:salva|salvami|memorizza) (?:l['’ ]\\s?)?(?:e-?mail|mail|indirizzo(?: e-?mail| mail)?) di " +
            "(?<nombre>[^:,]+?)(?:$SEPARA|,?\\s+che [eè][:,]?\\s+)(?<correo>.+)$",
    ),
)

private val IMPORTAR = mapOf(
    Idioma.ES to reglas("^pasa (?:los|mis) (?:correos|e-?mails) a (?:mis |los )?contactos$"),
    Idioma.EN to reglas("^(?:move|add|import) (?:the |my )?e-?mails (?:in)?to (?:my )?contacts$"),
    Idioma.FR to reglas("^(?:passe|ajoute|importe) (?:les|mes) (?:e-?mails|mails|courriels|adresses) (?:dans (?:les|mes)|aux|[aà] mes) contacts$"),
    Idioma.IT to reglas("^(?:passa|aggiungi|importa) (?:le (?:mie )?(?:e-?mail|mail)|gli indirizzi) (?:nei|ai|tra i) (?:miei )?contatti$"),
)

private fun atajoContactos(texto: String, idioma: Idioma): JsonObject? {
    val t = texto.trim().replace(FENIX, "").trimEnd('.', '!', ' ')
    fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    if (IMPORTAR.getValue(idioma).any { it.matches(t) }) return args("accion" to "importar")
    val m = GUARDAR.getValue(idioma).firstNotNullOfOrNull { it.matchEntire(t) } ?: return null
    return args("accion" to "guardar", "nombre" to m.groups["nombre"]!!.value.trim(), "correo" to m.groups["correo"]!!.value.trim())
}

private val ATAJO_CONTACTOS = porIdioma(::atajoContactos)

/** Las formas de decir «el correo de X es Y» en lo que Fénix recuerda. */
private val EN_RECUERDOS = reglas(
    "(?:el )?(?:correo(?: electr[oó]nico)?|e-?mail|mail) de (?<nombre>.+?) es:? (?<correo>.+)",
    "(?:the )?(?:e-?mail|mail)(?: address)? of (?<nombre>.+?) is:? (?<correo>.+)",
    "(?<nombre>.+?)['’]s (?:e-?mail|mail)(?: address)? is:? (?<correo>.+)",
    "(?:l['’ ]\\s?)?(?:e-?mail|mail|courriel|adresse(?: e-?mail| mail)?) de (?<nombre>.+?) est:? (?<correo>.+)",
    "(?:l['’ ]\\s?)?(?:e-?mail|mail|indirizzo(?: e-?mail| mail)?) di (?<nombre>.+?) (?:è|e):? (?<correo>.+)",
)

/** Los pares (nombre, dirección) que dicen los recuerdos. Una línea con dos direcciones no cuenta. */
internal fun correosEnRecuerdos(recuerdos: List<String>): List<Pair<String, String>> = recuerdos.mapNotNull { linea ->
    val t = linea.trim().trimEnd('.')
    val m = EN_RECUERDOS.firstNotNullOfOrNull { it.matchEntire(t) } ?: return@mapNotNull null
    val dicho = m.groups["correo"]!!.value
    val escritas = DIRECCION.findAll(dicho).map { it.value.lowercase() }.distinct().toList()
    val correo = (if (escritas.isEmpty()) correoDictado(dicho) else escritas.singleOrNull()) ?: return@mapNotNull null
    m.groups["nombre"]!!.value.trim() to correo
}

/**
 * Lo que se puede pasar a la lista: los correos de los recuerdos de gente que aún no está en ella. Si un nombre sale
 * con dos direcciones distintas, no entra: Fénix no adivina.
 */
private fun paraImportar(contactos: Contactos, recuerdos: List<String>): List<Pair<String, String>> {
    val ya = contactos.todos().map { palabrasDeNombre(it.nombre) }.toSet()
    return correosEnRecuerdos(recuerdos)
        .filter { (n, _) -> palabrasDeNombre(n).let { it.isNotEmpty() && it !in ya } }
        .groupBy { palabrasDeNombre(it.first) }.values
        .mapNotNull { g -> g.first().takeIf { g.map { it.second }.distinct().size == 1 } }
}

/**
 * La primera vez, si aún no hay lista y los recuerdos tienen correos, la frase que se dice una sola vez
 * ([marca] apunta que ya se dijo); si no, null.
 */
suspend fun avisoContactos(contactos: Contactos, marca: File, recuerdos: suspend () -> List<String>, idioma: IdiomaActual): String? {
    if (contactos.existe() || marca.exists()) return null
    val n = paraImportar(contactos, recuerdos()).size
    if (n == 0) return null
    marca.absoluteFile.parentFile?.mkdirs()
    marca.writeText("")
    return if (n == 1) idioma.t(
        "Encontré 1 correo en tus notas. Di «pasa los correos a contactos» para guardarlo en tu lista.",
        "Ho trovato 1 email nelle tue note. Di «passa le email nei contatti» per salvarla nella tua lista.",
        "J'ai trouvé 1 e-mail dans tes notes. Dis « passe les e-mails dans les contacts » pour l'enregistrer dans ta liste.",
        "I found 1 email in your notes. Say \"move the emails to my contacts\" to save it to your list.",
    ) else idioma.t(
        "Encontré $n correos en tus notas. Di «pasa los correos a contactos» para guardarlos en tu lista.",
        "Ho trovato $n email nelle tue note. Di «passa le email nei contatti» per salvarle nella tua lista.",
        "J'ai trouvé $n e-mails dans tes notes. Dis « passe les e-mails dans les contacts » pour les enregistrer dans ta liste.",
        "I found $n emails in your notes. Say \"move the emails to my contacts\" to save them to your list.",
    )
}

/** «Guarda el correo de mamá: …» y «pasa los correos a contactos». Agregar a la lista siempre pide el «sí». */
class HerramientaContactos(
    private val contactos: Contactos,
    private val idioma: IdiomaActual = IdiomaActual(),
    /** Lo que Fénix recuerda del usuario (solo para pasarlo a la lista, con su «sí»). */
    private val recuerdos: suspend () -> List<String>,
) : Herramienta {
    override val nombre = "guardar_contacto"
    override val descripcion = "Guarda en la lista de contactos la dirección de correo de alguien, o pasa a la lista los correos " +
        "que ya están en lo que recuerdas. Úsala solo cuando el usuario lo pida."
    override val parametros = mapOf(
        "accion" to "«guardar» (una dirección) o «importar» (los correos de lo que recuerdas)",
        "nombre" to "con «guardar»: de quién es la dirección",
        "correo" to "con «guardar»: la dirección tal como la dijo el usuario",
    )
    override val opcionales = setOf("nombre", "correo")
    override val ejemplos = listOf(
        "agrega a mi hermana a mis contactos, es hermana arroba ejemplo punto com" to
            """{"accion": "guardar", "nombre": "mi hermana", "correo": "hermana arroba ejemplo punto com"}""",
    )

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_CONTACTOS)?.let { (args, en) -> Atajo(args, en) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta = when (args.texto("accion")) {
        "guardar" -> guardar(args.texto("nombre"), args.texto("correo"))
        "importar" -> importar()
        else -> error(idioma.t("No sé qué hacer con los contactos.", "Non so cosa fare con i contatti.",
            "Je ne sais pas quoi faire avec les contacts.", "I don't know what to do with the contacts."))
    }

    private fun guardar(quien: String?, dicho: String?): ResultadoHerramienta {
        if (quien == null || palabrasDeNombre(quien).isEmpty()) return error(idioma.t("¿De quién es ese correo?",
            "Di chi è quell'indirizzo?", "C'est l'adresse de qui ?", "Whose email is it?"))
        if (dicho == null) return error(idioma.t("¿Cuál es la dirección?", "Qual è l'indirizzo?",
            "Quelle est l'adresse ?", "What's the address?"))
        val correo = correoDictado(dicho) ?: return error(idioma.t("«$dicho» no parece una dirección de correo.",
            "«$dicho» non sembra un indirizzo email.", "« $dicho » ne ressemble pas à une adresse e-mail.",
            "\"$dicho\" doesn't look like an email address."))
        return ResultadoHerramienta.Confirmar(ofrecerContacto(contactos, quien, correo, idioma.valor))
    }

    private suspend fun importar(): ResultadoHerramienta {
        val nuevos = paraImportar(contactos, recuerdos())
        if (nuevos.isEmpty()) return ResultadoHerramienta.Ok(idioma.t("No encontré correos nuevos en tus notas.",
            "Non ho trovato nuove email nelle tue note.", "Je n'ai pas trouvé de nouveaux e-mails dans tes notes.",
            "I didn't find new emails in your notes."))
        val i = idioma.valor
        val lista = nuevos.joinToString("\n") { (n, c) -> "$n: $c" }
        val dichos = nuevos.joinToString("; ") { (n, c) -> "$n, ${direccionEnVoz(c, i)}" }
        return ResultadoHerramienta.Confirmar(AccionPendiente(
            idioma.t("Pasar a contactos", "Passare ai contatti", "Passer dans les contacts", "Move to contacts") + "\n" + lista,
            idioma.t("Encontré estos correos: $dichos. ¿Los paso todos a tus contactos?",
                "Ho trovato questi indirizzi: $dichos. Li passo tutti nei contatti?",
                "J'ai trouvé ces adresses : $dichos. Je les passe toutes dans tes contacts ?",
                "I found these emails: $dichos. Shall I add them all to your contacts?"),
        ) {
            // Se agrega exactamente lo que se leyó, no lo que digan las notas ahora.
            nuevos.forEach { (n, c) -> contactos.agregar(Contacto(n, c, LocalDate.now())) }
            idioma.t("Listo, ya están en tus contactos.", "Fatto, sono nei tuoi contatti.",
                "C'est fait, ils sont dans tes contacts.", "Done, they're in your contacts.")
        })
    }

    private fun error(m: String) = ResultadoHerramienta.Error(m)
}

/** La pregunta «¿Guardo … en tus contactos como …?»: siempre espera el «sí». */
internal fun ofrecerContacto(contactos: Contactos, quien: String, correo: String, i: Idioma): AccionPendiente {
    val antes = contactos.todos().firstOrNull { palabrasDeNombre(it.nombre) == palabrasDeNombre(quien) }
        ?.takeIf { !it.correo.equals(correo, ignoreCase = true) }?.correo
    val voz = direccionEnVoz(correo, i)
    val reemplazaEnVoz = antes?.let { direccionEnVoz(it, i) }?.let {
        i.elegir(" Reemplaza a $it.", " Sostituisce $it.", " Elle remplace $it.", " It replaces $it.")
    }.orEmpty()
    val reemplaza = antes?.let { "\n" + i.elegir("Reemplaza: ", "Sostituisce: ", "Remplace : ", "Replaces: ") + it }.orEmpty()
    return AccionPendiente(
        i.elegir("Guardar contacto", "Salvare il contatto", "Enregistrer le contact", "Save contact") + "\n$quien: $correo$reemplaza",
        i.elegir("¿Guardo $voz en tus contactos como $quien?", "Salvo $voz nei tuoi contatti come $quien?",
            "J'enregistre $voz dans tes contacts sous $quien ?", "Shall I save $voz to your contacts as $quien?") + reemplazaEnVoz,
    ) {
        contactos.agregar(Contacto(quien, correo, LocalDate.now()))
        i.elegir("Guardado.", "Salvato.", "Enregistré.", "Saved.")
    }
}
