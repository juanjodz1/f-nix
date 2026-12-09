package com.fenixasistente.pc

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstanciaTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun segundaInstanciaNoArranca() {
        val candado = File(tmp.root, "fenix/fenix.lock")
        val primera = tomarInstancia(candado)
        assertNotNull(primera)
        assertNull(tomarInstancia(candado))
        primera!!.close()
        val otra = tomarInstancia(candado)
        assertNotNull(otra)
        otra!!.close()
    }
}
