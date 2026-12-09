package com.fenixasistente.pc.voz

import com.fenixasistente.app.voz.ResultadoOido
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EstadoVozTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun crear(vararg rutas: String) = rutas.forEach { File(tmp.root, it).apply { parentFile.mkdirs(); writeText("x") } }
    private val todo = arrayOf(
        "whisper-server", "ggml-large-v3-turbo-q5_0.bin", "piper/piper",
        "es_MX-claude-high.onnx", "es_MX-claude-high.onnx.json", "vosk/.listo", "vosk/m/am/final.mdl",
    )

    @Test fun carpetaVaciaNoTieneNada() {
        val e = revisarVoz(tmp.root)
        assertEquals(EstadoVoz(oido = false, voz = false, frase = false), e)
        assertEquals(MENSAJE_SIN_VOZ, e.falta)
    }

    @Test fun todoInstalado() {
        crear(*todo)
        val e = revisarVoz(tmp.root)
        assertEquals(EstadoVoz(oido = true, voz = true, frase = true), e)
        assertNull(e.falta)
    }

    @Test fun faltaSoloLaVozDePiper() {
        crear(*todo.filterNot { it.startsWith("es_MX") }.toTypedArray())
        assertEquals(EstadoVoz(oido = true, voz = false, frase = true), revisarVoz(tmp.root))
    }

    @Test fun sinVozDiceComoInstalar() = runBlocking {
        assertEquals(ResultadoOido.Error(MENSAJE_SIN_VOZ), OidoSinVoz.escuchar(1000))
    }
}
