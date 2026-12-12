package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.elegir

import kotlinx.serialization.json.JsonObject
import kotlin.math.pow
import kotlin.math.round

/**
 * Calculadora segura: analiza la expresión a mano (descenso recursivo), nunca ejecuta código.
 * Entiende + - * / ^ %, paréntesis, decimales con punto o coma y palabras («más», «por», «entre»…).
 */
object Calculadora {
    fun evaluar(expr: String): Double {
        val t = normalizar(expr)
        require(t.isNotEmpty()) { "No pude calcular eso." }
        val p = Analizador(t)
        val r = p.expresion()
        require(p.fin()) { "No pude calcular eso." }
        require(r.isFinite()) { "No pude calcular eso." }
        return r
    }

    /** 345.0 → "345"; 2.5 → "2,5" (en inglés "2.5"); redondeado a 6 decimales. */
    fun formatear(x: Double, idioma: Idioma = Idioma.ES): String {
        val r = round(x * 1e6) / 1e6
        if (r == round(r)) return r.toLong().toString()
        val t = "%.6f".format(java.util.Locale.ROOT, r).trimEnd('0').trimEnd('.')
        return if (idioma == Idioma.EN) t else t.replace('.', ',')
    }

    /** "15*23" → "15 por 23", para decirlo en voz alta (en [idioma]). */
    fun enPalabras(expr: String, idioma: Idioma = Idioma.ES): String {
        val por = idioma.elegir(" por ", " per ", " fois ", " times ")
        return expr
            .replace("*", por).replace("×", por).replace("/", idioma.elegir(" entre ", " diviso ", " divisé par ", " divided by "))
            .replace("^", idioma.elegir(" elevado a ", " elevato a ", " puissance ", " to the power of "))
            .replace("+", idioma.elegir(" más ", " più ", " plus ", " plus "))
            .replace(Regex("(?<=[\\d)\\s])-"), idioma.elegir(" menos ", " meno ", " moins ", " minus "))
            .replace("%", idioma.elegir(" por ciento", " per cento", " pour cent", " percent"))
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun normalizar(expr: String): String {
        var s = " " + expr.lowercase().replace('×', '*').replace('÷', '/').replace('x', '*') + " "
        val palabras = listOf(
            "por ciento" to "%", "elevado a la" to "^", "elevado a" to "^", "al cuadrado" to "^2", "al cubo" to "^3",
            "dividido entre" to "/", "dividido por" to "/", "multiplicado por" to "*",
            "entre" to "/", "por" to "*", "más" to "+", "mas" to "+", "menos" to "-",
        )
        for ((p, r) in palabras) s = s.replace(Regex("(?<=\\s|\\d)$p(?=\\s|\\d)"), r)
        s = s.replace(Regex("%\\s*de\\b"), "%*")
        s = s.replace(Regex("(?<=\\d),(?=\\d)"), ".")
        return s.replace(Regex("\\s+"), "")
    }

    private class Analizador(private val s: String) {
        private var i = 0
        fun fin() = i == s.length
        private fun mirar() = if (i < s.length) s[i] else '\u0000'

        fun expresion(): Double {
            var v = termino()
            while (mirar() == '+' || mirar() == '-') {
                val op = s[i++]
                val d = termino()
                v = if (op == '+') v + d else v - d
            }
            return v
        }

        private fun termino(): Double {
            var v = potencia()
            while (mirar() == '*' || mirar() == '/') {
                val op = s[i++]
                val d = potencia()
                if (op == '/') require(d != 0.0) { DIVIDIR_ENTRE_CERO }
                v = if (op == '*') v * d else v / d
            }
            return v
        }

        private fun potencia(): Double {
            val base = unario()
            if (mirar() == '^') { i++; return base.pow(potencia()) }
            return base
        }

        private fun unario(): Double {
            if (mirar() == '-') { i++; return -unario() }
            if (mirar() == '+') { i++; return unario() }
            var v = primario()
            while (mirar() == '%') { i++; v /= 100.0 }
            return v
        }

        private fun primario(): Double {
            if (mirar() == '(') {
                i++
                val v = expresion()
                require(mirar() == ')') { "No pude calcular eso." }
                i++
                return v
            }
            val inicio = i
            while (mirar().isDigit() || mirar() == '.') i++
            require(i > inicio) { "No pude calcular eso." }
            return s.substring(inicio, i).toDoubleOrNull() ?: throw IllegalArgumentException("No pude calcular eso.")
        }
    }
}

private const val DIVIDIR_ENTRE_CERO = "No se puede dividir entre cero."

class HerramientaCalcular(private val idioma: IdiomaActual = IdiomaActual()) : Herramienta {
    override val nombre = "calcular"
    override val descripcion = "Hace cuentas exactas (sumas, restas, multiplicaciones, divisiones, potencias, porcentajes)."
    override val parametros = mapOf("expresion" to "la operación, p. ej. 15*23 o 20% de 150")
    override val ejemplos = listOf(
        "¿Cuánto es 12 por 7?" to """{"expresion": "12*7"}""",
        "¿Cuánto es el 15 por ciento de 80?" to """{"expresion": "15% de 80"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val expr = args.texto("expresion") ?: return ResultadoHerramienta.Error(idioma.t("¿Qué cuenta quieres que haga?",
            "Che conto vuoi che faccia?", "Quel calcul veux-tu que je fasse ?", "What calculation do you want me to do?"))
        val i = idioma.valor
        return try {
            val resultado = Calculadora.formatear(Calculadora.evaluar(expr), i)
            val es = idioma.t("es", "fa", "font", "is")
            ResultadoHerramienta.Ok("${Calculadora.enPalabras(expr, i)} $es $resultado.")
        } catch (e: IllegalArgumentException) {
            ResultadoHerramienta.Error(
                if (e.message == DIVIDIR_ENTRE_CERO) idioma.t(DIVIDIR_ENTRE_CERO, "Non si può dividere per zero.",
                    "On ne peut pas diviser par zéro.", "You can't divide by zero.")
                else idioma.t("No pude calcular eso.", "Non sono riuscito a calcolarlo.", "Je n'ai pas pu calculer ça.", "I couldn't calculate that."),
            )
        }
    }
}
