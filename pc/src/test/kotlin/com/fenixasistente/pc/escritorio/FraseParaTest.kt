package com.fenixasistente.pc.escritorio

import com.fenixasistente.app.activacion.AceptadorFrase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FraseParaTest {
    private fun json(a: String, b: String) =
        "{\"result\":[{\"word\":\"$a\",\"conf\":0.97},{\"word\":\"$b\",\"conf\":0.95}],\"text\":\"$a $b\"}"

    @Test fun aceptaFenixPara() {
        val a = AceptadorFrase(FRASE_PARA, 0.9f)
        assertTrue(a.acepta(json("fénix", "para")))
        assertFalse(a.acepta(json("fénix", "despierta")))
    }

    @Test fun gramaticaTieneLaFrase() {
        assertTrue(GRAMATICA_PARA, "\"fénix para\"" in GRAMATICA_PARA && "\"[unk]\"" in GRAMATICA_PARA)
    }
}
