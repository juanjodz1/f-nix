package com.fenixasistente.app.idioma

import com.fenixasistente.app.herramientas.simplificar

/** Adivina el idioma de un texto escrito por sus palabras más comunes (sin tildes). Si no está claro, null. */
object DetectorTexto {
    private val PALABRAS = mapOf(
        Idioma.ES to setOf("el", "la", "los", "las", "que", "es", "de", "en", "por", "hoy", "mi", "hace", "un", "una",
            "del", "con", "para", "como", "y", "me", "lo", "esta", "tengo", "puedes"),
        Idioma.IT to setOf("il", "che", "e", "sono", "non", "di", "oggi", "fa", "mi", "per", "gli", "della", "del",
            "una", "lo", "ho", "sei", "questo", "come", "puoi", "nel"),
        Idioma.FR to setOf("le", "la", "les", "est", "que", "quel", "quelle", "tu", "je", "et", "des", "du", "il",
            "fait", "aujourd", "hui", "pas", "une", "un", "mes", "mon", "ce", "peux", "dans"),
        Idioma.EN to setOf("the", "is", "are", "what", "you", "and", "of", "to", "in", "it", "my", "please", "how",
            "this", "that", "do", "can", "me", "i", "like", "today", "with"),
    )

    fun detectar(texto: String, aceptados: Set<Idioma>): Idioma? {
        val palabras = simplificar(texto).split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        if (palabras.size < 3) return null
        val cuentas = aceptados.filter { it in PALABRAS }
            .map { i -> i to palabras.count { it in PALABRAS.getValue(i) } }
            .sortedByDescending { it.second }
        val primero = cuentas.firstOrNull() ?: return null
        val segundo = cuentas.getOrNull(1)?.second ?: 0
        return if (primero.second >= 2 && primero.second - segundo >= 2) primero.first else null
    }
}
