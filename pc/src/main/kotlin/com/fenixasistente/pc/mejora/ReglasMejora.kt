package com.fenixasistente.pc.mejora

import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.LinkOption
import java.io.File

/** Reglas puras de la automejora: qué no se toca, qué parece un secreto y cómo leer a Claude. */

private val PROTEGIDOS = listOf(
    "pc/src/main/kotlin/com/fenixasistente/pc/mejora/",
    "pc/src/test/kotlin/com/fenixasistente/pc/mejora/",
    "CLAUDE.md",
    "nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Herramienta.kt",
    "nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Confirmacion.kt",
    "nucleo/src/main/kotlin/com/fenixasistente/app/conversacion/Conversador.kt",
    "pc/src/main/kotlin/com/fenixasistente/pc/Instancia.kt",
    "pc/fenix.fish",
    "pc/src/main/kotlin/com/fenixasistente/pc/ajustes/AjustesPc.kt",
    "gradle/",
    "gradlew",
    "gradlew.bat",
    "gradle.properties",
)

/** El primer archivo protegido de [rutas] (relativas a la raíz del repo), o null. */
fun archivoProtegido(rutas: List<String>): String? =
    rutas.firstOrNull { ruta ->
        ruta.endsWith(".gradle.kts") || ruta.endsWith(".gradle") ||
            ruta.startsWith("buildSrc/") || ruta.substringAfterLast('/') == "gradle.properties" ||
            PROTEGIDOS.any { ruta.startsWith(it) }
    }

private val SUFIJOS_SECRETOS = listOf(".jks", ".keystore", ".p12", ".env")
private val PATRONES_SECRETOS = listOf(
    Regex("sk-ant-[A-Za-z0-9_-]{10,}"),
    Regex("ghp_[A-Za-z0-9]{20,}"),
    Regex("github_pat_[A-Za-z0-9_]{20,}"),
    Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    Regex("AKIA[0-9A-Z]{16}"),
)

private fun esArchivoSecreto(ruta: String): Boolean {
    val nombre = ruta.substringAfterLast('/').lowercase()
    return SUFIJOS_SECRETOS.any { nombre.endsWith(it) } || nombre.startsWith(".env.")
}

/** Qué parece un secreto en el diff: el archivo que lo tiene, o null. [diff] = salida de `git diff base..rama`. */
fun secretoEnDiff(rutas: List<String>, diff: String): String? {
    rutas.firstOrNull { esArchivoSecreto(it) }?.let { return it }
    var actual: String? = null
    for (linea in diff.lines()) {
        if (!linea.startsWith("+")) continue
        val cabecera = linea.startsWith("+++ b/") || linea.startsWith("+++ /dev/null")
        if (cabecera) actual = linea.removePrefix("+++ ").removePrefix("b/").trim()
        if (PATRONES_SECRETOS.any { it.containsMatchIn(linea) })
            return actual?.takeIf { it != "/dev/null" } ?: rutas.firstOrNull() ?: "diff"
    }
    return null
}

private val CLAVES_ENTORNO = listOf("HOME", "PATH", "LANG", "LC_ALL", "USER")

/** Entorno para Claude y las pruebas: solo HOME, PATH, LANG/LC_ALL, USER, TERM=dumb, GIT_TERMINAL_PROMPT=0. */
fun entornoLimpio(env: Map<String, String>): Map<String, String> =
    CLAVES_ENTORNO.mapNotNull { k -> env[k]?.let { k to it } }.toMap() +
        mapOf("TERM" to "dumb", "GIT_TERMINAL_PROMPT" to "0")

private val json = Json { ignoreUnknownKeys = true }

/** Un paso corto para el globo a partir de una línea de `--output-format stream-json`, o null. */
fun pasoLegible(lineaJson: String, idioma: IdiomaActual = IdiomaActual()): String? {
    val raiz = runCatching { json.parseToJsonElement(lineaJson) as? JsonObject }.getOrNull() ?: return null
    if (raiz["type"]?.jsonPrimitive?.contentOrNull != "assistant") return null
    val contenido = runCatching { raiz["message"]?.jsonObject?.get("content") as? JsonArray }.getOrNull() ?: return null
    for (bloque in contenido) {
        val obj = bloque as? JsonObject ?: continue
        if (obj["type"]?.jsonPrimitive?.contentOrNull != "tool_use") continue
        val entrada = obj["input"] as? JsonObject
        val archivo = entrada?.get("file_path")?.jsonPrimitive?.contentOrNull?.substringAfterLast('/').orEmpty()
        val objeto = archivo.ifEmpty { idioma.t("código", "codice", "code", "code") }
        val paso = when (obj["name"]?.jsonPrimitive?.contentOrNull) {
            "Edit", "Write" -> idioma.t("Escribiendo $objeto", "Scrivo $objeto", "J'écris $objeto", "Writing $objeto")
            "Read" -> idioma.t("Leyendo $objeto", "Leggo $objeto", "Je lis $objeto", "Reading $objeto")
            "Bash" ->
                if (entrada?.get("command")?.jsonPrimitive?.contentOrNull.orEmpty().contains("gradlew"))
                    idioma.t("Corriendo pruebas", "Eseguo i test", "J'exécute les tests", "Running tests")
                else idioma.t("Usando la terminal", "Uso il terminale", "J'utilise le terminal", "Using the terminal")
            "Grep", "Glob" ->
                idioma.t("Buscando en el código", "Cerco nel codice", "Je cherche dans le code", "Searching the code")
            else -> null
        }
        if (paso != null) return paso
    }
    return null
}

sealed interface ResultadoClaude {
    data class Hecho(val resumen: String) : ResultadoClaude
    data object SinSesion : ResultadoClaude
    data object SinCupo : ResultadoClaude
    data class Fallo(val detalle: String) : ResultadoClaude
}

private val SEÑAS_CUPO = listOf("usage limit", "limit reached", "rate limit")
private val SEÑAS_SESION = listOf("/login", "not logged in", "invalid api key", "authentication")

/** Lee las líneas de `stream-json` y la salida final; [codigo] = salida del proceso. */
fun resultadoClaude(lineas: List<String>, codigo: Int, idioma: IdiomaActual = IdiomaActual()): ResultadoClaude {
    val resultado = lineas.asReversed().firstNotNullOfOrNull { linea ->
        val obj = runCatching { json.parseToJsonElement(linea) as? JsonObject }.getOrNull()
        obj?.takeIf { it["type"]?.jsonPrimitive?.contentOrNull == "result" }
    }
    val texto = resultado?.get("result")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
    // Solo el texto del resultado y las líneas que no son JSON (mensajes de stderr): nunca los eventos assistant/user/system.
    val sueltas = lineas.filter { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() == null }
    val todo = (sueltas + texto).joinToString("\n").lowercase()
    val exito = resultado != null && resultado["is_error"]?.jsonPrimitive?.booleanOrNull == false
    return when {
        // Un éxito solo se descarta con el texto de cupo propio del CLI; el resto del resumen es prosa.
        exito && "usage limit reached" in texto.lowercase() -> ResultadoClaude.SinCupo
        exito -> ResultadoClaude.Hecho(texto.ifEmpty { idioma.t("Hice la mejora.", "Ho fatto il miglioramento.", "J'ai fait l'amélioration.", "I made the improvement.") })
        SEÑAS_CUPO.any { it in todo } -> ResultadoClaude.SinCupo
        SEÑAS_SESION.any { it in todo } -> ResultadoClaude.SinSesion
        resultado != null && texto.isNotEmpty() -> ResultadoClaude.Fallo(texto)
        else -> ResultadoClaude.Fallo(lineas.lastOrNull { it.isNotBlank() }?.trim()
            ?: idioma.t("Claude terminó con código $codigo", "Claude è terminato con codice $codigo", "Claude s'est arrêté avec le code $codigo", "Claude finished with code $codigo"))
    }
}

/** Un XML de resultados más grande que esto no es de JUnit: no se lee. */
private const val MAX_XML_PRUEBAS = 20L * 1024 * 1024

/**
 * (total, fallidas) sumando los XML de JUnit en `<raiz>/{nucleo,pc}/build/test-results/test/`.
 * Solo archivos normales (sin seguir enlaces): las pruebas de la mejora podrían dejar ahí un FIFO que colgaría
 * la lectura o un enlace a otro archivo del host.
 */
fun contarPruebas(raiz: File): Pair<Int, Int> {
    var total = 0
    var fallidas = 0
    for (modulo in listOf("nucleo", "pc")) {
        val xmls = File(raiz, "$modulo/build/test-results/test").listFiles { f -> f.extension == "xml" } ?: continue
        for (xml in xmls) {
            val ruta = xml.toPath()
            val normal = runCatching {
                Files.isRegularFile(ruta, LinkOption.NOFOLLOW_LINKS) && Files.size(ruta) <= MAX_XML_PRUEBAS
            }.getOrDefault(false)
            if (!normal) continue
            val cabecera = runCatching { xml.useLines { ls -> ls.firstOrNull { "<testsuite " in it } } }.getOrNull() ?: continue
            fun atributo(n: String) = Regex("""\b$n="(\d+)"""").find(cabecera)?.groupValues?.get(1)?.toInt() ?: 0
            total += atributo("tests")
            fallidas += atributo("failures") + atributo("errors")
        }
    }
    return total to fallidas
}
