package com.fenixasistente.pc.escritorio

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
import com.fenixasistente.pc.navegador.Agente
import com.fenixasistente.pc.navegador.Paso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.util.Locale

/** Lo que hace falta para una tarea: el ratón y el teclado, el agente y cómo soltar lo que quede apretado. */
class TareaEscritorio(val control: Control, val agente: Agente, val soltar: suspend () -> Unit)

/**
 * «Usa el escritorio para…»: Claude maneja el escritorio real de Juan (ratón, teclado y fotos) hasta terminar.
 * Lo delicado se confirma por voz; «Fénix, para» o un clic en la barra lo corta.
 */
class HerramientaEscritorio(
    private val llavero: Llavero,
    private val idioma: IdiomaActual,
    private val modelo: () -> String,
    private val control: ControlEscritorio,
    /** true = la clave de API del llavero (AgenteClaude); false = Claude Code con el plan de Juan (clave null). */
    private val usarClaveApi: () -> Boolean = { true },
    private val crear: (clave: String?, modelo: String) -> TareaEscritorio,
) : Herramienta {
    override val nombre = "usar_escritorio"
    override val descripcion = "Hace una tarea de varios pasos en los programas del computador (abrir menús, escribir en documentos, " +
        "cambiar opciones dentro de una app) moviendo el ratón y el teclado, y dice el resultado. Solo cuando el usuario pide usar " +
        "el escritorio o el PC para una tarea; para páginas web usa usar_navegador."
    override val parametros = mapOf("tarea" to "la tarea completa, con las palabras del usuario")
    override val necesitaInternet = true
    override val ejemplos = listOf(
        "usa el escritorio para abrir la calculadora" to """{"tarea": "usa el escritorio para abrir la calculadora"}""",
    )

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_ESCRITORIO)?.let { (args, en) -> Atajo(args, en) }

    override fun aviso(args: JsonObject) =
        idioma.t("Voy al escritorio.", "Vado sul desktop.", "Je passe au bureau.", "Going to the desktop.")

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val tarea = args.texto("tarea") ?: return ResultadoHerramienta.Error(idioma.t(
            "¿Qué hago en el escritorio?", "Cosa faccio sul desktop?", "Qu'est-ce que je fais sur le bureau ?", "What should I do on the desktop?"))
        // Con Claude Code (el plan de Juan) no hace falta clave: el llavero ni se mira.
        val clave = if (!usarClaveApi()) null else llavero.leer(CLAUDE_CLAVE) ?: return ResultadoHerramienta.Error(idioma.t(
            "Todavía no tengo la clave de Claude. En una terminal corre: fish ~/f-nix/pc/configurar-claude.fish",
            "Non ho ancora la chiave di Claude. In un terminale esegui: fish ~/f-nix/pc/configurar-claude.fish",
            "Je n'ai pas encore la clé de Claude. Dans un terminal, lance : fish ~/f-nix/pc/configurar-claude.fish",
            "I don't have the Claude key yet. In a terminal run: fish ~/f-nix/pc/configurar-claude.fish"))
        val t = crear(clave, modelo())
        when (val a = control.abrir(t.control)) {
            AperturaControl.Negada -> return ResultadoHerramienta.Error(idioma.t(
                "Necesito tu permiso de GNOME para usar el ratón y el teclado.",
                "Mi serve il tuo permesso di GNOME per usare mouse e tastiera.",
                "J'ai besoin de ton autorisation GNOME pour utiliser la souris et le clavier.",
                "I need your GNOME permission to use the mouse and keyboard."))
            is AperturaControl.Fallo -> return ResultadoHerramienta.Error(a.mensaje)
            AperturaControl.Lista -> Unit
        }
        val p = correr(t) { t.agente.empezar(tarea) }
        return when (p) {
            is Paso.Permiso -> { control.pausarEscucha(); ResultadoHerramienta.Confirmar(accion(t, p)) }
            is Paso.Falla -> { terminar(t); ResultadoHerramienta.Error(p.mensaje) }
            null -> { terminar(t); ResultadoHerramienta.Ok(parado()) }
            // El resumen de Claude puede traer lo que había en pantalla: se dice tal cual, pero marca la conversación.
            else -> { terminar(t); ResultadoHerramienta.Ok(frase(p), ajeno = true) }
        }
    }

    /** Corre en el control; si se cancela desde fuera (Fénix se cierra, otro turno), también cierra la sesión. */
    private suspend fun correr(t: TareaEscritorio, bloque: suspend () -> Paso): Paso? = try {
        control.correr(bloque)
    } catch (e: CancellationException) {
        terminar(t)
        throw e
    } catch (e: Exception) {
        // Un fallo de D-Bus (GNOME cerró la sesión a mitad de una acción) no debe dejar la barra ni esconder a Fénix.
        terminar(t)
        Paso.Falla(e.message ?: e.javaClass.simpleName)
    }

    private fun accion(t: TareaEscritorio, p: Paso.Permiso): AccionPendiente {
        var otro: Paso.Permiso? = null
        return AccionPendiente(
            resumen = p.resumen,
            lectura = p.resumen.trimEnd('?', '.', '!', ' ').let { r ->
                idioma.t("¿Puedo hacer esto: $r?", "Posso fare questo: $r?", "Je peux faire ceci : $r ?", "May I do this: $r?")
            },
            siguiente = { otro?.let { accion(t, it) } },
            // El resumen lo escribe Claude, que pudo leerlo en la pantalla.
            ajeno = true,
            alCancelar = {
                try { t.agente.responderPermiso(false) } finally { terminar(t) }
            },
        ) {
            control.reanudarEscucha()
            when (val r = correr(t) { t.agente.responderPermiso(true) }) {
                is Paso.Permiso -> { otro = r; control.pausarEscucha(); idioma.t("Hecho.", "Fatto.", "C'est fait.", "Done.") }
                is Paso.Falla -> { terminar(t); r.mensaje }
                null -> { terminar(t); parado() }
                else -> { terminar(t); frase(r) }
            }
        }
    }

    /** Fin de la tarea: suelta al agente (proceso de Claude Code, servidor, carpeta) y cierra el control. */
    private suspend fun terminar(t: TareaEscritorio) {
        try {
            withContext(NonCancellable) { t.agente.cerrar() }
        } finally {
            control.cerrar(t.soltar)
        }
    }

    private fun parado() = idioma.t("Paré.", "Mi sono fermato.", "Je me suis arrêté.", "I stopped.")

    private fun frase(p: Paso): String = when (p) {
        is Paso.Fin -> p.texto + costo(p.costoUsd)
        is Paso.Tope -> p.texto + costo(p.costoUsd)
        is Paso.Permiso -> p.resumen
        is Paso.Falla -> p.mensaje
    }

    /** Con la clave de API se dice lo que costó; con el plan de Juan (Claude Code) no hay costo aparte. */
    private fun costo(x: Double) = if (x > 0.0) " (≈ US$ ${String.format(Locale.ROOT, "%.2f", x)})" else ""
}
