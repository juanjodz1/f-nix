package com.fenixasistente.pc.sistema

/**
 * Comandos de mentira para las pruebas: la clave es el comando con sus argumentos unidos por espacios.
 * Lo que no está registrado responde como si el programa no existiera (código 127).
 */
class ComandosFalsos(respuestas: Map<String, Salida> = emptyMap()) : Comandos {
    val respuestas = respuestas.toMutableMap()
    val llamadas = mutableListOf<List<String>>()
    override suspend fun correr(vararg args: String): Salida {
        llamadas += args.toList()
        return respuestas[args.joinToString(" ")] ?: Salida(127, "")
    }
}

fun ok(texto: String = "") = Salida(0, texto)
