package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Algo que Fénix puede hacer (mirar la hora, anotar, llamar…). El modelo elige cuál usar. */
interface Herramienta {
    /** Nombre exacto que usa el modelo, en minúsculas y sin espacios (p. ej. "abrir_app"). */
    val nombre: String
    /** Para qué sirve, en una frase (va en el prompt). */
    val descripcion: String
    /** Parámetros: nombre → descripción. Todos son texto. */
    val parametros: Map<String, String> get() = emptyMap()
    /** Parámetros que se pueden omitir. */
    val opcionales: Set<String> get() = emptySet()
    val necesitaInternet: Boolean get() = false
    /** Ejemplos para el modelo: frase del usuario → argumentos JSON (p. ej. "{\"expresion\": \"15*23\"}"). */
    val ejemplos: List<Pair<String, String>> get() = emptyList()
    /**
     * Órdenes tan claras que no hace falta el modelo (más rápido y sin fallos): si [texto] es una de ellas,
     * devuelve los argumentos; si no, null y decide el modelo.
     */
    fun atajo(texto: String): JsonObject? = null
    /**
     * Como [atajo], en los idiomas de [idiomas]: devuelve los argumentos y en qué idiomas coincidió la orden.
     * Por defecto, el atajo en español.
     */
    fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? =
        if (Idioma.ES in idiomas) atajo(texto)?.let { Atajo(it, setOf(Idioma.ES)) } else null
    /** Frase corta que se dice antes de ejecutar algo lento (p. ej. «Revisando tus archivos.»); null = nada. */
    fun aviso(args: JsonObject): String? = null
    suspend fun ejecutar(args: JsonObject): ResultadoHerramienta
}

/** Un atajo que coincidió: sus argumentos y los idiomas en que la orden vale. */
data class Atajo(val args: JsonObject, val idiomas: Set<Idioma>)

/**
 * Si una acción puede hacerse sin el «sí». Solo vale cuando el usuario dio la orden directamente y no hay texto
 * ajeno en la conversación; si no, se pregunta siempre.
 */
enum class SinPreguntar {
    /** Siempre pide el «sí» (lo de siempre). */
    NUNCA,
    /** Se hace en el acto y Fénix dice lo que hizo. */
    AL_MOMENTO,
    /** Fénix dice el aviso y espera 10 s: cualquier palabra oída o el botón de cancelar la paran. */
    CON_AVISO,
}

/**
 * Una acción hacia fuera (llamar, enviar, borrar) que espera el «sí» del usuario.
 * @param siguiente tras hacerla, otra acción que también espera un «sí» (p. ej. un segundo permiso
 *   dentro de la misma tarea del navegador); null = ninguna. Las encadenadas siempre preguntan.
 * @param alCancelar se llama si el usuario dice que no (o no dice nada).
 * @param sinPreguntar si puede hacerse sin el «sí» (ver [SinPreguntar]); por defecto, nunca.
 * @param aviso la frase que se dice antes de los 10 s para cancelar; obligatoria con [SinPreguntar.CON_AVISO]
 *   (sin ella, se pregunta).
 * @param ajeno true si el resumen lo escribió otro (Claude, una lista leída del disco): como un resultado ajeno, marca
 *   la conversación y mientras siga en ella nada se hace sin el «sí». Por defecto, no.
 */
data class AccionPendiente(
    val resumen: String,
    val lectura: String,
    val siguiente: suspend () -> AccionPendiente? = { null },
    val alCancelar: suspend () -> Unit = {},
    val sinPreguntar: SinPreguntar = SinPreguntar.NUNCA,
    val aviso: String? = null,
    val ajeno: Boolean = false,
    val ejecutar: suspend () -> String,
)

sealed interface ResultadoHerramienta {
    /**
     * @param externo true si el texto viene de internet u otra fuente no confiable (el modelo lo resume).
     * @param ajeno true si el texto no lo dijo el usuario (resúmenes, pantalla, notas, títulos…): se dice tal cual,
     *   pero mientras siga en la conversación nada se hace sin el «sí». [externo] también cuenta como ajeno.
     */
    data class Ok(val texto: String, val externo: Boolean = false, val ajeno: Boolean = false) : ResultadoHerramienta
    data class Confirmar(val accion: AccionPendiente) : ResultadoHerramienta
    data class Error(val mensaje: String) : ResultadoHerramienta
}

/** Lee un argumento de texto (o null si no vino o está vacío). */
fun JsonObject.texto(clave: String): String? =
    this[clave]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
