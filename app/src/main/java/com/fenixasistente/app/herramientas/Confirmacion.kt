package com.fenixasistente.app.herramientas

/** Reglas para aceptar una acción irreversible por voz. */
object Confirmaciones {
    private val SI = setOf("si", "si claro", "claro que si", "confirmo", "dale", "hazlo", "si hazlo", "si dale", "si por favor")

    /** Solo un «sí» sin peros: el texto completo, sin signos ni tildes, tiene que ser una de las frases de [SI]. */
    fun esSiClaro(texto: String): Boolean =
        simplificar(texto).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim() in SI

    /** Para leer un número en voz alta: «+57 300 123» → «más 5 7 3 0 0 1 2 3». */
    fun numeroEnVoz(numero: String): String =
        numero.mapNotNull { ch -> when { ch == '+' -> "más"; ch.isDigit() -> ch.toString(); else -> null } }.joinToString(" ")
}
