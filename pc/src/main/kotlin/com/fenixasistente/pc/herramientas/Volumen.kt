package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.sistema.Comandos
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

private const val SALIDA = "@DEFAULT_AUDIO_SINK@"
private const val PASO = 10

/** «Volume: 0.45 [MUTED]» → (45, true). */
fun parsearVolumen(salida: String): Pair<Int, Boolean>? {
    val m = Regex("""Volume:\s*([0-9.]+)""").find(salida) ?: return null
    val v = m.groupValues[1].toDoubleOrNull() ?: return null
    return Math.round(v * 100).toInt() to salida.contains("[MUTED]")
}

private fun args(accion: String, nivel: Int? = null, cantidad: Int? = null) = JsonObject(
    buildMap {
        put("accion", JsonPrimitive(accion))
        nivel?.let { put("nivel", JsonPrimitive(it.toString())) }
        cantidad?.let { put("cantidad", JsonPrimitive(it.toString())) }
    },
)

/** Cómo se piden las órdenes de volumen en un idioma que no es el español. */
private class ReglasVolumen(
    val hablaDeVolumen: Regex,
    val sube: Regex,
    val baja: Regex,
    val silenciar: Regex,
    val activar: Regex,
    /** Número precedido de «a/al/to…»: fija el nivel; sin eso, con sube/baja es la cantidad. */
    val fijarEn: Regex,
    val porFavor: String,
)

private val REGLAS_VOLUMEN = mapOf(
    Idioma.EN to ReglasVolumen(
        hablaDeVolumen = Regex("\\b(volume|sound)\\b|^turn it (up|down)$"),
        sube = Regex("\\b(up|louder|raise|increase)\\b"),
        baja = Regex("\\b(down|lower|quieter|decrease|reduce)\\b"),
        silenciar = Regex("^(mute( the)?( sound| audio| volume| computer)?|turn (the )?(sound|audio) off|silence)$"),
        activar = Regex("^(unmute( the)?( sound| audio| volume| computer)?|turn (the )?(sound|audio) (back )?on|sound on)$"),
        fijarEn = Regex("""\b(?:to|at)\s+(\d{1,3})\b|^volume (\d{1,3})$"""),
        porFavor = " please",
    ),
    Idioma.FR to ReglasVolumen(
        hablaDeVolumen = Regex("\\bvolume\\b|\\ble son\\b"),
        sube = Regex("\\b(mont\\w*|augment\\w*|plus)\\b"),
        baja = Regex("\\b(baiss\\w*|diminu\\w*|moins)\\b"),
        silenciar = Regex("^(coupe|enleve) (le )?(son|volume)|^(mets|passe) en sourdine$|^sourdine$"),
        activar = Regex("^(remets|rallume|reactive|active|retablis) le son$"),
        fijarEn = Regex("""\b(?:a|au)\s+(\d{1,3})\b"""),
        porFavor = " s il te plait",
    ),
    Idioma.IT to ReglasVolumen(
        hablaDeVolumen = Regex("\\b(volume|audio)\\b"),
        sube = Regex("\\b(alza\\w*|aumenta\\w*|piu)\\b"),
        baja = Regex("\\b(abbassa\\w*|diminuisci|riduci|meno)\\b"),
        silenciar = Regex("^(silenzia|muta|togli) (l |il )?(audio|volume|suono)$|^silenzia( tutto)?$"),
        activar = Regex("^(rimetti|riattiva|attiva) (l |il )?(audio|suono)$"),
        fijarEn = Regex("""\b(?:a|al|allo)\s+(\d{1,3})\b"""),
        porFavor = " per favore",
    ),
)

private val ATAJO_VOLUMEN = porIdioma(::atajoVolumen)

/** Órdenes claras de volumen sin pasar por el modelo; preguntas o frases largas → null. */
fun atajoVolumen(t: String, idioma: Idioma = Idioma.ES): JsonObject? {
    if ('?' in t) return null
    val s = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim().removePrefix("fenix ")
    if (idioma != Idioma.ES) return atajoVolumenOtro(s, REGLAS_VOLUMEN.getValue(idioma))
    val p = s.split(" ")
    if (p.size > 7) return null
    val hablaDeVolumen = "volumen" in p
    if (hablaDeVolumen) Regex("""(\b(?:a|al|en)\s+)?\b(\d{1,3})\b""").find(s)?.let { m ->
        val n = m.groupValues[2].toInt()
        // «súbele 20» suba 20 puntos; «sube el volumen al 80» o «pon el volumen en 30» lo fijan.
        val sube = p.any { it.startsWith("sub") }
        val baja = p.any { it.startsWith("baj") }
        return when {
            m.groupValues[1].isEmpty() && sube -> args("subir", cantidad = n)
            m.groupValues[1].isEmpty() && baja -> args("bajar", cantidad = n)
            else -> args("fijar", n)
        }
    }
    if (Regex("^(silencia\\w*|silencio|mutea\\w*|quita(le)? el (sonido|audio))( todo)?( por favor)?$").matches(s)) return args("silenciar")
    if (Regex("^(activa|devuelve|pon|quita) (el )?(sonido|audio|silencio)( por favor)?$").matches(s) || s.startsWith("desmutea")) {
        return args("activar")
    }
    if (!hablaDeVolumen) return null
    return when {
        p.any { it.startsWith("sub") } || "mas" in p -> args("subir")
        p.any { it.startsWith("baj") } || "menos" in p -> args("bajar")
        else -> null
    }
}

private fun atajoVolumenOtro(texto: String, r: ReglasVolumen): JsonObject? {
    val s = texto.removeSuffix(r.porFavor)
    if (s.split(" ").size > 7) return null
    if (r.silenciar.matches(s)) return args("silenciar")
    if (r.activar.matches(s)) return args("activar")
    if (!r.hablaDeVolumen.containsMatchIn(s)) return null
    val sube = r.sube.containsMatchIn(s)
    val baja = r.baja.containsMatchIn(s)
    r.fijarEn.find(s)?.let { m -> return args("fijar", m.groupValues.drop(1).first { it.isNotEmpty() }.toInt()) }
    Regex("""\b(\d{1,3})\b""").find(s)?.let { m ->
        val n = m.groupValues[1].toInt()
        return when {
            sube && !baja -> args("subir", cantidad = n)
            baja && !sube -> args("bajar", cantidad = n)
            else -> null
        }
    }
    return when {
        sube && !baja -> args("subir")
        baja && !sube -> args("bajar")
        else -> null
    }
}

/** Volumen del PC con PipeWire (`wpctl`). Nunca pasa de 100 %. */
class HerramientaVolumen(private val comandos: Comandos, private val idioma: IdiomaActual = IdiomaActual()) : Herramienta {
    override val nombre = "volumen"
    override val descripcion = "Sube, baja, silencia o fija el volumen del computador, o dice en cuánto está."
    override val parametros = mapOf(
        "accion" to "subir, bajar, silenciar, activar, fijar o consultar",
        "nivel" to "solo con fijar: de 0 a 100",
        "cantidad" to "solo con subir o bajar: cuántos puntos (si no se dice, 10)",
    )
    override val opcionales = setOf("nivel", "cantidad")
    override val ejemplos = listOf(
        "Súbele al volumen" to """{"accion": "subir"}""",
        "Pon el volumen en 40" to """{"accion": "fijar", "nivel": "40"}""",
    )
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_VOLUMEN)?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val accion = args.texto("accion")?.lowercase() ?: return ResultadoHerramienta.Error(idioma.t("¿Subo o bajo el volumen?", "Alzo o abbasso il volume?", "Je monte ou je baisse le volume ?", "Should I turn the volume up or down?"))
        val paso = args.texto("cantidad")?.filter { it.isDigit() }?.toIntOrNull()?.coerceIn(1, 100) ?: PASO
        val pasos: List<Array<String>> = when (accion) {
            "subir" -> listOf(fijarCon("$paso%+"), mute(false))
            "bajar" -> listOf(fijarCon("$paso%-"))
            "silenciar" -> listOf(mute(true))
            "activar" -> listOf(mute(false))
            "fijar" -> {
                val n = args.texto("nivel")?.filter { it.isDigit() }?.toIntOrNull()
                    ?: return ResultadoHerramienta.Error(idioma.t("¿A qué nivel pongo el volumen? Dime un número de 0 a 100.", "A che livello metto il volume? Dimmi un numero da 0 a 100.", "À quel niveau je mets le volume ? Dis-moi un nombre de 0 à 100.", "What level should I set the volume to? Tell me a number from 0 to 100."))
                listOf(fijarCon(String.format(Locale.ROOT, "%.2f", n.coerceIn(0, 100) / 100.0)), mute(false))
            }
            "consultar" -> emptyList()
            else -> return ResultadoHerramienta.Error(idioma.t("No entendí qué hacer con el volumen.", "Non ho capito cosa fare con il volume.", "Je n'ai pas compris quoi faire avec le volume.", "I didn't understand what to do with the volume."))
        }
        for (p in pasos) {
            val r = comandos.correr(*p)
            if (r.codigo == 127) return ResultadoHerramienta.Error(sinWpctl())
            if (r.codigo != 0) return ResultadoHerramienta.Error(idioma.t("No pude cambiar el volumen.", "Non sono riuscito a cambiare il volume.", "Je n'ai pas pu changer le volume.", "I couldn't change the volume."))
        }
        if (accion == "silenciar") return ResultadoHerramienta.Ok(idioma.t("Silenciado.", "Audio disattivato.", "Son coupé.", "Muted."))
        val leido = comandos.correr("wpctl", "get-volume", SALIDA)
        if (leido.codigo == 127) return ResultadoHerramienta.Error(sinWpctl())
        val (nivel, mudo) = parsearVolumen(leido.texto) ?: return ResultadoHerramienta.Ok(idioma.t("Listo.", "Fatto.", "C'est fait.", "Done."))
        return ResultadoHerramienta.Ok(
            if (accion == "consultar") {
                if (mudo) idioma.t("El volumen está al $nivel %, silenciado.", "Il volume è al $nivel%, disattivato.",
                    "Le volume est à $nivel %, coupé.", "The volume is at $nivel%, muted.")
                else idioma.t("El volumen está al $nivel %.", "Il volume è al $nivel%.", "Le volume est à $nivel %.", "The volume is at $nivel%.")
            } else idioma.t("Volumen al $nivel %.", "Volume al $nivel%.", "Volume à $nivel %.", "Volume at $nivel%."),
        )
    }

    private fun sinWpctl() = idioma.t(
        "No encontré wpctl: el volumen necesita PipeWire.", "Non ho trovato wpctl: il volume ha bisogno di PipeWire.",
        "Je n'ai pas trouvé wpctl : le volume a besoin de PipeWire.", "I couldn't find wpctl: the volume needs PipeWire.",
    )

    private fun fijarCon(valor: String) = arrayOf("wpctl", "set-volume", "-l", "1.0", SALIDA, valor)
    private fun mute(si: Boolean) = arrayOf("wpctl", "set-mute", SALIDA, if (si) "1" else "0")
}
