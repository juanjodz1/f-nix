package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.datos.NotaDao
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_NOTAS_LEIDAS = 10

private val NUMEROS = mapOf(
    "uno" to 1, "una" to 1, "primera" to 1, "primero" to 1, "dos" to 2, "segunda" to 2, "tres" to 3, "tercera" to 3,
    "cuatro" to 4, "cuarta" to 4, "cinco" to 5, "quinta" to 5, "seis" to 6, "sexta" to 6, "siete" to 7, "septima" to 7,
    "ocho" to 8, "octava" to 8, "nueve" to 9, "novena" to 9, "diez" to 10, "decima" to 10,
)

/** «3», «la tres», «primera» → número; si no hay número, null. */
fun numeroDesdeTexto(t: String): Int? {
    Regex("\\d+").find(t)?.let { return it.value.toIntOrNull() }
    return simplificar(t).split(Regex("[^a-z]+")).firstNotNullOfOrNull { NUMEROS[it] }
}

/** Quita «Fénix,» del principio y el punto final. */
internal fun limpiarOrden(t: String): String =
    t.trim().replace(Regex("^f[eé]nix[,.]?\\s+", RegexOption.IGNORE_CASE), "").trimEnd('.', '!', ' ')

private val ORDEN_ANOTAR = Regex("^(?:anota|anótame|anotame|apunta|apúntame|apuntame|toma nota de|toma nota)(?:\\s+que)?[,:]?\\s+(.+)$", RegexOption.IGNORE_CASE)

/** «Anota que debo comprar pan» → «debo comprar pan». */
fun atajoAnotar(t: String): String? {
    if ('?' in t) return null
    return ORDEN_ANOTAR.matchEntire(limpiarOrden(t))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
}

private val LEER_NOTAS = setOf(
    "leeme mis notas", "lee mis notas", "leer mis notas", "leeme las notas", "lee las notas", "que notas tengo",
    "cuales son mis notas", "mis notas", "dime mis notas", "muestrame mis notas", "que tengo anotado",
)

fun atajoLeerNotas(t: String): Boolean =
    simplificar(limpiarOrden(t)).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim() in LEER_NOTAS

private val ORDEN_BORRAR = Regex("^(?:borra|bórrame|borrame|elimina|quita)\\s+la\\s+nota\\s+(?:numero\\s+|número\\s+)?(\\S+)$", RegexOption.IGNORE_CASE)

/** «Borra la nota 2» → «2». */
fun atajoBorrarNota(t: String): String? {
    if ('?' in t) return null
    return ORDEN_BORRAR.matchEntire(limpiarOrden(t))?.groupValues?.get(1)
}

class HerramientaAnotar(private val dao: NotaDao, private val ahora: () -> Long = System::currentTimeMillis) : Herramienta {
    override val nombre = "anotar"
    override val descripcion = "Guarda una nota de texto."
    override val parametros = mapOf("texto" to "lo que hay que anotar")
    override val ejemplos = listOf("Anota que debo comprar pan" to """{"texto": "debo comprar pan"}""")
    override fun atajo(texto: String) = atajoAnotar(texto)?.let { JsonObject(mapOf("texto" to JsonPrimitive(it))) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val texto = args.texto("texto")?.trim()?.takeIf { it.isNotEmpty() } ?: return ResultadoHerramienta.Error("¿Qué anoto?")
        dao.insertar(Nota(texto = texto, creada = ahora()))
        return ResultadoHerramienta.Ok("Anotado.")
    }
}

class HerramientaLeerNotas(private val dao: NotaDao) : Herramienta {
    override val nombre = "leer_notas"
    override val descripcion = "Lee las notas guardadas. Úsala cuando el usuario pregunte qué tiene anotado o pida sus notas."
    override val ejemplos = listOf("Léeme mis notas" to "{}", "¿Qué cosas tengo apuntadas?" to "{}")
    override fun atajo(texto: String) = if (atajoLeerNotas(texto)) JsonObject(emptyMap()) else null

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val notas = dao.todos().take(MAX_NOTAS_LEIDAS)
        if (notas.isEmpty()) return ResultadoHerramienta.Ok("No tienes notas.")
        return ResultadoHerramienta.Ok(notas.mapIndexed { i, n -> "${i + 1}. ${n.texto.trimEnd('.')}." }.joinToString("\n"))
    }
}

class HerramientaBorrarNota(private val dao: NotaDao) : Herramienta {
    override val nombre = "borrar_nota"
    override val descripcion = "Borra una nota por su número (el que dice leer_notas)."
    override val parametros = mapOf("numero" to "número de la nota")
    override val ejemplos = listOf("Borra la nota 2" to """{"numero": "2"}""")
    override fun atajo(texto: String) = atajoBorrarNota(texto)?.let { JsonObject(mapOf("numero" to JsonPrimitive(it))) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val crudo = args.texto("numero") ?: return ResultadoHerramienta.Error("¿Qué nota borro? Dime su número.")
        val n = numeroDesdeTexto(crudo) ?: return ResultadoHerramienta.Error("¿Qué nota borro? Dime su número.")
        val nota = dao.todos().getOrNull(n - 1) ?: return ResultadoHerramienta.Error("No existe la nota $n.")
        val texto = nota.texto.trimEnd('.')
        return ResultadoHerramienta.Confirmar(
            AccionPendiente(resumen = "Borrar la nota $n: $texto", lectura = "¿Borro la nota $n: $texto?") {
                dao.borrar(nota.id)
                "Nota borrada."
            }
        )
    }
}
