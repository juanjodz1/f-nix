package com.fenixasistente.app.bienvenida

import com.fenixasistente.app.bienvenida.PasoBienvenida.BATERIA
import com.fenixasistente.app.bienvenida.PasoBienvenida.BOLITA
import com.fenixasistente.app.bienvenida.PasoBienvenida.CEREBRO
import com.fenixasistente.app.bienvenida.PasoBienvenida.LISTO
import com.fenixasistente.app.bienvenida.PasoBienvenida.NOMBRE
import com.fenixasistente.app.bienvenida.PasoBienvenida.VOZ
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BienvenidaTest {
    @Test fun ordenLineal() {
        assertEquals(CEREBRO, siguiente(NOMBRE))
        assertEquals(VOZ, siguiente(CEREBRO))
        assertEquals(BOLITA, siguiente(VOZ))
        assertEquals(BATERIA, siguiente(BOLITA))
        assertEquals(LISTO, siguiente(BATERIA))
        assertEquals(LISTO, siguiente(LISTO))
    }
    @Test fun nombreVacioNoAvanza() = assertFalse(puedeAvanzar(NOMBRE, "  \n "))
    @Test fun nombreValidoAvanza() = assertTrue(puedeAvanzar(NOMBRE, "Ana"))
    @Test fun pasosOpcionalesSiempreAvanzan() =
        listOf(CEREBRO, VOZ, BOLITA, BATERIA).forEach { assertTrue(it.name, puedeAvanzar(it, "")) }
    @Test fun avisoDestacadoTextoFijo() = assertEquals(
        "Fénix escuchará el micrófono en segundo plano solo para reconocer “Fénix, despierta”. El audio no sale del teléfono.",
        AVISO_MICROFONO,
    )

    @Test fun apagarNoPideNada() = assertEquals(PasoActivar.DESACTIVAR, alCambiarDespertar(encender = false, detectorListo = true))

    @Test fun sinDetectorNoPidePermisos() =
        assertEquals(PasoActivar.FALTA_DETECTOR, alCambiarDespertar(encender = true, detectorListo = false))

    @Test fun encenderSiempreMuestraElAvisoAntes() =
        assertEquals(PasoActivar.MOSTRAR_AVISO, alCambiarDespertar(encender = true, detectorListo = true))
}
