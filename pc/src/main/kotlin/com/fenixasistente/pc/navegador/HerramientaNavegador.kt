package com.fenixasistente.pc.navegador

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.pc.correo.CLAUDE_CLAVE
import com.fenixasistente.pc.correo.Llavero
import kotlinx.serialization.json.JsonObject
import java.util.Locale

/**
 * «Usa el navegador para…»: Claude maneja el Chromium de Fénix hasta terminar la tarea. Lo delicado (pagar, enviar,
 * iniciar sesión…) se confirma por voz; con un «no» la tarea para ahí.
 */
class HerramientaNavegador(
    private val llavero: Llavero,
    private val idioma: IdiomaActual,
    private val modelo: () -> String,
    private val crearAgente: (clave: String, modelo: String) -> AgenteNavegador,
) : Herramienta {
    override val nombre = "usar_navegador"
    override val descripcion = "Hace una tarea de varios pasos en un navegador web (entrar a páginas, hacer clic, llenar campos, " +
        "jugar un juego web) y dice el resultado. Solo cuando el usuario pide usar el navegador o hacer algo dentro de una página."
    override val parametros = mapOf("tarea" to "la tarea completa, con las palabras del usuario")
    override val necesitaInternet = true
    override val ejemplos = listOf(
        "usa el navegador para ver el precio del dólar hoy" to """{"tarea": "usa el navegador para ver el precio del dólar hoy"}""",
    )

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_NAVEGADOR)?.let { (args, en) -> Atajo(args, en) }

    override fun aviso(args: JsonObject) =
        idioma.t("Voy al navegador.", "Vado sul browser.", "Je passe au navigateur.", "Going to the browser.")

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val tarea = args.texto("tarea") ?: return ResultadoHerramienta.Error(idioma.t(
            "¿Qué hago en el navegador?", "Cosa faccio nel browser?", "Qu'est-ce que je fais dans le navigateur ?", "What should I do in the browser?"))
        val clave = llavero.leer(CLAUDE_CLAVE) ?: return ResultadoHerramienta.Error(idioma.t(
            "Todavía no tengo la clave de Claude. En una terminal corre: fish ~/f-nix/pc/configurar-claude.fish",
            "Non ho ancora la chiave di Claude. In un terminale esegui: fish ~/f-nix/pc/configurar-claude.fish",
            "Je n'ai pas encore la clé de Claude. Dans un terminal, lance : fish ~/f-nix/pc/configurar-claude.fish",
            "I don't have the Claude key yet. In a terminal run: fish ~/f-nix/pc/configurar-claude.fish"))
        val agente = crearAgente(clave, modelo())
        return when (val p = agente.empezar(tarea)) {
            is Paso.Permiso -> ResultadoHerramienta.Confirmar(accion(agente, p))
            is Paso.Falla -> ResultadoHerramienta.Error(p.mensaje)
            // El resumen de Claude puede traer texto de la página: se dice tal cual, pero marca la conversación.
            else -> ResultadoHerramienta.Ok(frase(p), ajeno = true)
        }
    }

    /** Un permiso como acción que espera el «sí»; si tras el «sí» Claude pide otro, va en [AccionPendiente.siguiente]. */
    private fun accion(agente: AgenteNavegador, p: Paso.Permiso): AccionPendiente {
        var otro: Paso.Permiso? = null
        return AccionPendiente(
            resumen = p.resumen,
            lectura = p.resumen.trimEnd('?', '.', '!', ' ').let { r ->
                idioma.t("¿Puedo hacer esto: $r?", "Posso fare questo: $r?", "Je peux faire ceci : $r ?", "May I do this: $r?")
            },
            siguiente = { otro?.let { accion(agente, it) } },
            alCancelar = { agente.responderPermiso(false) },
            // El resumen lo escribe Claude, que pudo leerlo en la página.
            ajeno = true,
        ) {
            when (val r = agente.responderPermiso(true)) {
                is Paso.Permiso -> { otro = r; idioma.t("Hecho.", "Fatto.", "C'est fait.", "Done.") }
                is Paso.Falla -> r.mensaje
                else -> frase(r)
            }
        }
    }

    private fun frase(p: Paso): String = when (p) {
        is Paso.Fin -> "${p.texto} (≈ US$ ${dolares(p.costoUsd)})"
        is Paso.Tope -> "${p.texto} (≈ US$ ${dolares(p.costoUsd)})"
        is Paso.Permiso -> p.resumen
        is Paso.Falla -> p.mensaje
    }

    private fun dolares(x: Double) = String.format(Locale.ROOT, "%.2f", x)
}
