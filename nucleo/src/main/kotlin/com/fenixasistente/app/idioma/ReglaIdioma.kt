package com.fenixasistente.app.idioma

/** Cuándo una frase dicha cambia el idioma de Fénix. */
object ReglaIdioma {
    private const val MIN_PALABRAS = 3

    /**
     * Idioma del turno: el detectado si es aceptado y la frase tiene al menos 3 palabras; si no, el actual
     * (así «ok», «sí» o un nombre suelto no hacen saltar de idioma).
     */
    fun deTurno(actual: Idioma, detectado: Idioma?, texto: String, aceptados: Set<Idioma>): Idioma {
        if (detectado == null || detectado !in aceptados) return actual
        val palabras = texto.trim().split(Regex("\\s+")).count { p -> p.any { it.isLetter() } }
        return if (palabras >= MIN_PALABRAS) detectado else actual
    }
}
