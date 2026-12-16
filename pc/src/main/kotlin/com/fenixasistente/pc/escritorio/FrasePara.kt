package com.fenixasistente.pc.escritorio

/** «Fénix, para»: corta una tarea del escritorio. Vosk es español, así que vale igual en los 4 idiomas. */
val FRASE_PARA: List<String> = listOf("fénix", "para")

/** Gramática cerrada de Vosk para «Fénix, para», con palabras que compiten (como la de «Fénix, despierta»). */
val GRAMATICA_PARA: String = listOf(
    "fénix para", "fénix", "para", "parar", "pare", "felipe", "fenicio", "oye", "hoy", "[unk]",
).joinToString(",", "[", "]") { "\"$it\"" }
