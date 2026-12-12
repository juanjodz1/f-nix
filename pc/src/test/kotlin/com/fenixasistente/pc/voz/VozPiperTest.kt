package com.fenixasistente.pc.voz

import com.fenixasistente.app.idioma.Idioma
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VozPiperTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun fin() = alcance.cancel()

    @Test fun hablaEnOrden() = runBlocking {
        val dichos = mutableListOf<String>()
        val v = VozEnCola({ t, _, _ -> delay(50); synchronized(dichos) { dichos += t } }, alcance)
        v.decir("Uno.")
        v.decir("Dos.")
        withTimeout(2000) { v.esperarFin() }
        assertEquals(listOf("Uno.", "Dos."), dichos)
    }

    @Test fun callarCortaLaFraseEnCurso() = runBlocking {
        val empezadas = mutableListOf<String>()
        val cortada = CompletableDeferred<Unit>()
        val v = VozEnCola({ t, _, _ ->
            synchronized(empezadas) { empezadas += t }
            try { awaitCancellation() } finally { cortada.complete(Unit) }
        }, alcance)
        v.decir("Larga.")
        v.decir("Otra.")
        delay(100)
        v.callar()
        withTimeout(1000) { cortada.await(); v.esperarFin() }
        delay(200)
        assertEquals(listOf("Larga."), empezadas)
    }

    @Test fun locutorRealSeMataAlCancelar() = runBlocking {
        val dir = Files.createTempDirectory("piperfalso").toFile()
        val falso = File(dir, "piper").apply { writeText("#!/bin/sh\nexec sleep 30\n"); setExecutable(true) }
        val voz = File(dir, "voz.onnx").apply { writeText("") }
        val locutor = LocutorPiper(falso, mapOf(Idioma.ES to ArchivoVoz(voz, 22050)), reproductor = { listOf("sh", "-c", "cat > /dev/null") }, registro = File(dir, "log"))
        val j = alcance.launch { locutor.hablar("Hola.", 1f, Idioma.ES) }
        delay(500)
        j.cancel()
        withTimeout(3000) { j.join() }
        delay(300)
        val vivos = ProcessHandle.current().descendants().filter { it.isAlive }
            .filter { h -> h.info().commandLine().orElse("").let { it.contains(dir.path) || it.contains("cat > /dev/null") || it.contains("sleep 30") } }
            .count()
        assertEquals(0L, vivos)
    }
}

class VozPorIdiomaTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun fin() = alcance.cancel()
    private val dir = Files.createTempDirectory("vozidioma").toFile()

    /** Un piper falso que apunta su modelo y un reproductor falso que apunta la frecuencia. */
    private fun locutor(voces: Map<Idioma, ArchivoVoz>, alFaltar: (Idioma) -> Unit = {}): LocutorPiper {
        val piper = File(dir, "piper").apply { writeText("#!/bin/sh\necho \"$2\" >> ${dir.path}/modelos\ncat > /dev/null\n"); setExecutable(true) }
        return LocutorPiper(piper, voces, reproductor = { r -> listOf("sh", "-c", "echo $r >> ${dir.path}/tasas; cat > /dev/null") },
            registro = File(dir, "log"), alFaltar = alFaltar)
    }
    private fun voz(nombre: String, muestreo: Int) = ArchivoVoz(File(dir, "$nombre.onnx").apply { writeText("") }, muestreo)
    private val es = voz("es_MX-claude-high", 22050)
    private val en = voz("en_US-ryan-high", 22050)
    private val fr = voz("fr_FR-tom-medium", 44100)
    private fun lineas(n: String) = File(dir, n).takeIf { it.exists() }?.readLines() ?: emptyList()

    @Test fun fraseEncoladaGuardaSuIdioma() = runBlocking {
        val dichos = mutableListOf<Pair<String, Idioma>>()
        var actual = Idioma.FR
        val v = VozEnCola({ t, _, i -> delay(30); synchronized(dichos) { dichos += t to i } }, alcance) { actual }
        v.decir("a")
        actual = Idioma.EN
        v.decir("b")
        withTimeout(2000) { v.esperarFin() }
        assertEquals(listOf("a" to Idioma.FR, "b" to Idioma.EN), dichos)
    }

    @Test fun eligeLaVozDelIdioma() = runBlocking {
        locutor(mapOf(Idioma.ES to es, Idioma.EN to en)).hablar("Hello.", 1f, Idioma.EN)
        assertEquals(listOf(en.onnx.path), lineas("modelos"))
        assertEquals(listOf("22050"), lineas("tasas"))
    }

    @Test fun vozFrancesaSuenaA44100() = runBlocking {
        assertTrue(pwPlay(44100).containsAll(listOf("--rate", "44100")))
        locutor(mapOf(Idioma.ES to es, Idioma.FR to fr)).hablar("Bonjour.", 1f, Idioma.FR)
        assertEquals(listOf("44100"), lineas("tasas"))
    }

    @Test fun faltaVozUsaLaEspanolaYAvisaUnaVez() = runBlocking {
        val avisos = mutableListOf<Idioma>()
        val l = locutor(mapOf(Idioma.ES to es), alFaltar = { avisos += it })
        l.hablar("Ciao.", 1f, Idioma.IT)
        l.hablar("Ciao ancora.", 1f, Idioma.IT)
        assertEquals(listOf(es.onnx.path, es.onnx.path), lineas("modelos"))
        assertEquals(listOf(Idioma.IT), avisos)
    }

    @Test fun leerMuestreoDelJson() {
        assertEquals(44100, leerMuestreo(File(dir, "a.json").apply { writeText("""{"audio":{"sample_rate":44100,"quality":"medium"}}""") }))
        assertEquals(22050, leerMuestreo(File(dir, "b.json").apply { writeText("{roto") }))
        assertEquals(22050, leerMuestreo(File(dir, "no-existe.json")))
    }

    @Test fun vocesInstaladasSoloLasQueEstan() {
        val c = Files.createTempDirectory("voces").toFile()
        for (n in listOf("es_MX-claude-high", "en_US-ryan-high")) {
            File(c, "$n.onnx").writeText("x")
            File(c, "$n.onnx.json").writeText("""{"audio":{"sample_rate":22050}}""")
        }
        File(c, "fr_FR-tom-medium.onnx").writeText("x") // sin json: no cuenta
        val v = vocesInstaladas(c)
        assertEquals(setOf(Idioma.ES, Idioma.EN), v.keys)
        assertEquals(File(c, "en_US-ryan-high.onnx"), v.getValue(Idioma.EN).onnx)
    }
}

class VozOpcionalTest {
    private class VozAnotada : com.fenixasistente.app.voz.Voz {
        val dichas = mutableListOf<String>()
        var calladas = 0
        override fun decir(frase: String) { dichas += frase }
        override suspend fun esperarFin() {}
        override fun callar() { calladas++ }
        override var velocidad = 1f
    }

    @org.junit.Test fun soloHablaConElAjusteEncendido() {
        val base = VozAnotada()
        var activa = true
        val v = VozOpcional(base) { activa }
        v.decir("uno")
        activa = false
        v.decir("dos")
        v.callar()
        org.junit.Assert.assertEquals(listOf("uno"), base.dichas)
        org.junit.Assert.assertEquals("callar siempre llega, por si apagó el ajuste a media frase", 1, base.calladas)
    }
}
