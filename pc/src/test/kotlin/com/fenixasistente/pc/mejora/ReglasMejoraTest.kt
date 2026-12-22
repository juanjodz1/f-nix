package com.fenixasistente.pc.mejora

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReglasMejoraTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun protegidos() {
        assertEquals("pc/fenix.fish", archivoProtegido(listOf("pc/src/main/kotlin/com/fenixasistente/pc/Main.kt", "pc/fenix.fish")))
        assertEquals("app/build.gradle.kts", archivoProtegido(listOf("app/build.gradle.kts")))
        assertNotNull(archivoProtegido(listOf("pc/src/main/kotlin/com/fenixasistente/pc/mejora/Mejorador.kt")))
        assertNotNull(archivoProtegido(listOf("pc/src/test/kotlin/com/fenixasistente/pc/mejora/X.kt")))
        assertNotNull(archivoProtegido(listOf("CLAUDE.md")))
        assertNotNull(archivoProtegido(listOf("gradle/libs.versions.toml")))
        assertNotNull(archivoProtegido(listOf("gradlew")))
        assertNotNull(archivoProtegido(listOf("nucleo/src/main/kotlin/com/fenixasistente/app/conversacion/Conversador.kt")))
        assertNull(archivoProtegido(listOf("pc/src/main/kotlin/com/fenixasistente/pc/Main.kt", "pc/LEEME.md")))
    }

    @Test fun secretos() {
        assertEquals("a.kt", secretoEnDiff(listOf("a.kt"), "+++ b/a.kt\n+val k = \"sk-ant-api03-abcdefghijklmnop\""))
        assertEquals("x/llave.jks", secretoEnDiff(listOf("x/llave.jks"), ""))
        assertEquals(".env", secretoEnDiff(listOf(".env"), ""))
        assertNull(secretoEnDiff(listOf("a.kt"), "-val k = \"sk-ant-api03-abcdefghijklmnop\""))
        assertNull(secretoEnDiff(listOf("a.kt"), "+val color = 0xFF00FF"))
    }

    @Test fun secretoSeAtribuyeAlArchivoDeSuBloque() {
        val diff = "diff --git a/uno.kt b/uno.kt\n+++ b/uno.kt\n+val a = 1\n" +
            "diff --git a/dos.kt b/dos.kt\n+++ b/dos.kt\n+val k = \"AKIAABCDEFGHIJKLMNOP\""
        assertEquals("dos.kt", secretoEnDiff(listOf("uno.kt", "dos.kt"), diff))
        assertNotNull(secretoEnDiff(listOf("k.pem"), "+-----BEGIN RSA PRIVATE KEY-----"))
    }

    @Test fun secretoEnLineaQueEmpiezaPorMasMas() {
        assertEquals("a.kt", secretoEnDiff(listOf("a.kt"), "+++ b/a.kt\n+++ sk-ant-api03-abcdefghijk"))
    }

    @Test fun archivosSecretosSinMayusculasNiVariantes() {
        for (r in listOf(".env.local", "x/.env.production", ".ENV", "LLAVE.JKS", "x.P12", "a/b.KeyStore"))
            assertEquals(r, secretoEnDiff(listOf(r), ""))
        assertNull(secretoEnDiff(listOf("environment.kt", "env.md"), ""))
    }

    @Test fun masProtegidos() {
        for (r in listOf("app/build.gradle", "settings.gradle", "buildSrc/src/X.kt", "pc/gradle.properties", "x/y/gradle.properties"))
            assertEquals(r, archivoProtegido(listOf(r)))
        assertNull(archivoProtegido(listOf("pc/src/main/kotlin/Gradle.kt")))
    }

    @Test fun cupoConIsErrorFalse() {
        assertEquals(ResultadoClaude.SinCupo,
            resultadoClaude(listOf("""{"type":"result","is_error":false,"result":"Claude AI usage limit reached|123"}"""), 0))
        // con is_error=false solo cuenta «usage limit reached»: lo demás es un éxito
        assertEquals(ResultadoClaude.Hecho("ok"),
            resultadoClaude(listOf("rate limit hit", """{"type":"result","is_error":false,"result":"ok"}"""), 0))
        assertEquals(ResultadoClaude.SinCupo,
            resultadoClaude(listOf("""{"type":"result","is_error":false,"result":"Claude AI usage limit reached|1700000000"}"""), 0))
        val texto = "Añadí un rate limit al login con authentication."
        assertEquals(ResultadoClaude.Hecho(texto),
            resultadoClaude(listOf("""{"type":"result","is_error":false,"result":"$texto"}"""), 0))
    }

    @Test fun señasEnEventosAssistantNoCuentan() {
        val tool = uso("Bash", """{"command":"echo authentication /login rate limit"}""")
        val res = """{"type":"result","is_error":false,"result":"Añadí login."}"""
        assertEquals(ResultadoClaude.Hecho("Añadí login."), resultadoClaude(listOf(tool, res), 0))
    }

    @Test fun resultadoTraducido() {
        val italiano = IdiomaActual(setOf(Idioma.ES, Idioma.IT)).also { ia -> ia.valor = Idioma.IT }
        val r = resultadoClaude(listOf("""{"type":"result","is_error":false,"result":""}"""), 0, italiano) as ResultadoClaude.Hecho
        assertNotEquals("Hice la mejora.", r.resumen)
        val f = resultadoClaude(emptyList(), 7, italiano) as ResultadoClaude.Fallo
        assertTrue(f.detalle.endsWith("7"))
        assertNotEquals("Claude terminó con código 7", f.detalle)
    }

    @Test fun pasoSinArchivoNoDejaEspacio() {
        val p = pasoLegible(uso("Edit", "{}"))!!
        assertEquals(p.trim(), p)
    }

    @Test fun entornoSinClaves() {
        val e = entornoLimpio(mapOf(
            "ANTHROPIC_API_KEY" to "x", "ANTHROPIC_AUTH_TOKEN" to "y",
            "DBUS_SESSION_BUS_ADDRESS" to "z", "SSH_AUTH_SOCK" to "w",
            "HOME" to "/h", "PATH" to "/bin", "USER" to "u", "LANG" to "C"))
        assertFalse(e.containsKey("ANTHROPIC_API_KEY"))
        assertFalse(e.containsKey("ANTHROPIC_AUTH_TOKEN"))
        assertFalse(e.containsKey("DBUS_SESSION_BUS_ADDRESS"))
        assertFalse(e.containsKey("SSH_AUTH_SOCK"))
        assertEquals("/h", e["HOME"])
        assertEquals("/bin", e["PATH"])
        assertEquals("0", e["GIT_TERMINAL_PROMPT"])
        assertEquals("dumb", e["TERM"])
        assertFalse(e.containsKey("LC_ALL"))
    }

    private fun uso(nombre: String, input: String) =
        """{"type":"assistant","message":{"content":[{"type":"tool_use","name":"$nombre","input":$input}]}}"""

    @Test fun pasosLegibles() {
        assertEquals("Escribiendo Bolita.kt", pasoLegible(uso("Edit", """{"file_path":"/x/pc/Bolita.kt"}""")))
        assertEquals("Escribiendo Bolita.kt", pasoLegible(uso("Write", """{"file_path":"/x/pc/Bolita.kt"}""")))
        assertEquals("Leyendo Bolita.kt", pasoLegible(uso("Read", """{"file_path":"/x/pc/Bolita.kt"}""")))
        assertEquals("Corriendo pruebas", pasoLegible(uso("Bash", """{"command":"./gradlew :pc:test"}""")))
        assertEquals("Usando la terminal", pasoLegible(uso("Bash", """{"command":"ls"}""")))
        assertEquals("Buscando en el código", pasoLegible(uso("Grep", """{"pattern":"x"}""")))
        assertEquals("Buscando en el código", pasoLegible(uso("Glob", """{"pattern":"x"}""")))
        assertNull(pasoLegible(uso("TodoWrite", "{}")))
        assertNull(pasoLegible("""{"type":"system"}"""))
        assertNull(pasoLegible("basura{"))
    }

    @Test fun pasosEnOtrosIdiomas() {
        val italiano = IdiomaActual(setOf(Idioma.ES, Idioma.IT)).also { ia -> ia.valor = Idioma.IT }
        val linea = uso("Read", """{"file_path":"/x/A.kt"}""")
        assertNotEquals("Leyendo A.kt", pasoLegible(linea, italiano))
        assertTrue(pasoLegible(linea, italiano)!!.endsWith("A.kt"))
    }

    private fun assertNotEquals(a: Any, b: Any?) = org.junit.Assert.assertNotEquals(a, b)

    @Test fun resultados() {
        assertEquals(ResultadoClaude.Hecho("Añadí luces."),
            resultadoClaude(listOf("""{"type":"result","is_error":false,"result":" Añadí luces. "}"""), 0))
        assertEquals(ResultadoClaude.Hecho("Hice la mejora."),
            resultadoClaude(listOf("""{"type":"result","is_error":false,"result":""}"""), 0))
        assertEquals(ResultadoClaude.SinCupo,
            resultadoClaude(listOf("""{"type":"result","is_error":true,"result":"Claude AI usage limit reached"}"""), 1))
        assertEquals(ResultadoClaude.SinSesion,
            resultadoClaude(listOf("Invalid API key · Please run /login"), 1))
        assertTrue(resultadoClaude(listOf("algo raro", "otra cosa"), 1) is ResultadoClaude.Fallo)
        assertEquals("otra cosa", (resultadoClaude(listOf("algo raro", "otra cosa"), 1) as ResultadoClaude.Fallo).detalle)
        assertTrue(resultadoClaude(emptyList(), 1) is ResultadoClaude.Fallo)
    }

    @Test fun cuentaPruebas() {
        val d1 = File(tmp.root, "nucleo/build/test-results/test").apply { mkdirs() }
        val d2 = File(tmp.root, "pc/build/test-results/test").apply { mkdirs() }
        File(d1, "TEST-a.xml").writeText("""<?xml version="1.0"?><testsuite name="a" tests="5" skipped="0" failures="1" errors="0"></testsuite>""")
        File(d2, "TEST-b.xml").writeText("""<?xml version="1.0"?><testsuite name="b" tests="3" skipped="0" failures="0" errors="1"></testsuite>""")
        assertEquals(8 to 2, contarPruebas(tmp.root))
        assertEquals(0 to 0, contarPruebas(File(tmp.root, "vacio")))
    }

    @Test fun cuentaPruebasSoloConArchivosNormales() {
        val d = File(tmp.root, "pc/build/test-results/test").apply { mkdirs() }
        File(d, "TEST-a.xml").writeText("""<?xml version="1.0"?><testsuite name="a" tests="2" skipped="0" failures="0" errors="0"></testsuite>""")
        // Un enlace a un XML de fuera, uno a /etc/passwd, un FIFO (abrirlo colgaría) y uno enorme.
        val fuera = tmp.newFile("fuera.xml").apply {
            writeText("""<?xml version="1.0"?><testsuite name="f" tests="50" skipped="0" failures="0" errors="0"></testsuite>""")
        }
        java.nio.file.Files.createSymbolicLink(File(d, "TEST-enlace.xml").toPath(), fuera.toPath())
        java.nio.file.Files.createSymbolicLink(File(d, "TEST-passwd.xml").toPath(), File("/etc/passwd").toPath())
        val fifo = File(d, "x.xml")
        assertEquals(0, ProcessBuilder("mkfifo", fifo.path).start().waitFor())
        java.io.RandomAccessFile(File(d, "TEST-enorme.xml"), "rw").use {
            it.write("""<testsuite name="e" tests="70" failures="0" errors="0">""".toByteArray())
            it.setLength(21L * 1024 * 1024)
        }
        var resultado: Pair<Int, Int>? = null
        val hilo = Thread { resultado = contarPruebas(tmp.root) }.apply { isDaemon = true; start() }
        hilo.join(5_000)
        val colgado = hilo.isAlive
        // Si se colgó en el FIFO, abrirlo para escribir lo suelta.
        if (colgado) runCatching { java.io.FileOutputStream(fifo).close() }
        assertFalse("contarPruebas se colgó", colgado)
        assertEquals(2 to 0, resultado)
    }
}
