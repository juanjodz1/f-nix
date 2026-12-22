package com.fenixasistente.pc.mejora

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LanzadorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val lanzador = LanzadorReal()
    private val path = mapOf("PATH" to (System.getenv("PATH") ?: "/usr/bin:/bin"))

    @Test fun pasaLineasYCodigo() = runBlocking {
        val lineas = mutableListOf<String>()
        val fin = lanzador.correr(listOf("sh", "-c", "echo uno; echo dos >&2; exit 3"), tmp.root, path, 5_000) {
            synchronized(lineas) { lineas += it }
        }
        assertEquals(3, fin.codigo)
        assertTrue(lineas.contains("uno"))
        assertTrue(lineas.contains("dos"))
    }

    @Test fun noHeredaElEntorno() = runBlocking {
        val fin = lanzador.correr(
            listOf("sh", "-c", "echo \"\$A-\${ANTHROPIC_API_KEY:-nada}\""), tmp.root, path + ("A" to "1"), 5_000,
        )
        assertTrue(fin.salida, fin.salida.contains("1-nada"))
    }

    @Test fun usaLaCarpeta() = runBlocking {
        val fin = lanzador.correr(listOf("pwd"), tmp.root, path, 5_000)
        assertEquals(tmp.root.canonicalPath, fin.salida.trim())
    }

    @Test fun cortaAlPasarseDelLimite() = runBlocking {
        val t0 = System.currentTimeMillis()
        val fin = lanzador.correr(listOf("sh", "-c", "sleep 30; true"), tmp.root, path, 300)
        assertEquals(124, fin.codigo)
        assertTrue(System.currentTimeMillis() - t0 < 10_000)
    }

    @Test fun cancelarMataElProceso() = runBlocking {
        val marca = File(tmp.root, "hecho")
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            lanzador.correr(listOf("sh", "-c", "echo \$\$ > pid; sleep 30; touch hecho"), tmp.root, path, 60_000)
        }
        esperarArchivo(File(tmp.root, "pid"))
        job.cancel()
        job.join()
        delay(1_000)
        assertFalse(marca.exists())
    }

    @Test fun programaQueNoExiste() = runBlocking {
        val fin = lanzador.correr(listOf("no-existe-xyz"), tmp.root, path, 5_000)
        assertEquals(127, fin.codigo)
    }

    @Test fun guardaSoloLasUltimas200Lineas() = runBlocking {
        val fin = lanzador.correr(listOf("sh", "-c", "seq 1 500"), tmp.root, path, 5_000)
        val lineas = fin.salida.lines().filter { it.isNotEmpty() }
        assertEquals(200, lineas.size)
        assertEquals("301", lineas.first())
        assertEquals("500", lineas.last())
    }

    private fun vivo(pidArchivo: File): Boolean {
        val pid = pidArchivo.readText().trim().toLong()
        // Un zombi (muerto que nadie recogió, p. ej. sin init en el contenedor) cuenta como muerto.
        val estado = runCatching { File("/proc/$pid/stat").readText().substringAfterLast(')').trim().first() }.getOrNull()
        return estado != null && estado != 'Z'

    }

    /** Espera (como mucho 10 s) a que el script haya escrito su archivo de pid. */
    private suspend fun esperarArchivo(f: File) {
        val hasta = System.currentTimeMillis() + 10_000
        while (!(f.exists() && f.readText().trim().isNotEmpty()) && System.currentTimeMillis() < hasta) delay(20)
        assertTrue("no apareció ${f.name}", f.exists())
    }

    /**
     * Con huérfano que guarda la tubería, el código puede ser 124 (el lector se quedó esperando y saltó el límite)
     * o 0 (el proceso salió antes de que el lector leyera y el JDK vació y cerró la tubería). En ambos casos el
     * huérfano con marca tiene que acabar muerto y la llamada volver pronto.
     */
    @Test fun huerfanoConLaTuberiaAbiertaNoCuelgaYSeMata() = runBlocking {
        val pidArchivo = File(tmp.root, "pid")
        val t0 = System.currentTimeMillis()
        val fin = lanzador.correr(listOf("sh", "-c", "sleep 30 & echo \$! > pid; exit 0"), tmp.root, path, 2_000)
        assertTrue("código ${fin.codigo}", fin.codigo == 0 || fin.codigo == 124)
        assertTrue(System.currentTimeMillis() - t0 < 10_000)
        delay(300)
        assertFalse(vivo(pidArchivo))
    }

    @Test fun huerfanoConMarcaSeMataAunqueElProcesoTermineBien() = runBlocking {
        val pidArchivo = File(tmp.root, "pid")
        val fin = lanzador.correr(listOf("sh", "-c", "sleep 30 >/dev/null 2>&1 & echo \$! > pid; exit 0"), tmp.root, path, 5_000)
        assertEquals(0, fin.codigo)
        delay(300)
        assertFalse(vivo(pidArchivo))
    }

    @Test fun procesoQueCierraLaSalidaRespetaElLimite() = runBlocking {
        val t0 = System.currentTimeMillis()
        val fin = lanzador.correr(listOf("sh", "-c", "exec >&- 2>&-; sleep 30"), tmp.root, path, 500)
        assertEquals(124, fin.codigo)
        assertTrue(System.currentTimeMillis() - t0 < 10_000)
    }

    @Test fun cancelarConHuerfanoVuelveRapidoYLoMata() = runBlocking {
        val pidArchivo = File(tmp.root, "pid")
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            lanzador.correr(listOf("sh", "-c", "sleep 30 & echo \$! > pid; exit 0"), tmp.root, path, 60_000)
        }
        esperarArchivo(pidArchivo)
        val t0 = System.currentTimeMillis()
        job.cancel()
        job.join()
        assertTrue(System.currentTimeMillis() - t0 < 10_000)
        delay(300)
        assertFalse(vivo(pidArchivo))
    }

    /** Orfano que perdió la marca (env -i): guarda su pid en "pid2" y se limpia al final del test. */
    private val sinMarca = "env -i /bin/sh -c 'echo ${'$'}${'$'} > pid2; exec sleep 30' & exit 0"

    private fun limpiarHuerfano() {
        val f = File(tmp.root, "pid2")
        val hasta = System.currentTimeMillis() + 3_000
        while (!(f.exists() && f.readText().trim().isNotEmpty()) && System.currentTimeMillis() < hasta) Thread.sleep(20)
        if (f.exists()) f.readText().trim().toLongOrNull()?.let { ProcessHandle.of(it).ifPresent { p -> p.destroyForcibly() } }
    }

    /** Sin marca no se le puede matar: solo se exige que no cuelgue (0 o 124, según quién gane la carrera). */
    @Test fun huerfanoSinMarcaNoCuelgaPorLimite() = runBlocking {
        try {
            val t0 = System.currentTimeMillis()
            val fin = lanzador.correr(listOf("sh", "-c", sinMarca), tmp.root, path, 300)
            assertTrue("código ${fin.codigo}", fin.codigo == 0 || fin.codigo == 124)
            assertTrue(System.currentTimeMillis() - t0 < 10_000)
        } finally { limpiarHuerfano() }
    }

    @Test fun huerfanoSinMarcaNoCuelgaAlCancelar() = runBlocking {
        try {
            val job = launch(kotlinx.coroutines.Dispatchers.Default) {
                lanzador.correr(listOf("sh", "-c", sinMarca), tmp.root, path, 60_000)
            }
            esperarArchivo(File(tmp.root, "pid2"))
            val t0 = System.currentTimeMillis()
            job.cancel()
            job.join()
            assertTrue(System.currentTimeMillis() - t0 < 10_000)
        } finally { limpiarHuerfano() }
    }
}
