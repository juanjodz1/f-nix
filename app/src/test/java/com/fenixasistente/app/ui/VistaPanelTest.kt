package com.fenixasistente.app.ui

import com.fenixasistente.app.panel.BORRADOR_PRUEBA
import com.fenixasistente.app.panel.EstadoPanel
import com.fenixasistente.app.panel.Motivo
import com.fenixasistente.app.panel.Seccion
import com.fenixasistente.app.panel.TipoSeccion
import com.fenixasistente.app.panel.leerPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VistaPanelTest {
    private val panel = leerPanel(BORRADOR_PRUEBA)!!

    @Test fun fechaEnPalabras() {
        assertEquals("miércoles 23 de diciembre", fechaLarga(LocalDate.of(2026, 12, 23)))
        assertEquals("jueves 1 de enero", fechaLarga(LocalDate.of(2026, 1, 1)))
    }

    @Test fun elementoConEncabezado() {
        assertEquals("Proyecto A" to "¿Cambiamos el título?", partirElemento("Proyecto A: ¿Cambiamos el título?"))
        assertEquals("23/12 18:00 Proyecto A, TikTok" to "Título. Listo.", partirElemento("23/12 18:00 Proyecto A, TikTok: Título. Listo."))
        assertEquals(null to "Idea uno", partirElemento("Idea uno"))
        // Lo que sigue al encabezado empieza con mayúscula, como una frase.
        assertEquals("Proyecto Sol" to "Un video sigue con 0 vistas.", partirElemento("Proyecto Sol: un video sigue con 0 vistas."))
        assertEquals("23/12 18:00 Proyecto Luna, TikTok e Instagram" to "«La cinta». Listo.",
            partirElemento("23/12 18:00 Proyecto Luna, TikTok e Instagram: «La cinta». Listo."))
        // Un «:» muy adentro no es un encabezado.
        val largo = "Esto es una frase larga que no tiene encabezado y sigue y sigue y sigue un rato: luego algo"
        assertEquals(null to largo, partirElemento(largo))
    }

    @Test fun seccionesEnElOrdenDelPanel() {
        val s = listOf(
            Seccion("Fuentes que fallaron", TipoSeccion.FALLOS, listOf("x")), Seccion("Ideas", TipoSeccion.IDEAS, listOf("x")),
            Seccion("Otra cosa", TipoSeccion.OTRA, listOf("x")), Seccion("Avisos", TipoSeccion.AVISOS, listOf("x")),
            Seccion("Decisiones pendientes", TipoSeccion.DECISIONES, listOf("x")),
        )
        assertEquals(listOf(TipoSeccion.DECISIONES, TipoSeccion.AVISOS, TipoSeccion.IDEAS, TipoSeccion.OTRA, TipoSeccion.FALLOS),
            ordenar(s).map { it.tipo })
        assertEquals("Publicaciones de la semana", nombreSeccion(Seccion("Publicaciones de hoy", TipoSeccion.PUBLICACIONES, emptyList())))
        assertEquals("Ideas · Proyecto A", nombreSeccion(Seccion("Ideas de video pendientes (Proyecto A)", TipoSeccion.IDEAS, emptyList())))
        assertEquals("Cosas del gato", nombreSeccion(Seccion("Cosas del gato", TipoSeccion.OTRA, emptyList())))
    }

    @Test fun avisoSoloSiNoEsDeHoy() {
        assertNull(avisoPanel(EstadoPanel.Hoy(panel)))
        val viejo = avisoPanel(EstadoPanel.Viejo(panel, Motivo.DE_OTRO_DIA))!!
        assertTrue(viejo, "No es de hoy" in viejo && "miércoles 23 de diciembre" in viejo)
        assertTrue("internet" in avisoPanel(EstadoPanel.Viejo(panel, Motivo.SIN_RED))!!)
        assertTrue("contraseña" in avisoPanel(EstadoPanel.Viejo(panel, Motivo.CLAVE_RECHAZADA))!!)
    }

    @Test fun sinResumenEnDatosSeUsaParaLeer() {
        assertEquals("Hoy salen dos videos.", vistaDe(panel).resumen)
        val sinDatos = panel.copy(datos = "")
        assertEquals(panel.leer, vistaDe(sinDatos).resumen)
        assertEquals(emptyList<Seccion>(), vistaDe(sinDatos).secciones)
    }
}
