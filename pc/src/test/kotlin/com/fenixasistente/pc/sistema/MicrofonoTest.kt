package com.fenixasistente.pc.sistema

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MicrofonoTest {
    @Test fun leeMuestrasDelProceso() = runBlocking {
        val canal = MicrofonoPipeWire(listOf("printf", "\\001\\000\\002\\000\\377\\377")).abrir()!!
        val buf = ShortArray(10)
        var total = 0
        val leidas = mutableListOf<Short>()
        while (true) {
            val n = canal.leer(buf)
            if (n < 0) break
            for (i in 0 until n) leidas += buf[i]
            total += n
        }
        assertEquals(listOf<Short>(1, 2, -1), leidas)
        assertEquals(-1, canal.leer(buf))
        canal.close()
    }

    @Test fun programaInexistenteDaNull() {
        assertNull(MicrofonoPipeWire(listOf("no-existe-xyz")).abrir())
    }
}

/**
 * Sin --raw, pw-record con «-» escribe un archivo .au (big-endian) y pw-play intenta leer «-» como archivo de sonido
 * («sndfile: Format not recognised»). Fénix manda y recibe muestras s16 sueltas: hace falta --raw en los dos.
 */
class ComandosPipeWireTest {
    @org.junit.Test fun grabarYReproducirEnModoRaw() {
        for (c in listOf(PW_RECORD, com.fenixasistente.pc.voz.PW_PLAY)) {
            org.junit.Assert.assertTrue("$c", "--raw" in c)
            org.junit.Assert.assertEquals("$c", "-", c.last())
        }
    }
}

class GrabacionesHuerfanasTest {
    private val args = PW_RECORD.drop(1)

    @org.junit.Test fun soloLasDeFenixSinFenixVivo() {
        // Quedó suelta: su padre ya no es Java (systemd la adoptó) o no tiene padre.
        org.junit.Assert.assertTrue(esGrabacionHuerfana("/usr/bin/pw-record", args, "/usr/lib/systemd/systemd"))
        org.junit.Assert.assertTrue(esGrabacionHuerfana("/usr/bin/pw-record", args, null))
        // La del Fénix abierto (hija de Java) no se toca.
        org.junit.Assert.assertFalse(esGrabacionHuerfana("/usr/bin/pw-record", args, "/usr/lib/jvm/java-21-openjdk/bin/java"))
        // Una grabación tuya, con otros argumentos, tampoco.
        org.junit.Assert.assertFalse(esGrabacionHuerfana("/usr/bin/pw-record", listOf("prueba.wav"), null))
        org.junit.Assert.assertFalse(esGrabacionHuerfana("/usr/bin/pw-play", PW_RECORD.drop(1), null))
    }

    @org.junit.Test fun alSalirNoQuedanHijos() {
        val hijo = ProcessBuilder("sleep", "30").start()
        terminarHijos()
        org.junit.Assert.assertTrue(hijo.waitFor(5, java.util.concurrent.TimeUnit.SECONDS))
    }
}
