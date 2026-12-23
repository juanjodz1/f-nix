package com.fenixasistente.pc.panel

import com.fenixasistente.pc.correo.ClaveRechazada
import com.fenixasistente.pc.correo.Cuenta
import jakarta.mail.AuthenticationFailedException
import jakarta.mail.Folder
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Store
import jakarta.mail.search.SubjectTerm
import org.eclipse.angus.mail.imap.IMAPFolder
import java.util.Properties

/** Asunto del borrador que deja cada mañana la tarea del panel. */
const val ASUNTO_PANEL = "FENIX-PANEL"

/** Trae el texto del borrador del panel, o null si no está. Bloquea: llamarlo fuera del hilo principal. */
fun interface BuzonPanel {
    fun leer(cuenta: Cuenta): String?
}

/** Lee por IMAP solo la carpeta de borradores y solo el del panel; no marca, no cambia ni borra nada. */
class BuzonPanelImap(
    private val host: String = "imap.gmail.com",
    private val puerto: Int = 993,
    private val ssl: Boolean = true,
) : BuzonPanel {
    override fun leer(cuenta: Cuenta): String? {
        val protocolo = if (ssl) "imaps" else "imap"
        val props = Properties().apply {
            put("mail.$protocolo.connectiontimeout", "10000")
            put("mail.$protocolo.timeout", "15000")
            put("mail.$protocolo.ssl.checkserveridentity", "true")
            put("mail.$protocolo.peek", "true") // leer sin marcar como leído
        }
        val almacen = Session.getInstance(props).getStore(protocolo)
        try {
            almacen.connect(host, puerto, cuenta.correo, cuenta.clave)
        } catch (_: AuthenticationFailedException) {
            throw ClaveRechazada()
        }
        return almacen.use { a ->
            val carpeta = borradores(a) ?: return null
            carpeta.open(Folder.READ_ONLY)
            try {
                carpeta.search(SubjectTerm(ASUNTO_PANEL)).filter { it.subject?.trim() == ASUNTO_PANEL }
                    .maxByOrNull { it.receivedDate?.time ?: 0L }?.let(::textoPlano)
            } finally {
                carpeta.close(false)
            }
        }
    }

    /** Gmail nombra la carpeta según el idioma de la cuenta: se reconoce por su marca `\Drafts` y, si no, por el nombre. */
    private fun borradores(a: Store): Folder? {
        val todas = a.defaultFolder.list("*").filter { it.type and Folder.HOLDS_MESSAGES != 0 }
        return todas.firstOrNull { f -> (f as? IMAPFolder)?.attributes.orEmpty().any { it.equals("\\Drafts", ignoreCase = true) } }
            ?: todas.firstOrNull { it.name.lowercase() in setOf("drafts", "borradores", "bozze", "brouillons") }
    }

    private fun textoPlano(p: Part): String? = when {
        p.isMimeType("text/plain") -> p.content as? String
        p.isMimeType("multipart/*") -> (p.content as Multipart).let { m ->
            (0 until m.count).firstNotNullOfOrNull { textoPlano(m.getBodyPart(it)) }
        }
        else -> null
    }
}
