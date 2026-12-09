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
