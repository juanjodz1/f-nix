package com.fenixasistente.app.idioma

import java.util.Locale

/**
 * Los idiomas en que Fénix entiende y responde. El orden es el de preferencia cuando una frase vale en varios.
 * @param codigo el de Whisper y Piper; @param nombre en español, para el modelo; @param whisper el nombre completo
 * que devuelve whisper.cpp; @param locale para fechas y números dichos.
 */
enum class Idioma(val codigo: String, val nombre: String, val whisper: String, val locale: Locale) {
    ES("es", "español", "spanish", Locale.forLanguageTag("es-CO")),
    IT("it", "italiano", "italian", Locale.forLanguageTag("it-IT")),
    FR("fr", "francés", "french", Locale.forLanguageTag("fr-FR")),
    EN("en", "inglés", "english", Locale.forLanguageTag("en-US")),
}

/** La versión de una frase en este idioma. */
fun Idioma.elegir(es: String, it: String, fr: String, en: String): String = when (this) {
    Idioma.ES -> es
    Idioma.IT -> it
    Idioma.FR -> fr
    Idioma.EN -> en
}

/**
 * El idioma en que Fénix habla ahora, compartido por la conversación, el asistente, las herramientas y la voz.
 * Por defecto solo acepta español (Android); el PC acepta los cuatro.
 */
class IdiomaActual(val aceptados: Set<Idioma> = setOf(Idioma.ES)) {
    @Volatile var valor: Idioma = Idioma.ES
    /**
     * El idioma que se oyó (o leyó) en la frase de este turno, aunque fuera muy corta para cambiar [valor].
     * Sirve para desempatar un atajo que coincide en varios idiomas («pause» es francés e inglés).
     */
    @Volatile var oido: Idioma? = null
    val multilingue: Boolean get() = aceptados.size > 1

    /** La frase en el idioma actual. */
    fun t(es: String, it: String, fr: String, en: String): String = valor.elegir(es, it, fr, en)
}
