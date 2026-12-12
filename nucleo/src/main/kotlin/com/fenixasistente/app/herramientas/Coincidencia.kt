package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import java.text.Normalizer

/** Quita tildes, mayúsculas y espacios extra: «Cámara» → «camara». */
fun simplificar(t: String): String =
    Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().trim().replace(Regex("\\s+"), " ")

/**
 * Elige la app cuyo nombre encaja mejor: nombre exacto > empieza por > contiene.
 * @param apps pares (nombre visible, paquete).
 */
fun mejorCoincidencia(nombre: String, apps: List<Pair<String, String>>): String? {
    val q = simplificar(nombre).removePrefix("la ").removePrefix("el ").removePrefix("app de ").removePrefix("aplicacion de ")
        .removePrefix("la app de ").trim()
    if (q.isEmpty()) return null
    val s = apps.map { simplificar(it.first) to it.second }
    return s.firstOrNull { it.first == q }?.second
        ?: s.filter { it.first.startsWith(q) }.minByOrNull { it.first.length }?.second
        ?: s.filter { q in it.first }.minByOrNull { it.first.length }?.second
        ?: s.filter { it.first in q && it.first.length >= 3 }.maxByOrNull { it.first.length }?.second
}

private val ORDEN_ABRIR = mapOf(
    Idioma.ES to Regex("^(?:f[eé]nix )?(?:abre|abreme|abrir|abri|abra|lanza|inicia) (?:(?:la|el) )?(?:(?:app|aplicacion) (?:de )?)?(.+?)(?: por favor)?$"),
    Idioma.EN to Regex("^(?:fenix )?(?:open|launch|start|run) (?:the )?(?:(?:app|application) )?(.+?)(?: app)?(?: please)?$"),
    Idioma.FR to Regex("^(?:fenix )?(?:ouvre|ouvrir|lance|lancer|demarre) (?:(?:le|la|l) )?(?:(?:appli|application|app) )?(.+?)(?: s il te plait| stp)?$"),
    Idioma.IT to Regex("^(?:fenix )?(?:apri|aprimi|avvia|lancia) (?:(?:il|la|lo|l) )?(?:(?:app|applicazione) )?(.+?)(?: per favore)?$"),
)
private val Y = mapOf(Idioma.ES to "y", Idioma.EN to "and", Idioma.FR to "et", Idioma.IT to "e")

/** «Abre la cámara» → «camara». Preguntas, frases largas o con varias órdenes → null (decide el modelo). */
fun atajoAbrirApp(t: String, idioma: Idioma = Idioma.ES): String? {
    if ('?' in t) return null
    val s = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    val app = ORDEN_ABRIR.getValue(idioma).matchEntire(s)?.groupValues?.get(1)?.trim() ?: return null
    val palabras = app.split(" ")
    return if (app.isEmpty() || palabras.size > 3 || Y.getValue(idioma) in palabras) null else app
}
