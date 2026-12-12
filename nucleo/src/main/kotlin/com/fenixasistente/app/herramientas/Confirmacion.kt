package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.elegir

/** Reglas para aceptar una acción irreversible por voz. */
object Confirmaciones {
    private val SI = mapOf(
        Idioma.ES to setOf("si", "si claro", "claro que si", "confirmo", "dale", "hazlo", "si hazlo", "si dale", "si por favor"),
        Idioma.EN to setOf("yes", "yeah", "yes please", "yes do it", "do it", "go ahead", "sure", "confirm", "i confirm"),
        Idioma.FR to setOf("oui", "oui vas y", "vas y", "d accord", "je confirme", "oui s il te plait", "ouais"),
        Idioma.IT to setOf("si", "certo", "vai", "fallo", "confermo", "si grazie", "si fallo"),
    )

    /**
     * Solo un «sí» sin peros: el texto completo, sin signos ni tildes, tiene que ser una de las frases de [SI] de
     * alguno de los idiomas [aceptados] (por defecto, solo español).
     */
    fun esSiClaro(texto: String, aceptados: Set<Idioma> = setOf(Idioma.ES)): Boolean {
        val t = simplificar(texto).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        return aceptados.any { t in SI.getValue(it) }
    }

    /** Para leer un número en voz alta: «+57 300 123» → «más 5 7 3 0 0 1 2 3». */
    fun numeroEnVoz(numero: String, idioma: Idioma = Idioma.ES): String {
        val mas = idioma.elegir("más", "più", "plus", "plus")
        return numero.mapNotNull { ch -> when { ch == '+' -> mas; ch.isDigit() -> ch.toString(); else -> null } }.joinToString(" ")
    }
}
