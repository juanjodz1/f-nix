package com.fenixasistente.app.panel

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

/** Qué pasó al pedir la pantalla: se ve, quedó pedida con Fénix en segundo plano, o el teléfono está bloqueado. */
enum class Apertura { VISIBLE, EN_SEGUNDO_PLANO, BLOQUEADO }

private val ATAJO = porIdioma { t, i -> atajoPanelBasico(t, i)?.let { JsonObject(mapOf("accion" to JsonPrimitive(it))) } }

/**
 * «Mi panel» por voz en el teléfono: «¿qué tengo hoy?» lee PARA LEER y «abre mi panel» abre la pantalla.
 * Sin agentes: en el PC dependen de Claude Code. Solo lee; nada se hace hacia fuera.
 * @param abrirPantalla pide la pantalla «Mi panel»; Android puede no dejar abrirla desde segundo plano, así que solo
 *   [Apertura.VISIBLE] permite decir que ya se ve.
 */
class HerramientaPanelMovil(
    private val repo: RepositorioPanel,
    private val abrirPantalla: () -> Apertura,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "panel"
    override val descripcion = "El panel del día del usuario: abrir la pantalla «Mi panel» o leer qué tiene hoy."
    override val parametros = mapOf("accion" to "abrir o hoy")
    override val ejemplos = listOf("¿Qué tengo hoy?" to """{"accion": "hoy"}""", "Abre mi panel" to """{"accion": "abrir"}""")

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) = coincidir(texto, idiomas, ATAJO)?.let { (v, i) -> Atajo(v, i) }

    private fun comoActivar() = idioma.t(
        "«Mi panel» está apagado. Se activa en Ajustes, en la sección Mi panel, con tu correo y una contraseña de aplicación de Google.",
        "«Il mio pannello» è spento. Si attiva in Impostazioni, sezione Mi panel, con la tua email e una password per le app di Google.",
        "« Mon panneau » est désactivé. Il s'active dans Réglages, section Mi panel, avec ton e-mail et un mot de passe d'application Google.",
        "\"My panel\" is off. Turn it on in Settings, in the Mi panel section, with your email and a Google app password.",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta =
        if (args.texto("accion") == "abrir") abrir() else leerHoy()

    private fun abrir(): ResultadoHerramienta {
        val a = abrirPantalla()
        return when {
            !repo.cuentaActiva() -> ResultadoHerramienta.Ok(comoActivar())
            a == Apertura.VISIBLE -> ResultadoHerramienta.Ok(idioma.t("Aquí está tu panel.", "Ecco il tuo pannello.", "Voici ton panneau.", "Here's your panel."))
            a == Apertura.EN_SEGUNDO_PLANO -> ResultadoHerramienta.Ok(idioma.t("Te lo dejé listo: abre Fénix para verlo.",
                "Te l'ho preparato: apri Fénix per vederlo.", "Je te l'ai préparé : ouvre Fénix pour le voir.",
                "It's ready for you: open Fénix to see it."))
            else -> ResultadoHerramienta.Ok(idioma.t("Te lo dejé abierto en Fénix: desbloquea el teléfono para verlo.",
                "L'ho lasciato aperto in Fénix: sblocca il telefono per vederlo.",
                "Je l'ai laissé ouvert dans Fénix : déverrouille le téléphone pour le voir.",
                "I left it open in Fénix: unlock your phone to see it."))
        }
    }

    private suspend fun leerHoy(): ResultadoHerramienta = when (val e = repo.actualizar()) {
        EstadoPanel.SinCuenta -> ResultadoHerramienta.Error(comoActivar())
        is EstadoPanel.Hoy -> ResultadoHerramienta.Ok(e.panel.leer, ajeno = true)
        is EstadoPanel.Viejo -> ResultadoHerramienta.Ok(motivoBreve(e.motivo) + notaFecha(e.panel.fecha) + e.panel.leer, ajeno = true)
        is EstadoPanel.Nada -> ResultadoHerramienta.Error(when (e.motivo) {
            Motivo.CLAVE_RECHAZADA -> idioma.t(
                "Gmail no aceptó la contraseña de aplicación. Revísala en Ajustes, en Mi panel.",
                "Gmail non ha accettato la password per le app. Controllala in Impostazioni, in Mi panel.",
                "Gmail n'a pas accepté le mot de passe d'application. Vérifie-le dans Réglages, dans Mi panel.",
                "Gmail didn't accept the app password. Check it in Settings, under Mi panel.")
            Motivo.SIN_RED -> idioma.t(
                "No pude leer tu panel: no hay internet y todavía no tengo una copia guardada.",
                "Non sono riuscito a leggere il tuo pannello: non c'è internet e non ho ancora una copia salvata.",
                "Je n'ai pas pu lire ton panneau : pas d'internet et je n'ai pas encore de copie.",
                "I couldn't read your panel: there's no internet and I don't have a saved copy yet.")
            else -> idioma.t(
                "No encontré el borrador del panel en tu Gmail.",
                "Non ho trovato la bozza del pannello nel tuo Gmail.",
                "Je n'ai pas trouvé le brouillon du panneau dans ton Gmail.",
                "I couldn't find the panel draft in your Gmail.")
        })
    }

    /** Por qué no hay panel nuevo, en una frase corta; "" si solo es que la tarea no ha dejado el de hoy. */
    private fun motivoBreve(m: Motivo): String = when (m) {
        Motivo.SIN_RED -> idioma.t("No hay internet. ", "Non c'è internet. ", "Pas d'internet. ", "There's no internet. ")
        Motivo.CLAVE_RECHAZADA -> idioma.t("Gmail no aceptó la contraseña de aplicación. ", "Gmail non ha accettato la password per le app. ",
            "Gmail n'a pas accepté le mot de passe d'application. ", "Gmail didn't accept the app password. ")
        else -> ""
    }

    private fun notaFecha(f: LocalDate): String {
        val dm = "${f.dayOfMonth}/${f.monthValue}"
        return idioma.t("Ojo, esto es del $dm. ", "Attenzione, questo è del $dm. ", "Attention, ça date du $dm. ",
            "Note, this is from ${f.month.name.lowercase().replaceFirstChar(Char::uppercase)} ${f.dayOfMonth}. ")
    }
}
