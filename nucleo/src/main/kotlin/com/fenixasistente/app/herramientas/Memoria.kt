package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.DatoDao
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
)

/** Palabras que cuentan para buscar: sin tildes, de 3 letras o más y que no sean de relleno. */
private fun palabrasClave(t: String): Set<String> =
    simplificar(t).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 && it !in PALABRAS_VACIAS }.toSet()

private val A_TU = mapOf("mi" to "tu", "mis" to "tus", "yo" to "tú", "me" to "te", "soy" to "eres", "tengo" to "tienes", "estoy" to "estás", "conmigo" to "contigo")

/** «mi color favorito es el azul» → «tu color favorito es el azul» (Fénix le habla al usuario). */
fun aTuPerspectiva(t: String): String =
    t.split(" ").joinToString(" ") { p -> A_TU[p.lowercase()]?.let { if (p[0].isUpperCase()) it.replaceFirstChar(Char::uppercase) else it } ?: p }

private val ORDEN_RECORDAR = Regex("^recuerda\\s+que\\s+(.+)$", RegexOption.IGNORE_CASE)
private val ORDEN_QUE_SABES = Regex("^(?:que sabes (?:de|sobre|acerca de)|te acuerdas de|te acuerdas|recuerdas) (.+)$")
private val PREGUNTA_MIA = Regex("^(?:cual|cuales|como|cuando|donde|quien|quienes) .*\\b(?:mi|mis)\\b.*$")

/** «Recuerda que mi color favorito es el azul» → el dato. «Recuérdame…» no (eso es un recordatorio). */
fun atajoRecordarDato(t: String): String? =
    ORDEN_RECORDAR.matchEntire(limpiarOrden(t))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

/**
 * «¿Qué sabes de mi color favorito?» → «mi color favorito»; «¿Te acuerdas de cuál es mi equipo?» → «cuál es mi equipo»;
 * «¿Cómo se llama mi perro?» → toda la pregunta. Preguntas que no son sobre el usuario («¿cuál es la capital…?») → null.
 */
fun atajoQueSabes(t: String): String? {
    val original = limpiarOrden(t).trim('¿', '?', ' ')
    val plano = simplificar(original)
    ORDEN_QUE_SABES.matchEntire(plano)?.let { m ->
        // Se devuelve el trozo con sus tildes: misma posición en el texto original (simplificar no cambia la longitud).
        val tema = if (plano.length == original.length) original.substring(m.groups[1]!!.range.first) else m.groupValues[1]
        return tema.trim().takeIf { it.isNotEmpty() }
    }
    // «¿Cuándo es mi próximo recordatorio?» es de ver_recordatorios, no de la memoria.
    if (Regex("\\b(?:recordatorios?|alarmas?)\\b").containsMatchIn(plano)) return null
    // «¿Cómo está el clima en mi ciudad?», «¿Cuáles son las noticias de mi país?» son de clima y noticias.
    if (PIDE_CLIMA.containsMatchIn(plano) || PIDE_NOTICIAS.containsMatchIn(plano)) return null
    if ('?' in t && PREGUNTA_MIA.matches(plano)) return original
    return null
}

class HerramientaRecordarDato(private val dao: DatoDao, private val ahora: () -> Long = System::currentTimeMillis) : Herramienta {
    override val nombre = "recordar_dato"
    override val descripcion = "Guarda un dato sobre el usuario (gustos, fechas, nombres). Úsala cuando diga «recuerda que», «quiero que sepas que» o «no olvides que»."
    override val parametros = mapOf("dato" to "el dato tal como lo dijo el usuario")
    override val ejemplos = listOf(
        "Recuerda que mi perro se llama Toby" to """{"dato": "mi perro se llama Toby"}""",
        "Quiero que sepas que nací en Palmira" to """{"dato": "nací en Palmira"}""",
    )
    override fun atajo(texto: String) = atajoRecordarDato(texto)?.let { JsonObject(mapOf("dato" to JsonPrimitive(it))) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val dato = args.texto("dato")?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
            ?: return ResultadoHerramienta.Error("¿Qué quieres que recuerde?")
        dao.insertar(Dato(texto = dato, creado = ahora()))
        return ResultadoHerramienta.Ok("Lo recordaré.")
    }
}

class HerramientaQueSabes(private val dao: DatoDao) : Herramienta {
    override val nombre = "que_sabes"
    override val descripcion = "Busca lo que el usuario te pidió recordar. Úsala cuando pregunte «¿qué sabes de…?», «¿te acuerdas de…?» o «¿cuál es mi…?»."
    override val parametros = mapOf("tema" to "de qué")
    override val ejemplos = listOf(
        "¿Qué sabes de mi perro?" to """{"tema": "mi perro"}""",
        "¿Te acuerdas de dónde nací?" to """{"tema": "dónde nací"}""",
    )
    override fun atajo(texto: String) = atajoQueSabes(texto)?.let { JsonObject(mapOf("tema" to JsonPrimitive(it))) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val clave = palabrasClave(args.texto("tema") ?: "")
        val encontrados = dao.todos().filter { d -> palabrasClave(d.texto).any { it in clave } }.take(5)
        if (clave.isEmpty() || encontrados.isEmpty()) return ResultadoHerramienta.Ok("No tengo nada guardado sobre eso.")
        return ResultadoHerramienta.Ok("Sé que " + encontrados.joinToString("; y que ") { aTuPerspectiva(it.texto.trimEnd('.')) } + ".")
    }
}
