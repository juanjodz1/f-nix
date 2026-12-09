package com.fenixasistente.app.activacion

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Algo que oye «Fénix, despierta». Se puede cambiar Vosk por otro detector sin tocar el resto. */
interface DetectorFrase {
    fun empezar()
    fun parar()
    /** Emite cada vez que oye la frase. */
    val detecciones: Flow<Unit>
}

/** De dónde sale el audio (16 kHz, mono, 16 bits). Devuelve cuántas muestras leyó. */
fun interface FuenteAudio {
    suspend fun leer(buffer: ShortArray): Int
}

/**
 * Qué tan seguro tiene que estar Vosk de cada palabra.
 * Medido en el PC con voz sintética: «fénix despierta» sale con 0,95–1,0 por palabra; «Félix, despierta» dicho rápido
 * puede pasar (riesgo aceptado). Se ajusta con los contadores en el teléfono.
 */
enum class Sensibilidad(val umbral: Float) { BAJA(0.95f), MEDIA(0.9f), ALTA(0.75f) }

/** La frase que despierta a Fénix, palabra por palabra (tal como las escribe Vosk). */
val FRASE: List<String> = listOf("fénix", "despierta")

/**
 * Gramática cerrada de Vosk: la frase y palabras que suenan parecido. Sin las que compiten, Vosk «fuerza» cualquier
 * cosa a la frase. «félix» NO va: con ella el modelo pequeño ya no reconoce «fénix» (las confunde; medido en el PC).
 * «[unk]» recoge todo lo demás.
 */
val GRAMATICA: String = listOf(
    "fénix despierta", "fénix", "despierta", "despierto", "felipe", "fenicio", "oye", "hoy", "[unk]",
).joinToString(",", "[", "]") { "\"$it\"" }

/** Decide, a partir del resultado JSON de Vosk, si se dijo la frase con suficiente seguridad. */
class AceptadorFrase(private val frase: List<String>, var umbral: Float) {
    fun acepta(jsonVosk: String): Boolean {
        val palabras = runCatching {
            Json.parseToJsonElement(jsonVosk).jsonObject["result"]?.jsonArray?.map {
                val o = it.jsonObject
                o.getValue("word").jsonPrimitive.content to (o["conf"]?.jsonPrimitive?.doubleOrNull ?: 0.0)
            }
        }.getOrNull() ?: return false
        // La frase tiene que aparecer seguida (en cualquier parte: «[unk] fénix despierta» vale) y con cada palabra segura.
        return (0..palabras.size - frase.size).any { i ->
            frase.indices.all { j -> palabras[i + j].first == frase[j] && palabras[i + j].second >= umbral }
        }
    }
}
