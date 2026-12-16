package com.fenixasistente.pc.escritorio

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val I = RegexOption.IGNORE_CASE

/** Solo con «para/per/pour/to» y una tarea detrás: «abre el escritorio» o «apaga el PC» no son para Claude. */
private val REGLAS = mapOf(
    Idioma.ES to listOf(
        Regex("^(?:usa|usar|utiliza|utilizar) (?:el |la |mi )?(?:escritorio|pc|computador|computadora|ordenador),? (?:para|y|e) .+", I),
        Regex("^hazlo en (?:el |la |mi )?(?:escritorio|pc|computador|computadora|ordenador)[:,]? .+", I),
    ),
    Idioma.IT to listOf(Regex("^usa (?:il |il mio )?(?:desktop|computer|pc),? per .+", I)),
    Idioma.FR to listOf(Regex("^utilise (?:le bureau|l'ordinateur|l’ordinateur|le pc|mon bureau|mon ordinateur|mon pc),? pour .+", I)),
    Idioma.EN to listOf(Regex("^use (?:the|my) (?:desktop|computer|pc),? (?:to|and) .+", I)),
)

private val FENIX = Regex("^f[eé]nix[,.]?\\s+", I)

/** «Usa el escritorio para…»: {"tarea": la frase entera}. null si no es para el escritorio. */
fun atajoEscritorio(texto: String, idioma: Idioma): JsonObject? {
    val t = texto.trim().replace(FENIX, "").trim()
    if (t.endsWith("?")) return null
    val frase = t.trimEnd('.', '!', ' ')
    return if (REGLAS.getValue(idioma).any { it.matches(frase) }) JsonObject(mapOf("tarea" to JsonPrimitive(t))) else null
}

val ATAJO_ESCRITORIO = porIdioma(::atajoEscritorio)
