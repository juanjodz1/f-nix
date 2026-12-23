package com.fenixasistente.app.panel

import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.idioma.Idioma

private val ABRIR = mapOf(
    Idioma.ES to Regex("^(?:abre|abreme|abrir|muestrame|ensename) (?:mi|el) panel(?: de juan)?(?: por favor)?$"),
    Idioma.IT to Regex("^(?:apri|aprimi|mostrami) (?:il mio|il) pannello(?: per favore)?$"),
    Idioma.FR to Regex("^(?:ouvre|montre moi) (?:mon|le) (?:panneau|tableau de bord)(?: s il te plait)?$"),
    Idioma.EN to Regex("^(?:open|show me) (?:my|the) (?:panel|dashboard)(?: please)?$"),
)

private val HOY = mapOf(
    Idioma.ES to Regex("^(?:que tengo (?:para )?hoy|que tengo que hacer hoy|que hay (?:en )?(?:mi|el) panel|que dice (?:mi|el) panel|" +
        "(?:lee|leeme) (?:mi|el) panel|(?:dame |lee |leeme )?(?:mi|el) resumen (?:del dia|de hoy))(?: por favor)?$"),
    Idioma.IT to Regex("^(?:che cosa ho|cosa ho|cosa devo fare) oggi$|^(?:cosa dice|leggi|leggimi) il (?:mio )?pannello$"),
    Idioma.FR to Regex("^(?:qu est ce que j ai|j ai quoi|qu ai je)(?: a faire)? aujourd hui$|^(?:que dit|lis|lis moi) (?:mon|le) panneau$"),
    Idioma.EN to Regex("^what do i have (?:for )?today$|^what s on (?:my|the) (?:panel|dashboard)$|^read (?:me )?(?:my|the) (?:panel|dashboard)$"),
)

/** Igual que en el PC: sin tildes, sin signos y sin el «Fénix» del principio. */
private fun normalizar(t: String) =
    simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim().removePrefix("fenix ")

/**
 * «Abre mi panel» → "abrir"; «¿qué tengo hoy?» → "hoy"; otra cosa → null. Lo comparten el PC y el teléfono para que
 * entiendan lo mismo («pregúntale a …» es solo del PC: sus agentes dependen de Claude Code).
 */
fun atajoPanelBasico(texto: String, idioma: Idioma): String? {
    val s = normalizar(texto)
    return when {
        ABRIR.getValue(idioma).matches(s) -> "abrir"
        HOY.getValue(idioma).matches(s) -> "hoy"
        else -> null
    }
}
