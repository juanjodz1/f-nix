package com.fenixasistente.pc.correo

import jakarta.mail.AuthenticationFailedException
import jakarta.mail.Message
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import java.util.Properties

/** La cuenta de Gmail de Juan. La clave nunca sale en [toString] (ni en registros ni en errores). */
data class Cuenta(val correo: String, val clave: String) {
    override fun toString() = "Cuenta($correo)"
}

/** Un correo listo para enviar. */
data class Borrador(val para: String, val asunto: String, val cuerpo: String)

/** Gmail no aceptó la contraseña de aplicación. */
class ClaveRechazada : Exception("Gmail no aceptó la contraseña de aplicación")

/** Envía correos. En las pruebas se usa uno falso. Bloquea: llamarlo fuera del hilo principal. */
fun interface Cartero {
    fun enviar(cuenta: Cuenta, borrador: Borrador)
}

/** Envía por SMTP: por defecto el de Gmail (smtp.gmail.com:465, SSL), con la contraseña de aplicación. */
class CarteroSmtp(
    private val host: String = "smtp.gmail.com",
    private val puerto: Int = 465,
    private val ssl: Boolean = true,
) : Cartero {
    override fun enviar(cuenta: Cuenta, borrador: Borrador) {
        val props = Properties().apply {
            put("mail.smtp.host", host)
            put("mail.smtp.port", puerto.toString())
            put("mail.smtp.auth", "true")
            put("mail.smtp.ssl.enable", ssl.toString())
            put("mail.smtp.connectiontimeout", "15000")
            put("mail.smtp.timeout", "20000")
            put("mail.smtp.writetimeout", "20000")
        }
        val m = MimeMessage(Session.getInstance(props)).apply {
            setFrom(InternetAddress(cuenta.correo))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(borrador.para, true))
            setSubject(borrador.asunto, "UTF-8")
            setText(borrador.cuerpo, "UTF-8")
        }
        try {
            Transport.send(m, cuenta.correo, cuenta.clave)
        } catch (_: AuthenticationFailedException) {
            throw ClaveRechazada()
        }
    }
}
