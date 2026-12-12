package com.fenixasistente.app.idioma

import com.fenixasistente.app.herramientas.simplificar

/** Adivina el idioma de un texto escrito por sus palabras más comunes (sin tildes). Si no está claro, null. */
object DetectorTexto {
    private val PALABRAS = mapOf(
        Idioma.ES to setOf("el", "la", "los", "las", "que", "es", "de", "en", "por", "hoy", "mi", "hace", "un", "una",
            "del", "con", "para", "como", "y", "me", "lo", "esta", "tengo", "puedes", "le", "les", "se", "su", "al", "no",
            "pero", "a", "muy", "dije"),
        Idioma.IT to setOf("il", "che", "e", "sono", "non", "di", "oggi", "fa", "mi", "per", "gli", "della", "del",
            "una", "lo", "ho", "sei", "questo", "come", "puoi", "nel", "a", "se", "no"),
        Idioma.FR to setOf("le", "la", "les", "est", "que", "quel", "quelle", "tu", "je", "et", "des", "du", "il",
            "fait", "aujourd", "hui", "pas", "une", "un", "mes", "mon", "ce", "peux", "dans"),
        Idioma.EN to setOf("the", "is", "are", "what", "you", "and", "of", "to", "in", "it", "my", "please", "how",
            "this", "that", "do", "can", "me", "i", "like", "today", "with"),
    )

    fun detectar(texto: String, aceptados: Set<Idioma>): Idioma? {
        val palabras = simplificar(texto).split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        if (palabras.size < 3) return null
        // Solo cuentan las palabras de un único idioma: «la», «que», «le» son a la vez español y francés.
        val listas = aceptados.filter { it in PALABRAS }
        val propias = listas.associateWith { i -> PALABRAS.getValue(i).filter { p -> listas.none { o -> o != i && p in PALABRAS.getValue(o) } }.toSet() }
        val cuentas = listas
            .map { i -> i to palabras.count { it in propias.getValue(i) } }
            .sortedByDescending { it.second }
        val primero = cuentas.firstOrNull() ?: return null
        val segundo = cuentas.getOrNull(1)?.second ?: 0
        return if (primero.second >= 2 && primero.second - segundo >= 2) primero.first else null
    }
}
