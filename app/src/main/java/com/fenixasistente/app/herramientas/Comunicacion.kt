package com.fenixasistente.app.herramientas

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val LLAMAR = Regex("""^(?:fenix,? )?(?:llama|llamale|marca|marcale) a (.+?)\.?$""")

/** «Llama a mamá» → «mamá». Frases con más cosas («… y dile que…») o preguntas → null (decide el modelo). */
fun atajoLlamar(t: String): String? {
    if ('?' in t) return null
    val limpio = t.trim()
    val plano = simplificar(limpio)
    val m = LLAMAR.matchEntire(plano) ?: return null
    if (Regex("\\b(y|que|para)\\b").containsMatchIn(m.groupValues[1])) return null
    // Misma posición en el texto original: simplificar no cambia la longitud.
    return limpio.substring(m.groups[1]!!.range.first, m.groups[1]!!.range.last + 1).trim().trimEnd('.')
}

private val WHATSAPP = Regex(
    """^(?:f[eé]nix,?\s+)?(?:escr[ií]bele|m[aá]ndale|env[ií]ale|dile)\s+(?:(?:un\s+)?(?:mensaje\s+)?(?:por\s+)?whatsapp\s+)?""" +
        """a\s+(.+?)\s*(?:\s+por\s+whatsapp\s*)?(?:\s+que\s+diga\s+|\s+que\s+|:\s*|\s+diciendo\s+)(.+?)\.?$""",
    RegexOption.IGNORE_CASE,
)

/**
 * «Escríbele por WhatsApp a Pedro que ya voy» → (Pedro, ya voy). Solo si la frase nombra WhatsApp:
 * con 16 herramientas el modelo a veces la confunde con un SMS.
 */
fun atajoWhatsapp(t: String): Pair<String, String>? {
    if ('?' in t || !t.contains("whatsapp", ignoreCase = true)) return null
    val m = WHATSAPP.matchEntire(t.trim()) ?: return null
    val contacto = m.groupValues[1].trim()
    if (contacto.contains("whatsapp", ignoreCase = true)) return null
    return contacto to m.groupValues[2].trim()
}

/** Enlace que abre un chat de WhatsApp con el texto escrito. [numero] ya en formato internacional. */
fun enlaceWhatsapp(numero: String, mensaje: String): String =
    "https://wa.me/${numero.filter { it.isDigit() }}?text=" + URLEncoder.encode(mensaje, "UTF-8").replace("+", "%20")

/** Lo que de verdad toca el teléfono (en pruebas se reemplaza). Cada una devuelve lo que Fénix dice después. */
interface AccionesComunicacion {
    fun llamar(numero: String): String
    fun abrirSms(numero: String, mensaje: String): String
    fun abrirWhatsapp(numero: String, mensaje: String): String
}

private const val SIN_PERMISO = "Necesito permiso para ver tus contactos. Dalo en Ajustes → Contactos y llamadas."

/** Lo común de las tres: buscar el contacto y, si hay uno solo, pedir confirmación. */
private abstract class HerramientaContacto(
    private val lector: LectorContactos,
    private val bloqueado: () -> Boolean,
) : Herramienta {
    protected abstract fun accion(c: Contacto, args: JsonObject): ResultadoHerramienta

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val consulta = args.texto("contacto") ?: return ResultadoHerramienta.Error("¿A quién?")
        val todos = lector.todos() ?: return ResultadoHerramienta.Error(SIN_PERMISO)
        return when (val b = buscarContacto(consulta, todos)) {
            BusquedaContacto.Ninguno -> ResultadoHerramienta.Ok("No encontré a $consulta en tus contactos.")
            is BusquedaContacto.Varios ->
                ResultadoHerramienta.Ok("Tengo varios: ${b.opciones.take(5).joinToString { it.nombre }}. ¿Cuál?")
            is BusquedaContacto.Uno ->
                if (bloqueado()) ResultadoHerramienta.Error("Desbloquea el celular para eso.") else accion(b.c, args)
        }
    }
}

private fun confirmar(resumen: String, lectura: String, hacer: () -> String) =
    ResultadoHerramienta.Confirmar(AccionPendiente(resumen, lectura) { hacer() })

class HerramientaLlamar(lector: LectorContactos, private val acciones: AccionesComunicacion, bloqueado: () -> Boolean = { false }) :
    Herramienta by object : HerramientaContacto(lector, bloqueado) {
        override val nombre = "llamar"
        override val descripcion = "Llama por teléfono a un contacto (pide confirmación antes)."
        override val parametros = mapOf("contacto" to "nombre del contacto")
        override val ejemplos = listOf("Llama a mamá" to """{"contacto": "mamá"}""")
        override fun atajo(texto: String) = atajoLlamar(texto)?.let { JsonObject(mapOf("contacto" to JsonPrimitive(it))) }
        override fun accion(c: Contacto, args: JsonObject) = confirmar(
            "Llamar a ${c.nombre}\n${c.numero}", "¿Llamo a ${c.nombre}, al ${Confirmaciones.numeroEnVoz(c.numero)}?",
        ) { acciones.llamar(c.numero) }
    }

class HerramientaSms(lector: LectorContactos, private val acciones: AccionesComunicacion, bloqueado: () -> Boolean = { false }) :
    Herramienta by object : HerramientaContacto(lector, bloqueado) {
        override val nombre = "enviar_sms"
        override val descripcion = "Prepara un mensaje de texto (SMS) a un contacto; el usuario toca enviar."
        override val parametros = mapOf("contacto" to "nombre del contacto", "mensaje" to "texto del mensaje")
        override val ejemplos = listOf("Envíale un mensaje a Ana que diga hola" to """{"contacto": "Ana", "mensaje": "hola"}""")
        override fun accion(c: Contacto, args: JsonObject): ResultadoHerramienta {
            val m = args.texto("mensaje") ?: return ResultadoHerramienta.Error("¿Qué mensaje le escribo?")
            return confirmar(
                "Mensaje a ${c.nombre}\n${c.numero}\n«$m»",
                "¿Abro tus mensajes para escribirle a ${c.nombre}, al ${Confirmaciones.numeroEnVoz(c.numero)}, el mensaje: $m? Tendrás que tocar enviar.",
            ) { acciones.abrirSms(c.numero, m) }
        }
    }

class HerramientaWhatsapp(lector: LectorContactos, private val acciones: AccionesComunicacion, bloqueado: () -> Boolean = { false }) :
    Herramienta by object : HerramientaContacto(lector, bloqueado) {
        override val nombre = "whatsapp"
        override val descripcion = "Abre WhatsApp con un mensaje escrito para un contacto; el usuario toca enviar."
        override val parametros = mapOf("contacto" to "nombre del contacto", "mensaje" to "texto del mensaje")
        override val ejemplos = listOf("Escríbele por WhatsApp a Pedro que ya voy" to """{"contacto": "Pedro", "mensaje": "ya voy"}""")
        override fun atajo(texto: String) = atajoWhatsapp(texto)?.let { (c, m) ->
            JsonObject(mapOf("contacto" to JsonPrimitive(c), "mensaje" to JsonPrimitive(m)))
        }
        override fun accion(c: Contacto, args: JsonObject): ResultadoHerramienta {
            val m = args.texto("mensaje") ?: return ResultadoHerramienta.Error("¿Qué mensaje le escribo?")
            return confirmar(
                "WhatsApp a ${c.nombre}\n«$m»", "¿Abro WhatsApp con ${c.nombre} y el mensaje: $m? Tendrás que tocar enviar.",
            ) { acciones.abrirWhatsapp(c.numero, m) }
        }
    }

class AccionesAndroid(private val context: Context) : AccionesComunicacion {
    private fun abrir(i: Intent, ok: String, falla: String): String =
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); ok }.getOrElse { falla }

    override fun llamar(numero: String): String {
        val puede = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val accion = if (puede) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return abrir(Intent(accion, Uri.parse("tel:" + Uri.encode(numero))),
            if (puede) "Llamando." else "Te abrí el marcador: toca llamar.", "No pude abrir el teléfono.")
    }

    override fun abrirSms(numero: String, mensaje: String) = abrir(
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(numero))).putExtra("sms_body", mensaje),
        "Te abrí los mensajes: toca enviar.", "No encontré una app de mensajes.",
    )

    override fun abrirWhatsapp(numero: String, mensaje: String): String {
        val pais = context.getSystemService(TelephonyManager::class.java)?.let { it.networkCountryIso.ifEmpty { it.simCountryIso } }
            ?.uppercase(Locale.ROOT).orEmpty().ifEmpty { "CO" }
        val internacional = PhoneNumberUtils.formatNumberToE164(numero, pais) ?: numero
        return abrir(Intent(Intent.ACTION_VIEW, Uri.parse(enlaceWhatsapp(internacional, mensaje))),
            "Te abrí WhatsApp: toca enviar.", "No pude abrir WhatsApp.")
    }
}
