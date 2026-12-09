package com.fenixasistente.app.activacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class ModeloVoskTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun zip(vararg entradas: Pair<String, String>): File = tmp.newFile("m.zip").also { f ->
        ZipOutputStream(f.outputStream()).use { z ->
            entradas.forEach { (nombre, texto) -> z.putNextEntry(ZipEntry(nombre)); z.write(texto.toByteArray()); z.closeEntry() }
        }
    }

    @Test
    fun descomprimeYMarcaListo() {
        val destino = File(tmp.root, "vosk")
        val z = zip("vosk-model-small-es-0.42/am/final.mdl" to "x", "vosk-model-small-es-0.42/conf/model.conf" to "y")
        assertTrue(ModeloVosk.descomprimir(z, destino))
        assertTrue(ModeloVosk.listo(destino))
        assertEquals(File(destino, "vosk-model-small-es-0.42"), ModeloVosk.carpetaModelo(destino))
        assertFalse(File(tmp.root, "vosk.tmp").exists())
    }

    @Test
    fun zipCorruptoNoQuedaListo() {
        val destino = File(tmp.root, "vosk")
        val malo = tmp.newFile("malo.zip").apply { writeBytes(Random(1).nextBytes(4096)) }
        assertFalse(ModeloVosk.descomprimir(malo, destino))
        assertFalse(ModeloVosk.listo(destino))
        assertFalse(File(tmp.root, "vosk.tmp").exists())
    }

    @Test
    fun zipSinModeloNoQuedaListo() {
        val destino = File(tmp.root, "vosk")
        assertFalse(ModeloVosk.descomprimir(zip("README" to "hola"), destino))
        assertFalse(ModeloVosk.listo(destino))
    }

    @Test
    fun zipConRutaMaliciosa() {
        val destino = File(tmp.root, "dentro/vosk")
        val z = zip("../../fuera.txt" to "malo", "m/am/final.mdl" to "x")
        assertFalse(ModeloVosk.descomprimir(z, destino))
        assertFalse(File(tmp.root, "fuera.txt").exists())
        assertFalse(ModeloVosk.listo(destino))
    }

    @Test
    fun carpetaVaciaNoEstaLista() = assertFalse(ModeloVosk.listo(File(tmp.root, "nada")))
}
