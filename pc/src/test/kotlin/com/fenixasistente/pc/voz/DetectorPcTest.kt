package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.pc.sistema.CanalAudio
import com.fenixasistente.pc.sistema.Microfono
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class DetectorPcTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun fin() = alcance.cancel()

    private fun json(conf: Double) =
        "{\"result\":[{\"word\":\"fénix\",\"conf\":$conf},{\"word\":\"despierta\",\"conf\":$conf}],\"text\":\"fénix despierta\"}"

    /** Reconocedor falso: a la 3.ª voz que recibe dice [frase]. */
    private class ReconocedorFalso(private val frase: String) : Reconocedor {
        var vistas = 0
        override fun aceptar(t: ShortArray): Boolean = ++vistas >= 3
        override fun resultado() = frase
        override fun resultadoFinal() = frase
        override fun reiniciar() { vistas = 0 }
        override fun close() {}
    }

    /** Micrófono con voz sin fin (en tiempo casi real); anota si se cerró. */
    private inner class CanalVoz : CanalAudio {
        @Volatile var cerrado = false
        private val fuente = FuenteFalsa(silencio(0.3), senoSinFin = true)
        override suspend fun leer(buffer: ShortArray): Int { if (cerrado) return -1; delay(5); return fuente.leer(buffer) }
        override fun close() { cerrado = true }
    }

    private val canales = mutableListOf<CanalVoz>()
    private val microfono = Microfono { CanalVoz().also { canales += it } }

    @Test fun detectaYSueltaElMicrofono() = runBlocking {
        val d = DetectorPc(microfono, { ReconocedorFalso(json(1.0)) }, { Sensibilidad.MEDIA }, alcance)
        val cerradoAlEmitir = async { d.detecciones.first(); canales.single().cerrado }
        d.empezar()
        assertTrue(withTimeout(3000) { cerradoAlEmitir.await() })
    }

    @Test fun detectaOtraFrase() = runBlocking {
        val para = "{\"result\":[{\"word\":\"fénix\",\"conf\":0.97},{\"word\":\"para\",\"conf\":0.95}],\"text\":\"fénix para\"}"
        val d = DetectorPc(microfono, { ReconocedorFalso(para) }, { Sensibilidad.MEDIA }, alcance,
            frase = com.fenixasistente.pc.escritorio.FRASE_PARA)
        val oida = async { d.detecciones.first() }
        d.empezar()
        withTimeout(3000) { oida.await() }
    }

    @Test fun confianzaBajaNoDetecta() = runBlocking {
        val d = DetectorPc(microfono, { ReconocedorFalso(json(0.5)) }, { Sensibilidad.MEDIA }, alcance)
        d.empezar()
        assertNull(withTimeoutOrNull(800) { d.detecciones.first() })
        d.parar()
    }

    @Test fun pararSueltaUnMicrofonoMudo() = runBlocking {
        val mudos = mutableListOf<CanalMudo>()
        val d = DetectorPc(Microfono { CanalMudo().also { mudos += it } }, { ReconocedorFalso(json(1.0)) },
            { Sensibilidad.MEDIA }, alcance)
        d.empezar()
        withTimeout(2000) { while (mudos.singleOrNull()?.leyendo != true) delay(5) }
        d.parar()
        withTimeout(2000) { while (!mudos.single().cerrado) delay(5) }
    }

    @Test fun registraLoQueOyeConSuSeguridad() = runBlocking {
        val lineas = java.util.concurrent.CopyOnWriteArrayList<String>()
        val d = DetectorPc(microfono, { ReconocedorFalso(json(0.5)) }, { Sensibilidad.MEDIA }, alcance, registro = { lineas += it })
        d.empezar()
        withTimeout(3000) { while (lineas.none { "oí: fénix(0.50) despierta(0.50)" in it }) delay(10) }
        d.parar()
    }

    @Test fun registraSiElMicrofonoNoAbre() = runBlocking {
        val lineas = java.util.concurrent.CopyOnWriteArrayList<String>()
        val d = DetectorPc(Microfono { null }, { ReconocedorFalso(json(1.0)) }, { Sensibilidad.MEDIA }, alcance,
            espera = { 10L }, registro = { lineas += it })
        d.empezar()
        withTimeout(3000) { while (lineas.none { "micrófono" in it }) delay(10) }
        d.parar()
    }

    @Test fun registraCuantoAudioLlega() = runBlocking {
        val lineas = java.util.concurrent.CopyOnWriteArrayList<String>()
        val d = DetectorPc(microfono, { ReconocedorFalso(json(0.5)) }, { Sensibilidad.MEDIA }, alcance,
            registro = { lineas += it }, cadaMsAudio = 200)
        d.empezar()
        withTimeout(3000) { while (lineas.none { it.startsWith("audio:") && !it.startsWith("audio: 0 muestras") }) delay(10) }
        d.parar()
    }

    @Test fun registraSiNoLlegaAudio() = runBlocking {
        val lineas = java.util.concurrent.CopyOnWriteArrayList<String>()
        val d = DetectorPc(Microfono { CanalMudo() }, { ReconocedorFalso(json(1.0)) }, { Sensibilidad.MEDIA }, alcance,
            registro = { lineas += it }, cadaMsAudio = 200)
        d.empezar()
        withTimeout(3000) { while (lineas.none { it.startsWith("audio: 0 muestras") }) delay(10) }
        d.parar()
    }

    @Test fun resumenDeVosk() {
        assertEquals("fénix(0.83) despierta(0.95)",
            resumirVosk("{\"result\":[{\"word\":\"fénix\",\"conf\":0.83},{\"word\":\"despierta\",\"conf\":0.951}],\"text\":\"fénix despierta\"}"))
        assertEquals("[unk]", resumirVosk("{\"text\":\"[unk]\"}"))
        assertNull(resumirVosk("{\"text\":\"\"}"))
        assertNull(resumirVosk("{\"partial\":\"\"}"))
    }

    @Test fun fabricaVoskSinModeloLoRegistra() {
        val lineas = mutableListOf<String>()
        assertNull(FabricaVosk(java.io.File("/no/existe"), registro = { lineas += it }).crear())
        assertTrue(lineas.toString(), lineas.any { "no pude cargar" in it })
    }

    @Test fun microfonoQueFallaReintenta() = runBlocking {
        val intentos = AtomicInteger()
        val d = DetectorPc(Microfono { intentos.incrementAndGet(); null }, { ReconocedorFalso(json(1.0)) },
            { Sensibilidad.MEDIA }, alcance, espera = { 10L })
        d.empezar()
        delay(200)
        d.parar()
        assertTrue("intentos ${intentos.get()}", intentos.get() >= 3)
    }

    @Test fun pararSueltaElMicrofono() = runBlocking {
        val d = DetectorPc(microfono, { ReconocedorFalso(json(0.1)) }, { Sensibilidad.MEDIA }, alcance)
        d.empezar()
        delay(200)
        d.parar()
        delay(200)
        assertEquals(1, canales.size)
        assertTrue(canales.single().cerrado)
    }
}
