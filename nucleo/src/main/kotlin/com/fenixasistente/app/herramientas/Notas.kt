package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.datos.NotaDao
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_NOTAS_LEIDAS = 10

private val NUMEROS = mapOf(
    "uno" to 1, "una" to 1, "primera" to 1, "primero" to 1, "dos" to 2, "segunda" to 2, "tres" to 3, "tercera" to 3,
    "cuatro" to 4, "cuarta" to 4, "cinco" to 5, "quinta" to 5, "seis" to 6, "sexta" to 6, "siete" to 7, "septima" to 7,
    "ocho" to 8, "octava" to 8, "nueve" to 9, "novena" to 9, "diez" to 10, "decima" to 10,
    // inglés
    "one" to 1, "first" to 1, "two" to 2, "second" to 2, "three" to 3, "third" to 3, "four" to 4, "fourth" to 4,
    "five" to 5, "fifth" to 5, "six" to 6, "sixth" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
    // francés
    "un" to 1, "une" to 1, "premier" to 1, "premiere" to 1, "deux" to 2, "deuxieme" to 2, "trois" to 3,
    "troisieme" to 3, "quatre" to 4, "cinq" to 5, "sept" to 7, "huit" to 8, "neuf" to 9, "dix" to 10,
    // italiano
    "primo" to 1, "prima" to 1, "due" to 2, "secondo" to 2, "seconda" to 2, "tre" to 3, "terzo" to 3, "terza" to 3,
    "quattro" to 4, "cinque" to 5, "sei" to 6, "sette" to 7, "otto" to 8, "nove" to 9, "dieci" to 10,
)

/** «3», «la tres», «primera» → número; si no hay número, null. */
fun numeroDesdeTexto(t: String): Int? {
    Regex("\\d+").find(t)?.let { return it.value.toIntOrNull() }
    return simplificar(t).split(Regex("[^a-z]+")).firstNotNullOfOrNull { NUMEROS[it] }
}

/** Quita «Fénix,» del principio y el punto final. */
internal fun limpiarOrden(t: String): String =
    t.trim().replace(Regex("^f[eé]nix[,.]?\\s+", RegexOption.IGNORE_CASE), "").trimEnd('.', '!', ' ')

private val ORDEN_ANOTAR = mapOf(
    Idioma.ES to Regex("^(?:anota|anótame|anotame|apunta|apúntame|apuntame|toma nota de|toma nota)(?:\\s+que)?[,:]?\\s+(.+)$", RegexOption.IGNORE_CASE),
    Idioma.EN to Regex("^(?:take a note(?: of)?|make a note(?: of)?|note down|write down|jot down|add a note|note)(?:\\s+that\\s+|[,:]?\\s+)(.+)$", RegexOption.IGNORE_CASE),
    Idioma.FR to Regex("^(?:note|prends note de|prends note|ajoute une note)(?:\\s+que\\s+|\\s+qu['’]|[,:]?\\s+)(.+)$", RegexOption.IGNORE_CASE),
    Idioma.IT to Regex("^(?:annota|annotami|prendi nota di|prendi nota|segna|segnami|appunta)(?:\\s+che\\s+|[,:]?\\s+)(.+)$", RegexOption.IGNORE_CASE),
)

/** «Anota que debo comprar pan» → «debo comprar pan» (en el idioma [idioma]). */
fun atajoAnotar(t: String, idioma: Idioma = Idioma.ES): String? {
    if ('?' in t) return null
    return ORDEN_ANOTAR.getValue(idioma).matchEntire(limpiarOrden(t))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
}

private val LEER_NOTAS = mapOf(
    Idioma.ES to setOf(
        "leeme mis notas", "lee mis notas", "leer mis notas", "leeme las notas", "lee las notas", "que notas tengo",
        "cuales son mis notas", "mis notas", "dime mis notas", "muestrame mis notas", "que tengo anotado",
    ),
    Idioma.EN to setOf(
        "read my notes", "read me my notes", "read the notes", "what notes do i have", "show me my notes", "my notes",
        "tell me my notes", "what have i noted", "what did i note",
    ),
    Idioma.FR to setOf(
        "lis mes notes", "lis moi mes notes", "lis les notes", "quelles notes j ai", "quelles sont mes notes", "mes notes",
        "montre moi mes notes", "dis moi mes notes", "qu est ce que j ai note",
    ),
    Idioma.IT to setOf(
        "leggi le mie note", "leggimi le note", "leggimi le mie note", "leggi le note", "che note ho", "quali sono le mie note",
        "le mie note", "mostrami le mie note", "dimmi le mie note", "cosa ho annotato",
    ),
)

fun atajoLeerNotas(t: String, idioma: Idioma = Idioma.ES): Boolean =
    simplificar(limpiarOrden(t)).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim() in LEER_NOTAS.getValue(idioma)

private val ORDEN_BORRAR = mapOf(
    Idioma.ES to Regex("^(?:borra|bórrame|borrame|elimina|quita)\\s+la\\s+nota\\s+(?:numero\\s+|número\\s+)?(\\S+)$", RegexOption.IGNORE_CASE),
    Idioma.EN to Regex("^(?:delete|remove|erase)\\s+(?:the\\s+)?note\\s+(?:number\\s+)?(\\S+)$", RegexOption.IGNORE_CASE),
    Idioma.FR to Regex("^(?:efface|supprime|enlève|enleve)\\s+la\\s+note\\s+(?:numéro\\s+|numero\\s+)?(\\S+)$", RegexOption.IGNORE_CASE),
    Idioma.IT to Regex("^(?:cancella|elimina|togli)\\s+la\\s+nota\\s+(?:numero\\s+)?(\\S+)$", RegexOption.IGNORE_CASE),
)

/** «Borra la nota 2» → «2». */
fun atajoBorrarNota(t: String, idioma: Idioma = Idioma.ES): String? {
    if ('?' in t) return null
    return ORDEN_BORRAR.getValue(idioma).matchEntire(limpiarOrden(t))?.groupValues?.get(1)
}

private val ATAJO_ANOTAR = porIdioma(::atajoAnotar)
private val ATAJO_LEER = porIdioma { t, i -> if (atajoLeerNotas(t, i)) true else null }
private val ATAJO_BORRAR = porIdioma(::atajoBorrarNota)

class HerramientaAnotar(
    private val dao: NotaDao,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val ahora: () -> Long = System::currentTimeMillis,
) : Herramienta {
    override val nombre = "anotar"
    override val descripcion = "Guarda una nota de texto."
    override val parametros = mapOf("texto" to "lo que hay que anotar")
    override val ejemplos = listOf("Anota que debo comprar pan" to """{"texto": "debo comprar pan"}""")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_ANOTAR)?.let { (v, i) -> Atajo(JsonObject(mapOf("texto" to JsonPrimitive(v))), i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val texto = args.texto("texto")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return ResultadoHerramienta.Error(idioma.t("¿Qué anoto?", "Cosa annoto?", "Qu'est-ce que je note ?", "What should I note?"))
        dao.insertar(Nota(texto = texto, creada = ahora()))
        return ResultadoHerramienta.Ok(idioma.t("Anotado.", "Annotato.", "C'est noté.", "Noted."))
    }
}

/**
 * Las notas en el orden en que se leyeron la última vez: «borra la nota 2» es la que el usuario oyó como 2, aunque
 * entre medias se haya editado otra (en el PC las notas son archivos de Obsidian).
 */
class NotasLeidas {
    @Volatile var ids: List<Long>? = null
}

class HerramientaLeerNotas(
    private val dao: NotaDao,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val leidas: NotasLeidas = NotasLeidas(),
) : Herramienta {
    override val nombre = "leer_notas"
    override val descripcion = "Lee las notas guardadas. Úsala cuando el usuario pregunte qué tiene anotado o pida sus notas."
    override val ejemplos = listOf("Léeme mis notas" to "{}", "¿Qué cosas tengo apuntadas?" to "{}")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_LEER)?.let { (_, i) -> Atajo(JsonObject(emptyMap()), i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val notas = dao.todos().take(MAX_NOTAS_LEIDAS)
        if (notas.isEmpty()) {
            return ResultadoHerramienta.Ok(idioma.t("No tienes notas.", "Non hai note.", "Tu n'as pas de notes.", "You don't have any notes."))
        }
        leidas.ids = notas.map { it.id }
        // Las notas pueden traer texto copiado de otro lado: se leen tal cual, pero marcan la conversación.
        return ResultadoHerramienta.Ok(notas.mapIndexed { i, n -> "${i + 1}. ${n.texto.trimEnd('.')}." }.joinToString("\n"), ajeno = true)
    }
}

class HerramientaBorrarNota(
    private val dao: NotaDao,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val leidas: NotasLeidas = NotasLeidas(),
) : Herramienta {
    override val nombre = "borrar_nota"
    override val descripcion = "Borra una nota por su número (el que dice leer_notas)."
    override val parametros = mapOf("numero" to "número de la nota")
    override val ejemplos = listOf("Borra la nota 2" to """{"numero": "2"}""")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_BORRAR)?.let { (v, i) -> Atajo(JsonObject(mapOf("numero" to JsonPrimitive(v))), i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val cual = idioma.t("¿Qué nota borro? Dime su número.", "Quale nota cancello? Dimmi il numero.",
            "Quelle note j'efface ? Dis-moi son numéro.", "Which note should I delete? Tell me its number.")
        val crudo = args.texto("numero") ?: return ResultadoHerramienta.Error(cual)
        val n = numeroDesdeTexto(crudo) ?: return ResultadoHerramienta.Error(cual)
        val noExiste = ResultadoHerramienta.Error(
            idioma.t("No existe la nota $n.", "La nota $n non esiste.", "La note $n n'existe pas.", "There's no note $n."),
        )
        val yaNoEsta = idioma.t("Esa nota ya no está; pídeme que te lea las notas otra vez.", "Quella nota non c'è più; chiedimi di rileggerti le note.",
            "Cette note n'est plus là ; demande-moi de relire tes notes.", "That note isn't there anymore; ask me to read your notes again.")
        val todas = dao.todos()
        val vistas = leidas.ids
        val nota = if (vistas == null) {
            todas.getOrNull(n - 1) ?: return noExiste
        } else {
            val id = vistas.getOrNull(n - 1) ?: return noExiste
            todas.firstOrNull { it.id == id } ?: return ResultadoHerramienta.Error(yaNoEsta)
        }
        val texto = nota.texto.trimEnd('.')
        return ResultadoHerramienta.Confirmar(
            AccionPendiente(
                resumen = idioma.t("Borrar la nota $n: $texto", "Cancellare la nota $n: $texto", "Effacer la note $n : $texto", "Delete note $n: $texto"),
                lectura = idioma.t("¿Borro la nota $n: $texto?", "Cancello la nota $n: $texto?", "J'efface la note $n : $texto ?", "Should I delete note $n: $texto?"),
            ) {
                // Comprobado antes y después: el archivo puede haber cambiado o la papelera fallar.
                when {
                    dao.todos().none { it.id == nota.id } -> yaNoEsta
                    else -> {
                        dao.borrar(nota.id)
                        if (dao.todos().any { it.id == nota.id }) {
                            idioma.t("No pude borrar la nota.", "Non sono riuscito a cancellare la nota.", "Je n'ai pas pu effacer la note.", "I couldn't delete the note.")
                        } else idioma.t("Nota borrada.", "Nota cancellata.", "Note effacée.", "Note deleted.")
                    }
                }
            }
        )
    }
}
