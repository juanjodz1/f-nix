package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.pc.sistema.CanalAudio
import com.fenixasistente.pc.sistema.Microfono
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Vosk de verdad con la voz de Piper. Se salta sin FENIX_VOSK (carpeta del modelo descomprimido), FENIX_PIPER y FENIX_VOZ.
 * (Con espeak-ng 1.51 Vosk oye «felipe despierta»: por eso se usa Piper.)
 */
class DetectorVoskIntegracionTest {
    private val modelo = System.getenv("FENIX_VOSK")?.let(::File)
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun fin() = alcance.cancel()

    private fun detecta(frase: String): Boolean = runBlocking {
        val audio = silencio(1.0) + decirConPiper(frase) + silencio(2.0)
        val mic = Microfono {
            object : CanalAudio {
                val f = FuenteFalsa(audio)
                override suspend fun leer(buffer: ShortArray) = f.leer(buffer)
                override fun close() {}
            }
        }
        val d = DetectorPc(mic, FabricaVosk(modelo!!), { Sensibilidad.MEDIA }, alcance, espera = { 60_000L })
        d.empezar()
        val r = withTimeoutOrNull(5000) { d.detecciones.first() } != null
        d.parar()
        r
    }

    @Test fun oyeLaFraseYNoOtraCosa() {
        assumeTrue(modelo?.isDirectory == true && piperDePrueba != null)
        assertEquals(true, detecta("Fénix, despierta."))
        assertEquals(false, detecta("El fénix renace."))
        assertEquals(false, detecta("Despierta, que es tarde."))
    }
}
