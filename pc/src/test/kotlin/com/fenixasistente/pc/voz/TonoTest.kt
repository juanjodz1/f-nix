package com.fenixasistente.pc.voz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TonoTest {
    @Test fun duracionYSinChasquido() {
        val t = tono()
        assertEquals(3307, t.size)
        assertTrue(abs(t.first().toInt()) <= 50)
        assertTrue(abs(t.last().toInt()) <= 50)
        assertTrue(t.maxOf { it.toInt() } > 5000)
    }
}
