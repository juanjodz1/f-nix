package com.fenixasistente.pc.navegador

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val I = RegexOption.IGNORE_CASE

/** Un sitio corto («wikipedia», «la página de la DIAN») antes de «y …». */
private const val SITIO = ".{1,40}?"

/**
 * Órdenes que siempre son para el navegador. Los juegos van aparte: «juega el América hoy?» es fútbol, no un juego,
 * así que «juega X» solo vale con «a/al» o si X lleva un número o la palabra «juego».
 */
private val REGLAS = mapOf(
    Idioma.ES to listOf(
        Regex("^usa(?:r)? (?:el )?navegador (?:para|y) .+", I),
        Regex("^(?:entra|ve|vete|ingresa|m[eé]tete) (?:a|en) $SITIO y .+", I),
        Regex("^navega (?:a|hasta|en|por) \\S.*", I),
    ),
    Idioma.IT to listOf(
        Regex("^usa (?:il )?browser per .+", I),
        Regex("^(?:vai|entra) (?:su|a|in) $SITIO e .+", I),
        Regex("^naviga (?:su|a|fino a) \\S.*", I),
    ),
    Idioma.FR to listOf(
        Regex("^utilise (?:le )?navigateur pour .+", I),
        Regex("^va (?:sur|à) $SITIO et .+", I),
        Regex("^navigue (?:sur|vers|jusqu'à) \\S.*", I),
    ),
    Idioma.EN to listOf(
        Regex("^use the browser (?:to|and) .+", I),
        Regex("^go to $SITIO and .+", I),
        Regex("^(?:browse|navigate) to \\S.*", I),
    ),
)

/** «juega a X» (con preposición) o «juega X» (X tiene que parecer un juego). */
private val JUEGO = mapOf(
    Idioma.ES to (Regex("^juega (?:a|al|a la) (?!m[uú]sica)\\S.*", I) to Regex("^juega (?!el |la |los |las |un |una )(.+)$", I)),
    Idioma.IT to (Regex("^gioca (?:a|al|alla|ad) \\S.*", I) to Regex("^gioca (?!il |la |lo |le |i |gli )(.+)$", I)),
    Idioma.FR to (Regex("^joue (?:à|au|aux) (?!la musique)\\S.*", I) to Regex("^joue (?!de |du |des |la |le |les )(.+)$", I)),
    Idioma.EN to (Regex("^play (?:a game of|the game) \\S.*", I) to Regex("^play (?!the |some |music|a song)(.+)$", I)),
)
private val PARECE_JUEGO = Regex("\\d|\\b(?:juego|gioco|jeu|game|online|en l[ií]nea)\\b", I)

private val FENIX = Regex("^f[eé]nix[,.]?\\s+", I)

/** «Usa el navegador para…», «entra a … y …», «juega 2048»: {"tarea": la frase entera}. null si no es para el navegador. */
fun atajoNavegador(texto: String, idioma: Idioma): JsonObject? {
    val t = texto.trim().replace(FENIX, "").trim()
    if (t.endsWith("?")) return null
    val frase = t.trimEnd('.', '!', ' ')
    val (conPreposicion, suelto) = JUEGO.getValue(idioma)
    val es = REGLAS.getValue(idioma).any { it.matches(frase) } ||
        conPreposicion.matches(frase) ||
        suelto.find(frase)?.groupValues?.get(1)?.let { PARECE_JUEGO.containsMatchIn(it) } == true
    return if (es) JsonObject(mapOf("tarea" to JsonPrimitive(t))) else null
}

val ATAJO_NAVEGADOR = porIdioma(::atajoNavegador)
