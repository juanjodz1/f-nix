package com.fenixasistente.app.idioma

/**
 * Prueba un atajo en cada idioma de [idiomas] que tenga versión en [porIdioma]. Devuelve el valor del primero que
 * coincide (en el orden de [Idioma]) y todos los idiomas que coincidieron; null si ninguno.
 */
fun <T : Any> coincidir(texto: String, idiomas: Set<Idioma>, porIdioma: Map<Idioma, (String) -> T?>): Pair<T, Set<Idioma>>? {
    var valor: T? = null
    val cuales = mutableSetOf<Idioma>()
    for (i in Idioma.entries) {
        if (i !in idiomas) continue
        val v = porIdioma[i]?.invoke(texto) ?: continue
        if (valor == null) valor = v
        cuales += i
    }
    return valor?.let { it to cuales }
}

/** Un mapa idioma → atajo a partir de una función que recibe el idioma (para [coincidir]). */
fun <T : Any> porIdioma(f: (String, Idioma) -> T?): Map<Idioma, (String) -> T?> =
    Idioma.entries.associateWith { i -> { t: String -> f(t, i) } }
