package com.fenixasistente.pc.ventanas

import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle

/**
 * Dónde va el globo: encima de la bolita y alineado a su borde derecho; si no cabe encima, debajo.
 * Nunca se sale de [pantalla].
 */
fun posicionGlobo(bolita: Rectangle, globo: Dimension, pantalla: Rectangle, separacion: Int = 8): Point {
    val x = bolita.x + bolita.width - globo.width
    val arriba = bolita.y - globo.height - separacion
    val y = if (arriba >= pantalla.y) arriba else bolita.y + bolita.height + separacion
    return Point(
        x.coerceIn(pantalla.x, maxOf(pantalla.x, pantalla.x + pantalla.width - globo.width)),
        y.coerceIn(pantalla.y, maxOf(pantalla.y, pantalla.y + pantalla.height - globo.height)),
    )
}
