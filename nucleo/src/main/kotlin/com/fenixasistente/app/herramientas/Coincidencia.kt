package com.fenixasistente.app.herramientas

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

private val ORDEN_ABRIR = Regex("^(?:f[eé]nix )?(?:abre|abreme|abrir|abri|abra|lanza|inicia) (?:(?:la|el) )?(?:(?:app|aplicacion) (?:de )?)?(.+?)(?: por favor)?$")

/** «Abre la cámara» → «camara». Preguntas, frases largas o con varias órdenes → null (decide el modelo). */
fun atajoAbrirApp(t: String): String? {
    if ('?' in t) return null
    val s = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    val app = ORDEN_ABRIR.matchEntire(s)?.groupValues?.get(1)?.trim() ?: return null
    val palabras = app.split(" ")
    return if (app.isEmpty() || palabras.size > 3 || "y" in palabras) null else app
}
