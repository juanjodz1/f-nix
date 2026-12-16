package com.fenixasistente.pc.ventanas

import com.fenixasistente.app.idioma.Idioma
import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Rectangle

class BarraEscritorioTest {
    @Test fun rectBarraCentrada() {
        assertEquals(Rectangle(423, 36, 520, 30), rectBarra(1366))
    }

    @Test fun textoBarraEnCuatroIdiomas() {
        assertEquals("🔥 Fénix está usando el PC · paso 7 · di «Fénix, para»", textoBarra(7, Idioma.ES))
        assertEquals("🔥 Fénix sta usando il PC · passo 7 · di' «Fénix, para»", textoBarra(7, Idioma.IT))
        assertEquals("🔥 Fénix utilise le PC · étape 7 · dis «Fénix, para»", textoBarra(7, Idioma.FR))
        assertEquals("🔥 Fénix is using the PC · step 7 · say «Fénix, para»", textoBarra(7, Idioma.EN))
    }
}
