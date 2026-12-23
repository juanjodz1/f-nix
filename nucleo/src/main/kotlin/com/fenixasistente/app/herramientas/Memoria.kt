package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.DatoDao
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_DATOS_EN_PROMPT = 20

/** Lo que Fénix sabe del usuario; va en el prompt de sistema. */
class Memoria(private val dao: DatoDao) {
    /** Los últimos 20 datos, el más reciente primero. */
    suspend fun recientes(): List<String> = dao.todos().take(MAX_DATOS_EN_PROMPT).map { it.texto }
}

private val PALABRAS_VACIAS = setOf(
    "que", "sabes", "sobre", "del", "las", "los", "una", "uno", "unos", "unas", "mis", "tus", "para", "con", "por",
    "cual", "cuales", "como", "cuando", "donde", "quien", "quienes", "acuerdas", "recuerdas", "llama", "llaman",
    // inglés
    "what", "about", "know", "the", "you", "your", "remember", "does", "did", "where", "when", "who", "how", "which",
    "called", "and", "are", "was",
    // francés
    "quoi", "sais", "sur", "les", "des", "mes", "tes", "mon", "ton", "son", "pour", "avec", "quel", "quelle", "comment",
    "quand", "qui", "souviens", "rappelles", "appelle", "est",
    // italiano
    "che", "cosa", "sai", "sulla", "sul", "della", "dello", "gli", "miei", "mie", "mio", "mia", "tuo", "tua", "come",
    "dove", "chi", "ricordi", "chiama", "quale", "quali",
)

/** Palabras que cuentan para buscar: sin tildes, de 3 letras o más y que no sean de relleno. */
private fun palabrasClave(t: String): Set<String> =
    simplificar(t).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 && it !in PALABRAS_VACIAS }.toSet()

private val A_TU = mapOf(
    Idioma.ES to mapOf("mi" to "tu", "mis" to "tus", "yo" to "tú", "me" to "te", "soy" to "eres", "tengo" to "tienes", "estoy" to "estás", "conmigo" to "contigo"),
    Idioma.EN to mapOf("my" to "your", "i" to "you", "me" to "you", "am" to "are", "i'm" to "you're", "mine" to "yours", "myself" to "yourself"),
    Idioma.FR to mapOf("mon" to "ton", "ma" to "ta", "mes" to "tes", "je" to "tu", "suis" to "es", "moi" to "toi", "j'ai" to "tu as"),
    Idioma.IT to mapOf("mio" to "tuo", "mia" to "tua", "miei" to "tuoi", "mie" to "tue", "io" to "tu", "ho" to "hai", "mi" to "ti"),
)

/** «mi color favorito es el azul» → «tu color favorito es el azul» (Fénix le habla al usuario), en [idioma]. */
fun aTuPerspectiva(t: String, idioma: Idioma = Idioma.ES): String {
    val m = A_TU.getValue(idioma)
    return t.split(" ").joinToString(" ") { p -> m[p.lowercase()]?.let { if (p[0].isUpperCase()) it.replaceFirstChar(Char::uppercase) else it } ?: p }
}

private val ORDEN_RECORDAR = mapOf(
    Idioma.ES to Regex("^recuerda\\s+que\\s+(.+)$", RegexOption.IGNORE_CASE),
    Idioma.EN to Regex("^remember\\s+that\\s+(.+)$", RegexOption.IGNORE_CASE),
    Idioma.FR to Regex("^(?:souviens[- ]toi|rappelle[- ]toi)\\s+que\\s+(.+)$", RegexOption.IGNORE_CASE),
    Idioma.IT to Regex("^ricorda(?:ti)?\\s+che\\s+(.+)$", RegexOption.IGNORE_CASE),
)
/** Sobre el texto sin tildes ni signos (misma longitud que el original). */
private val ORDEN_QUE_SABES = mapOf(
    Idioma.ES to Regex("^(?:que sabes (?:de|sobre|acerca de)|te acuerdas de|te acuerdas|recuerdas) (.+)$"),
    Idioma.EN to Regex("^(?:what do you know about|do you remember|you remember) (.+)$"),
    Idioma.FR to Regex("^(?:qu est ce que tu sais (?:de|du|des|sur)|que sais tu (?:de|du|des|sur)|tu te souviens (?:de|du|des)|tu te rappelles (?:de|du|des)) (.+)$"),
    Idioma.IT to Regex("^(?:che cosa sai|cosa sai|ti ricordi)(?: (?:di|del|della|dello|dei|delle|degli|su|sul|sulla))? (.+)$"),
)
private val PREGUNTA_MIA = mapOf(
    Idioma.ES to Regex("^(?:cual|cuales|como|cuando|donde|quien|quienes) .*\\b(?:mi|mis)\\b.*$"),
    Idioma.EN to Regex("^(?:what|which|when|where|who|how) .*\\bmy\\b.*$"),
    Idioma.FR to Regex("^(?:quel|quelle|quels|quelles|quand|ou|qui|comment) .*\\b(?:mon|ma|mes)\\b.*$"),
    Idioma.IT to Regex("^(?:qual|quale|quali|come|quando|dove|chi|cosa) .*\\b(?:mio|mia|miei|mie)\\b.*$"),
)
private val PIDE_RECORDATORIOS = mapOf(
    Idioma.ES to Regex("\\b(?:recordatorios?|alarmas?)\\b"),
    Idioma.EN to Regex("\\b(?:reminders?|alarms?)\\b"),
    Idioma.FR to Regex("\\b(?:rappels?|alarmes?)\\b"),
    Idioma.IT to Regex("\\b(?:promemoria|sveglie?|allarmi?)\\b"),
)

/** «Recuerda que mi color favorito es el azul» → el dato. «Recuérdame…» no (eso es un recordatorio). */
fun atajoRecordarDato(t: String, idioma: Idioma = Idioma.ES): String? =
    ORDEN_RECORDAR.getValue(idioma).matchEntire(limpiarOrden(t))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

/**
 * «¿Qué sabes de mi color favorito?» → «mi color favorito»; «¿Te acuerdas de cuál es mi equipo?» → «cuál es mi equipo»;
 * «¿Cómo se llama mi perro?» → toda la pregunta. Preguntas que no son sobre el usuario («¿cuál es la capital…?») → null.
 */
fun atajoQueSabes(t: String, idioma: Idioma = Idioma.ES): String? {
    val original = limpiarOrden(t).trim('¿', '?', ' ')
    val simple = simplificar(original)
    // En español se compara como siempre; en los otros, sin apóstrofos ni guiones («qu'est-ce» → «qu est ce»).
    val plano = if (idioma == Idioma.ES) simple else simple.replace(Regex("[^a-z0-9 ]"), " ")
    ORDEN_QUE_SABES.getValue(idioma).matchEntire(plano)?.let { m ->
        // Se devuelve el trozo con sus tildes: misma posición en el texto original (simplificar no cambia la longitud).
        val tema = if (plano.length == original.length) original.substring(m.groups[1]!!.range.first) else m.groupValues[1]
        return tema.trim().takeIf { it.isNotEmpty() }
    }
    // «¿Cuándo es mi próximo recordatorio?» es de ver_recordatorios, no de la memoria.
    if (PIDE_RECORDATORIOS.getValue(idioma).containsMatchIn(plano)) return null
    // «¿Cómo está el clima en mi ciudad?», «¿Cuáles son las noticias de mi país?» son de clima y noticias.
    if (PIDE_CLIMA_POR.getValue(idioma).containsMatchIn(plano) || PIDE_NOTICIAS_POR.getValue(idioma).containsMatchIn(plano)) return null
    if ('?' in t && PREGUNTA_MIA.getValue(idioma).matches(plano)) return original
    return null
}

private val ATAJO_RECORDAR = porIdioma(::atajoRecordarDato)
private val ATAJO_QUE_SABES = porIdioma(::atajoQueSabes)

class HerramientaRecordarDato(
    private val dao: DatoDao,
    private val idioma: IdiomaActual = IdiomaActual(),
    /**
     * true (PC): guardar pasa por la puerta del «sí» como una acción que puede hacerse al momento: con orden directa y
     * sin texto ajeno se guarda en el acto; si no, se pregunta (la memoria va al prompt de sistema y no lleva marca).
     * false (Android, por defecto): se guarda en el acto, como siempre.
     */
    private val pasaPorElPermiso: Boolean = false,
    private val ahora: () -> Long = System::currentTimeMillis,
) : Herramienta {
    override val nombre = "recordar_dato"
    override val descripcion = "Guarda un dato sobre el usuario (gustos, fechas, nombres). Úsala cuando diga «recuerda que», «quiero que sepas que» o «no olvides que»."
    override val parametros = mapOf("dato" to "el dato tal como lo dijo el usuario")
    override val ejemplos = listOf(
        "Recuerda que mi perro se llama Toby" to """{"dato": "mi perro se llama Toby"}""",
        "Quiero que sepas que nací en Palmira" to """{"dato": "nací en Palmira"}""",
    )
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_RECORDAR)?.let { (v, i) -> Atajo(JsonObject(mapOf("dato" to JsonPrimitive(v))), i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val dato = args.texto("dato")?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
            ?: return ResultadoHerramienta.Error(idioma.t("¿Qué quieres que recuerde?", "Cosa vuoi che ricordi?",
                "Qu'est-ce que tu veux que je retienne ?", "What do you want me to remember?"))
        val guardar: suspend () -> String = {
            dao.insertar(Dato(texto = dato, creado = ahora()))
            idioma.t("Lo recordaré.", "Me lo ricorderò.", "Je m'en souviendrai.", "I'll remember it.")
        }
        if (!pasaPorElPermiso) return ResultadoHerramienta.Ok(guardar())
        return ResultadoHerramienta.Confirmar(
            AccionPendiente(
                resumen = idioma.t("Recordar: $dato", "Ricordare: $dato", "Retenir : $dato", "Remember: $dato"),
                lectura = idioma.t("¿Recuerdo esto: $dato?", "Ricordo questo: $dato?", "Je retiens ceci : $dato ?", "Should I remember this: $dato?"),
                sinPreguntar = SinPreguntar.AL_MOMENTO,
                ejecutar = guardar,
            ),
        )
    }
}

class HerramientaQueSabes(private val dao: DatoDao, private val idioma: IdiomaActual = IdiomaActual()) : Herramienta {
    override val nombre = "que_sabes"
    override val descripcion = "Busca lo que el usuario te pidió recordar. Úsala cuando pregunte «¿qué sabes de…?», «¿te acuerdas de…?» o «¿cuál es mi…?»."
    override val parametros = mapOf("tema" to "de qué")
    override val ejemplos = listOf(
        "¿Qué sabes de mi perro?" to """{"tema": "mi perro"}""",
        "¿Te acuerdas de dónde nací?" to """{"tema": "dónde nací"}""",
    )
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_QUE_SABES)?.let { (v, i) -> Atajo(JsonObject(mapOf("tema" to JsonPrimitive(v))), i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val clave = palabrasClave(args.texto("tema") ?: "")
        val encontrados = dao.todos().filter { d -> palabrasClave(d.texto).any { it in clave } }.take(5)
        if (clave.isEmpty() || encontrados.isEmpty()) {
            return ResultadoHerramienta.Ok(idioma.t("No tengo nada guardado sobre eso.", "Non ho niente salvato su questo.",
                "Je n'ai rien d'enregistré là-dessus.", "I don't have anything saved about that."))
        }
        val i = idioma.valor
        val inicio = idioma.t("Sé que ", "So che ", "Je sais que ", "I know that ")
        val y = idioma.t("; y que ", "; e che ", "; et que ", "; and that ")
        // Lo guardado pudo llegar desde una conversación con texto ajeno: se dice tal cual, pero marca la conversación.
        return ResultadoHerramienta.Ok(inicio + encontrados.joinToString(y) { aTuPerspectiva(it.texto.trimEnd('.'), i) } + ".", ajeno = true)
    }
}
