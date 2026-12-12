package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.app.datos.RecordatorioDao
import com.fenixasistente.app.herramientas.Programador
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val VUELTA_MS = 30_000L

/** Avisa algo al usuario (título, texto): notificación de GNOME y mensaje en el globo. */
fun interface Notificador {
    fun avisar(titulo: String, texto: String)
}

/**
 * Recordatorios en el PC: cada uno espera en una corrutina mientras Fénix está abierto.
 * Al abrir Fénix, [rearmarAlIniciar] avisa los que vencieron con el PC apagado («Se te pasó: …»)
 * y vuelve a programar los demás. Siempre a la hora exacta (devuelve true).
 * El aviso dice «Recordatorio: …» en el idioma del momento; el texto del recordatorio va tal cual se dictó.
 */
class ProgramadorPc(
    private val dao: RecordatorioDao,
    private val notificador: Notificador,
    private val alcance: CoroutineScope,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val ahora: () -> Long = System::currentTimeMillis,
) : Programador {
    override fun programar(r: Recordatorio): Boolean {
        alcance.launch {
            // Espera a trozos y vuelve a mirar el reloj: si el PC se suspende, la espera se detiene pero la hora no.
            while (true) {
                val falta = r.cuando - ahora()
                if (falta <= 0) break
                delay(minOf(falta, VUELTA_MS))
            }
            sonar(r, idioma.t("Recordatorio: ", "Promemoria: ", "Rappel : ", "Reminder: ") + r.mensaje)
        }
        return true
    }

    suspend fun rearmarAlIniciar() {
        val ya = ahora()
        for (r in dao.pendientes()) {
            if (r.cuando <= ya) sonar(r, idioma.t("Se te pasó: ", "Ti è sfuggito: ", "Tu as manqué : ", "You missed: ") + r.mensaje) else programar(r)
        }
    }

    private suspend fun sonar(r: Recordatorio, texto: String) {
        // Si lo borraron o ya sonó mientras esperaba, no avisa.
        if (dao.pendientes().none { it.id == r.id }) return
        dao.marcarHecho(r.id)
        notificador.avisar("Fénix", texto)
    }
}

/**
 * Notificación del escritorio por D-Bus (org.freedesktop.Notifications), con `gdbus`.
 * Ojo: gdbus toma cualquier argumento que empiece por «-» como una opción (y no envía nada), por eso el tiempo
 * va como «int32 -1» y un texto que empiece por guion se antepone con «• ».
 */
class NotificadorGnome(private val comandos: com.fenixasistente.pc.sistema.Comandos, private val alcance: CoroutineScope) : Notificador {
    override fun avisar(titulo: String, texto: String) {
        alcance.launch {
            comandos.correr(
                "gdbus", "call", "--session", "--dest", "org.freedesktop.Notifications",
                "--object-path", "/org/freedesktop/Notifications", "--method", "org.freedesktop.Notifications.Notify",
                "Fénix", "0", "", seguro(titulo), seguro(texto), "[]", "{}", "int32 -1",
            )
        }
    }

    private fun seguro(t: String) = t.trim().let { if (it.startsWith("-")) "• $it" else it }
}
