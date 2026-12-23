package com.fenixasistente.app.panel

import com.fenixasistente.app.idioma.Idioma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

// Todo inventado: el repositorio es público.
private const val BORRADOR = "FECHA: 2026-12-23\r\nPANEL: AbCdEfGhIjKlMnOp\r\n\r\nPARA LEER:\r\nHoy sale «La cinta»\r\n a las 6.\r\n\r\n" +
    "DATOS:\r\nResumen: Hoy salen dos videos.\r\n"

private val DATOS = """
    Resumen: Hoy salen dos videos.

    Decisiones pendientes:
    - Proyecto A: ¿Cambiamos el título? Explicación larga
    que Gmail partió en dos líneas.
    - Proyecto B: ¿Subimos el corto?

    Avisos:
    - Proyecto B: un video sigue con 0 vistas.

    Publicaciones de hoy y los próximos días (hora de Bogotá):
    - 23/12 18:00 Proyecto A, TikTok e Instagram: Título. Listo.
    - 24/12 09:00 Proyecto B, YouTube: Otro título.

    Proyectos:
    - Proyecto A: descripción. Sigue: algo.

    Ideas de video pendientes (Proyecto A):
    - Idea uno
    - Idea dos

    Fuentes que fallaron:
    - Estadísticas de prueba
""".trimIndent()

class PanelNucleoTest {
    // ---------- El borrador ----------

    @Test fun leeElBorrador() {
        val p = leerPanel(BORRADOR)!!
        assertEquals(LocalDate.of(2026, 12, 23), p.fecha)
        assertEquals("https://claude.ai/artifact/AbCdEfGhIjKlMnOp", p.enlace)
        assertEquals("Hoy sale «La cinta» a las 6.", p.leer)
        assertEquals("Resumen: Hoy salen dos videos.", p.datos)
    }

    @Test fun borradorMaloEsNull() {
        for (t in listOf("", "hola", "FECHA: ayer\nPARA LEER:\nx", "PARA LEER:\nx")) assertNull(t, leerPanel(t))
    }

    @Test fun elEnlaceNoLlevaAOtroSitio() {
        for (t in listOf("https://malo.com/abcdefghij", "../../abcdefghijk", "abc", "abcdefghij klm", "abcdefghij?x=1", "abcdefghij/../x"))
            assertNull(t, enlaceDe(t))
        assertEquals("https://claude.ai/artifact/AbCdEfGhIjKlMnOp", enlaceDe("AbCdEfGhIjKlMnOp"))
    }

    // ---------- DATOS ----------

    @Test fun leeLasSeisSecciones() {
        val d = leerDatos(DATOS)
        assertEquals("Hoy salen dos videos.", d.resumen)
        assertEquals(
            listOf(TipoSeccion.DECISIONES, TipoSeccion.AVISOS, TipoSeccion.PUBLICACIONES, TipoSeccion.PROYECTOS, TipoSeccion.IDEAS,
                TipoSeccion.FALLOS),
            d.secciones.map { it.tipo },
        )
        assertEquals("Ideas de video pendientes (Proyecto A)", d.secciones[4].titulo)
        assertEquals(listOf("Idea uno", "Idea dos"), d.secciones[4].elementos)
        assertEquals(2, d.secciones[2].elementos.size)
        assertEquals("Proyecto A: descripción. Sigue: algo.", d.secciones[3].elementos.single())
    }

    @Test fun unaLineaPartidaSeUneAlElementoAnterior() {
        val d = leerDatos(DATOS)
        assertEquals(
            listOf("Proyecto A: ¿Cambiamos el título? Explicación larga que Gmail partió en dos líneas.", "Proyecto B: ¿Subimos el corto?"),
            d.secciones[0].elementos,
        )
        assertEquals("Hoy salen dos videos y algo más.", leerDatos("Resumen: Hoy salen dos videos\ny algo más.").resumen)
    }

    @Test fun seccionDesconocidaConSuTitulo() {
        val d = leerDatos("Cosas del gato:\n- Comprar arena\n\nAlertas:\n- Algo raro")
        assertEquals(Seccion("Cosas del gato", TipoSeccion.OTRA, listOf("Comprar arena")), d.secciones[0])
        assertEquals(TipoSeccion.AVISOS, d.secciones[1].tipo)
    }

    @Test fun textoVacioSinSecciones() {
        assertEquals(DatosPanel(null, emptyList()), leerDatos(""))
        assertEquals(DatosPanel(null, emptyList()), leerDatos("  \n\n "))
        // Una sección sin elementos no se muestra.
        assertEquals(emptyList<Seccion>(), leerDatos("Avisos:\n\n").secciones)
    }

    @Test fun elementosConOtrasViñetasYSinSeccion() {
        val d = leerDatos("• Suelto uno\n* Suelto dos")
        assertEquals(listOf("Suelto uno", "Suelto dos"), d.secciones.single().elementos)
        assertEquals(TipoSeccion.OTRA, d.secciones.single().tipo)
    }

    // ---------- Atajos de voz ----------

    @Test fun atajosEnLosCuatroIdiomas() {
        val casos = listOf(
            Triple("Abre mi panel", Idioma.ES, "abrir"), Triple("Fénix, ábreme el panel por favor", Idioma.ES, "abrir"),
            Triple("¿Qué tengo hoy?", Idioma.ES, "hoy"), Triple("léeme mi panel", Idioma.ES, "hoy"),
            Triple("apri il mio pannello", Idioma.IT, "abrir"), Triple("cosa ho oggi", Idioma.IT, "hoy"),
            Triple("ouvre mon panneau", Idioma.FR, "abrir"), Triple("qu'est-ce que j'ai aujourd'hui", Idioma.FR, "hoy"),
            Triple("open my dashboard", Idioma.EN, "abrir"), Triple("What do I have today?", Idioma.EN, "hoy"),
        )
        for ((t, i, esperado) in casos) assertEquals(t, esperado, atajoPanelBasico(t, i))
        for (t in listOf("abre Spotify", "¿qué recordatorios tengo hoy?", "pregúntale a contenido qué hago", ""))
            assertNull(t, atajoPanelBasico(t, Idioma.ES))
    }
}
