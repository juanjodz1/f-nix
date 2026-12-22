package com.fenixasistente.pc.respaldo

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.archivos.PapeleraFalsa
import com.fenixasistente.pc.archivos.PapeleraSistema
import com.fenixasistente.pc.mejora.atajoMejora
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class HerramientaRespaldoTest {
    @get:Rule val tmp = TemporaryFolder()

    private var dia = LocalDate.of(2026, 12, 22)
    private var reinicios = 0
    private val idioma = IdiomaActual(Idioma.entries.toSet())
    private lateinit var fuentes: Fuentes
    private lateinit var planB: File
    private lateinit var usb: File
    private lateinit var nota: File

    @Before fun preparar() {
        fuentes = Fuentes(
            File(tmp.root, "casa/vault"),
            File(tmp.root, "conf/datos.json"),
            File(tmp.root, "conf/ajustes.json"),
        )
        planB = File(tmp.root, "datos/respaldos")
        usb = tmp.newFolder("usb")
        nota = File(fuentes.vault, "a.md").also { it.parentFile.mkdirs(); it.writeText("hoy") }
    }

    private fun respaldador(papelera: PapeleraSistema = PapeleraFalsa(File(tmp.root, "papelera"))) =
        Respaldador({ fuentes }, { usb }, planB, idioma, papelera, { dia }, { dia.atTime(10, 0) })

    private fun herramienta(r: Respaldador = respaldador()) =
        HerramientaRespaldo(r, idioma, { reinicios++ }, { dia })

    private fun copiaDel(n: Int, texto: String) {
        val antes = nota.readText()
        nota.writeText(texto)
        hacerCopia(fuentes, usb, LocalDate.of(2026, 12, n))
        nota.writeText(antes)
    }

    private fun args(accion: String, fecha: String? = null) = JsonObject(
        buildMap {
            put("accion", JsonPrimitive(accion))
            if (fecha != null) put("fecha", JsonPrimitive(fecha))
        },
    )

    private fun ejecutar(h: HerramientaRespaldo, accion: String, fecha: String? = null) =
        runBlocking { h.ejecutar(args(accion, fecha)) }

    private fun texto(r: ResultadoHerramienta) = (r as ResultadoHerramienta.Ok).texto
    private fun accion(r: ResultadoHerramienta): AccionPendiente = (r as ResultadoHerramienta.Confirmar).accion
    private fun si(a: AccionPendiente) = runBlocking { a.ejecutar() }

    private fun atajo(t: String) = herramienta().atajoEn(t, Idioma.entries.toSet())?.args

    @Test fun atajoCopiar() {
        listOf(
            "Fénix, haz una copia de mis recuerdos", "has una copia de tus recuerdos", "respalda mis recuerdos",
            "Félix, haz un respaldo.", "Phoenix fai un backup dei miei ricordi", "Fais une sauvegarde de mes souvenirs",
            "back up my memories",
        ).forEach { assertEquals(it, args("copiar"), atajo(it)) }
    }

    @Test fun atajoRecuperarFechas() {
        fun recuperar(t: String, fecha: String?) = assertEquals(t, args("recuperar", fecha), atajo(t))
        recuperar("recupera mis recuerdos de ayer", "2026-12-21")
        recuperar("recupera mis recuerdos de anteayer", "2026-12-20")
        recuperar("recupera mis recuerdos de hoy", "2026-12-22")
        recuperar("Fénix, recupera mis recuerdos del 20 de diciembre", "2026-12-20")
        recuperar("recupera mis recuerdos del primero de diciembre", "2026-12-01")
        recuperar("recupera mis recuerdos del 30 de diciembre", "2025-12-30")
        recuperar("recupera mis recuerdos", null)
        recuperar("recupera i miei ricordi di ieri", "2026-12-21")
        recuperar("recupera i miei ricordi del 20 dicembre", "2026-12-20")
        recuperar("restaure mes souvenirs d’avant-hier", "2026-12-20")
        recuperar("restaure mes souvenirs du 20 décembre", "2026-12-20")
        recuperar("restore my memories", null)
        recuperar("restore my memories from yesterday", "2026-12-21")
        recuperar("restore my memories from December 20th", "2026-12-20")
    }

    @Test fun atajoDeshacer() {
        listOf(
            "deshaz la recuperación", "Fénix, deshacer la recuperación", "annulla il ripristino",
            "annule la restauration", "Phoenix, undo the restore",
        ).forEach { assertEquals(it, args("deshacer"), atajo(it)) }
    }

    @Test fun atajoNoSeDisparaConOtrasFrases() {
        listOf(
            "tengo buenos recuerdos de ayer", "copia este archivo", "recuerda comprar pan", "deshaz la última mejora",
            "deshaz", "undo the last upgrade", "¿recuperaste mis recuerdos?", "haz una copia del informe",
            "recupera mis recuerdos de la semana pasada", "recupera mis recuerdos del 31 de febrero",
        ).forEach { assertNull(it, atajo(it)) }
        assertNull(atajoMejora("deshaz la recuperación"))
    }

    @Test fun copiarHaceLaCopia() {
        assertEquals("Listo, copié tus recuerdos en la USB.", texto(ejecutar(herramienta(), "copiar")))
        assertEquals(listOf(nombreCopia(dia)), usb.list()!!.toList())
    }

    @Test fun recuperarPideConfirmacionYReinicia() {
        copiaDel(20, "día 20")
        val a = accion(ejecutar(herramienta(), "recuperar", "2026-12-20"))

        assertEquals("Recuperar tus recuerdos del 20 de diciembre", a.resumen)
        assertEquals("¿Recupero tus recuerdos del 20 de diciembre? Reemplaza tus notas de ahora; antes guardo una copia.", a.lectura)
        assertEquals("hoy", nota.readText())
        assertEquals(0, reinicios)

        assertEquals("Recuperé tus recuerdos del 20 de diciembre. Me reinicio para cargarlos.", si(a))
        assertEquals("día 20", nota.readText())
        assertEquals(1, reinicios)
    }

    @Test fun recuperarDiceSiLaCopiaEsDeOtraFecha() {
        copiaDel(20, "día 20")
        val a = accion(ejecutar(herramienta(), "recuperar", "ayer"))
        assertTrue(a.lectura, a.lectura.startsWith("No tengo copia del 21 de diciembre; la más cercana es del 20 de diciembre. ¿Recupero"))
    }

    @Test fun recuperarSinFechaUsaLaMasReciente() {
        copiaDel(18, "día 18")
        copiaDel(20, "día 20")
        si(accion(ejecutar(herramienta(), "recuperar")))
        assertEquals("día 20", nota.readText())
    }

    @Test fun laFechaSeDiceEnElIdiomaYConAñoSiNoEsElActual() {
        hacerCopia(fuentes, usb, LocalDate.of(2025, 12, 30))
        idioma.valor = Idioma.EN
        assertEquals("Restore your memories from December 30, 2025", accion(ejecutar(herramienta(), "recuperar")).resumen)
    }

    @Test fun recuperarSinCopia() {
        assertEquals("No tengo ninguna copia de esa fecha ni de antes.", texto(ejecutar(herramienta(), "recuperar", "ayer")))
        assertEquals(0, reinicios)
    }

    @Test fun unaFechaQueNoSeEntiendeNoRecuperaLaUltima() {
        copiaDel(20, "día 20")
        assertTrue(ejecutar(herramienta(), "recuperar", "la semana pasada") is ResultadoHerramienta.Error)
    }

    @Test fun recuperarQueFallaTambienReinicia() {
        copiaDel(20, "día 20")
        File(fuentes.vault, "sobra.md").writeText("x")
        val rota = object : PapeleraSistema {
            override suspend fun mandar(f: File) = false
        }
        val a = accion(ejecutar(herramienta(respaldador(rota)), "recuperar"))
        assertEquals("No pude recuperar tus recuerdos; tu copia de antes está guardada. Me reinicio.", si(a))
        assertEquals(1, reinicios)
    }

    @Test fun copiaRotaDiceQueNoCambioNada() {
        copiaDel(20, "día 20")
        val a = accion(ejecutar(herramienta(), "recuperar"))
        File(usb, nombreCopia(LocalDate.of(2026, 12, 20))).delete()
        assertEquals("No pude recuperar tus recuerdos; no cambié nada. Me reinicio.", si(a))
        assertEquals("hoy", nota.readText())
        // Fénix ya dejó de guardar: reinicia aunque no se haya tocado nada.
        assertEquals(1, reinicios)
    }

    @Test fun deshacerPideConfirmacionYReinicia() {
        copiaDel(20, "día 20")
        val h = herramienta()
        si(accion(ejecutar(h, "recuperar")))
        dia = LocalDate.of(2026, 12, 23)

        val a = accion(ejecutar(h, "deshacer"))
        assertEquals("¿Deshago la última recuperación? Vuelvo tus notas a como estaban antes.", a.lectura)
        assertEquals("día 20", nota.readText())

        assertEquals("Deshice la última recuperación. Me reinicio para cargar tus notas.", si(a))
        assertEquals("hoy", nota.readText())
        assertEquals(2, reinicios)
    }

    @Test fun deshacerSinRecuperacion() {
        copiaDel(20, "día 20")
        assertEquals("No hay ninguna recuperación que deshacer.", texto(ejecutar(herramienta(), "deshacer")))
        assertEquals(0, reinicios)
    }

    @Test fun laUltimaPreviaEsLaMasNuevaDeLasDosCarpetas() {
        planB.mkdirs()
        File(usb, "Fénix-antes-de-recuperar-2026-12-21-100000.zip").writeText("x")
        val nueva = File(planB, "Fénix-antes-de-recuperar-2026-12-22-090000.zip").apply { writeText("x") }
        assertEquals(nueva, respaldador().ultimaPrevia())
    }

    /** Super+F o el micrófono cancelan el turno: las notas no pueden quedar a medio restaurar. */
    @Test fun cancelarElTurnoNoCortaLaRestauracion() {
        copiaDel(20, "día 20")
        File(fuentes.vault, "sobra.md").writeText("x")
        val empezo = CompletableDeferred<Unit>()
        val sigue = CompletableDeferred<Unit>()
        val falsa = PapeleraFalsa(File(tmp.root, "papelera"))
        val lenta = object : PapeleraSistema {
            override suspend fun mandar(f: File): Boolean {
                empezo.complete(Unit)
                sigue.await()
                return falsa.mandar(f)
            }
        }
        val a = accion(ejecutar(herramienta(respaldador(lenta)), "recuperar"))
        runBlocking {
            val turno = launch { a.ejecutar() }
            empezo.await()
            turno.cancel()
            sigue.complete(Unit)
            turno.cancelAndJoin()
        }
        assertEquals("día 20", nota.readText())
        assertEquals(1, reinicios)
    }

    @Test fun alRestaurarSeLlamaAntesDeRestaurarYReiniciarDespues() {
        copiaDel(20, "día 20")
        val pasos = mutableListOf<String>()
        val h = HerramientaRespaldo(
            respaldador(), idioma, { pasos += "reiniciar:${nota.readText()}" }, { dia },
            alRestaurar = { pasos += "antes:${nota.readText()}" },
        )

        val recuperarlo = accion(ejecutar(h, "recuperar"))
        assertEquals(emptyList<String>(), pasos)
        si(recuperarlo)
        si(accion(ejecutar(h, "deshacer")))

        assertEquals(listOf("antes:hoy", "reiniciar:día 20", "antes:día 20", "reiniciar:hoy"), pasos)
    }

    @Test fun siReiniciarFallaNoDiceQueNoCambioNada() {
        copiaDel(20, "día 20")
        val h = HerramientaRespaldo(respaldador(), idioma, { throw IllegalStateException("roto") }, { dia })

        assertEquals("Recuperé tus recuerdos del 20 de diciembre. Me reinicio para cargarlos.", si(accion(ejecutar(h, "recuperar"))))
        assertEquals("día 20", nota.readText())
    }

    @Test fun laFechaDelModeloAdmiteLasFormasDelAtajo() {
        hacerCopia(fuentes, usb, LocalDate.of(2026, 12, 20))
        hacerCopia(fuentes, usb, LocalDate.of(2026, 12, 21))
        hacerCopia(fuentes, usb, dia)
        fun resumen(fecha: String) = ejecutar(herramienta(), "recuperar", fecha).let {
            (it as? ResultadoHerramienta.Confirmar)?.accion?.resumen
        }
        mapOf(
            22 to listOf("hoy", "oggi", "aujourd'hui", "Today", "2026-12-22"),
            21 to listOf("ayer", "de ayer", "ieri", "hier", "yesterday"),
            20 to listOf(
                "anteayer", "l'altro ieri", "avant-hier", "the day before yesterday", "20 de diciembre", "el 20 de diciembre",
                "del 20 de diciembre", "20 dicembre", "20 décembre", "December 20", "20 December", "2026-12-20",
            ),
        ).forEach { (n, formas) ->
            formas.forEach { assertEquals(it, "Recuperar tus recuerdos del $n de diciembre", resumen(it)) }
        }
    }

    @Test fun conLasNotasEnLaCarpetaPersonalNoRecuperaNiDeshace() {
        val frase = "Tu carpeta de notas es toda tu carpeta personal; elige en Ajustes una carpeta solo para las notas."
        copiaDel(20, "día 20")
        File(usb, "Fénix-antes-de-recuperar-2026-12-21-100000.zip").writeText("x")
        var antes = 0
        val r = Respaldador(
            { fuentes }, { usb }, planB, idioma, PapeleraFalsa(File(tmp.root, "papelera")), { dia }, { dia.atTime(10, 0) },
            fuentes.vault,
        )
        val h = HerramientaRespaldo(r, idioma, { reinicios++ }, { dia }, alRestaurar = { antes++ })

        assertEquals(frase, texto(ejecutar(h, "recuperar")))
        assertEquals(frase, texto(ejecutar(h, "deshacer")))
        assertEquals(frase, texto(ejecutar(h, "copiar")))
        assertEquals(0, antes + reinicios)
        assertEquals("hoy", nota.readText())
    }
}
