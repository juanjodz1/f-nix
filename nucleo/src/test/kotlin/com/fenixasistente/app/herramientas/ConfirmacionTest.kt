package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmacionTest {
    private val todos = Idioma.entries.toSet()

    @Test
    fun siConElVerboDeLaAccionTambienVale() {
        for (t in listOf("sí, instálelo", "Sí, bórralo.", "si envialo", "sí, ábrela")) assertTrue(t, Confirmaciones.esSiClaro(t))
        for (t in listOf("sí, olvídalo", "sí, déjalo", "sí, cancélalo", "sí, pero no", "sí, no lo instales")) assertFalse(t, Confirmaciones.esSiClaro(t))
    }

    @Test
    fun siEnCuatroIdiomas() {
        listOf("Yes.", "yes please", "go ahead", "Oui !", "d'accord", "oui, vas-y", "sì", "certo", "confermo", "sí, dale")
            .forEach { assertTrue(it, Confirmaciones.esSiClaro(it, todos)) }
    }

    @Test
    fun siDeOtrosIdiomasNoCuentaEnAndroid() {
        assertFalse(Confirmaciones.esSiClaro("yes"))
        assertFalse(Confirmaciones.esSiClaro("fallo"))
        assertFalse(Confirmaciones.esSiClaro("vai"))
    }

    @Test
    fun noEnOtrosIdiomasNoConfirma() {
        listOf("no", "non", "no thanks", "oui mais non", "yes but wait", "sì ma no", "nope")
            .forEach { assertFalse(it, Confirmaciones.esSiClaro(it, todos)) }
    }

    @Test
    fun numeroEnVozPorIdioma() {
        assertEquals("más 5 7 3", Confirmaciones.numeroEnVoz("+57 3"))
        assertEquals("plus 5 7 3", Confirmaciones.numeroEnVoz("+57 3", Idioma.EN))
        assertEquals("plus 5 7 3", Confirmaciones.numeroEnVoz("+57 3", Idioma.FR))
        assertEquals("più 5 7 3", Confirmaciones.numeroEnVoz("+57 3", Idioma.IT))
    }
}
