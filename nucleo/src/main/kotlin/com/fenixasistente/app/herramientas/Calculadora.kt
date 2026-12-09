package com.fenixasistente.app.herramientas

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

    /** 345.0 → "345"; 2.5 → "2,5"; redondeado a 6 decimales. */
    fun formatear(x: Double): String {
        val r = round(x * 1e6) / 1e6
        if (r == round(r)) return r.toLong().toString()
        return "%.6f".format(java.util.Locale.ROOT, r).trimEnd('0').trimEnd('.').replace('.', ',')
    }

    /** "15*23" → "15 por 23", para decirlo en voz alta. */
    fun enPalabras(expr: String): String = expr
        .replace("*", " por ").replace("×", " por ").replace("/", " entre ").replace("^", " elevado a ")
        .replace("+", " más ").replace(Regex("(?<=[\\d)\\s])-"), " menos ").replace("%", " por ciento")
        .replace(Regex("\\s+"), " ").trim()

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
                if (op == '/') require(d != 0.0) { "No se puede dividir entre cero." }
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

class HerramientaCalcular : Herramienta {
    override val nombre = "calcular"
    override val descripcion = "Hace cuentas exactas (sumas, restas, multiplicaciones, divisiones, potencias, porcentajes)."
    override val parametros = mapOf("expresion" to "la operación, p. ej. 15*23 o 20% de 150")
    override val ejemplos = listOf(
        "¿Cuánto es 12 por 7?" to """{"expresion": "12*7"}""",
        "¿Cuánto es el 15 por ciento de 80?" to """{"expresion": "15% de 80"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val expr = args.texto("expresion") ?: return ResultadoHerramienta.Error("¿Qué cuenta quieres que haga?")
        return try {
            ResultadoHerramienta.Ok("${Calculadora.enPalabras(expr)} es ${Calculadora.formatear(Calculadora.evaluar(expr))}.")
        } catch (e: IllegalArgumentException) {
            ResultadoHerramienta.Error(e.message ?: "No pude calcular eso.")
        }
    }
}
