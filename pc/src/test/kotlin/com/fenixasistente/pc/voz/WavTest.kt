package com.fenixasistente.pc.voz

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavTest {
    @Test fun cabeceraCorrecta() {
        val b = wav(ShortArray(100))
        assertEquals(244, b.size)
        assertEquals("RIFF", String(b, 0, 4))
        assertEquals("WAVE", String(b, 8, 4))
        val l = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1, l.getShort(22).toInt())       // canales
        assertEquals(16_000, l.getInt(24))             // muestreo
        assertEquals(16, l.getShort(34).toInt())       // bits
        assertEquals(200, l.getInt(40))                // datos
    }
}
