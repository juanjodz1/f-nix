package com.fenixasistente.app.panel

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.LocalDate

class RepositorioPanelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val cuenta = CuentaCorreo("alguien@example.com", "clave-de-prueba")
    private val archivo by lazy { File(tmp.root, "panel/panel.txt") }
    private val copia by lazy { CopiaPanelMovil(archivo) }
    private var llamadas = 0

    private fun repo(cuenta: CuentaCorreo? = this.cuenta, dia: Int = 23, buzon: BuzonPanel) =
        RepositorioPanel({ cuenta }, BuzonPanel { c -> llamadas++; buzon.leer(c) }, copia, hoy = { LocalDate.of(2026, 12, dia) })

    @Test fun sinCuentaNoSeConecta() = runTest {
        val r = repo(cuenta = null, buzon = { error("no debía conectarse") })
        assertEquals(EstadoPanel.SinCuenta, r.actualizar())
        assertEquals(0, llamadas)
        assertEquals(EstadoPanel.SinCuenta, r.estado.value)
    }

    @Test fun elDeHoyYGuardaLaCopia() = runTest {
        val e = repo(buzon = { BORRADOR_PRUEBA }).actualizar()
        assertTrue(e is EstadoPanel.Hoy)
        assertEquals(LocalDate.of(2026, 12, 23), (e as EstadoPanel.Hoy).panel.fecha)
        assertEquals(BORRADOR_PRUEBA, archivo.readText())
    }

    @Test fun unBorradorDeOtroDiaEsViejo() = runTest {
        val e = repo(dia = 24, buzon = { BORRADOR_PRUEBA }).actualizar()
        assertEquals(Motivo.DE_OTRO_DIA, (e as EstadoPanel.Viejo).motivo)
    }

    @Test fun sinInternetMuestraLaUltimaCopia() = runTest {
        copia.guardar(borradorDel(22))
        val e = repo(buzon = { throw IOException("sin red") }).actualizar()
        assertEquals(EstadoPanel.Viejo(leerPanelDe(borradorDel(22)), Motivo.SIN_RED), e)
    }

    @Test fun conLaClaveRechazadaMuestraLaCopiaYLoDice() = runTest {
        copia.guardar(borradorDel(22))
        val e = repo(buzon = { throw ClaveRechazada() }).actualizar()
        assertEquals(Motivo.CLAVE_RECHAZADA, (e as EstadoPanel.Viejo).motivo)
    }

    @Test fun laCopiaDeHoySigueSiendoDeHoyAunqueFalleLaRed() = runTest {
        copia.guardar(BORRADOR_PRUEBA)
        assertTrue(repo(buzon = { throw IOException() }).actualizar() is EstadoPanel.Hoy)
    }

    @Test fun sinCopiaYSinRedNoHayNada() = runTest {
        assertEquals(EstadoPanel.Nada(Motivo.SIN_RED), repo(buzon = { throw IOException() }).actualizar())
        assertEquals(EstadoPanel.Nada(Motivo.CLAVE_RECHAZADA), repo(buzon = { throw ClaveRechazada() }).actualizar())
        assertEquals(EstadoPanel.Nada(Motivo.SIN_BORRADOR), repo(buzon = { null }).actualizar())
    }

    @Test fun unBorradorIlegibleNoPisaLaCopiaBuena() = runTest {
        copia.guardar(borradorDel(22))
        val e = repo(buzon = { "esto no es un panel" }).actualizar()
        assertEquals(Motivo.SIN_BORRADOR, (e as EstadoPanel.Viejo).motivo)
        assertEquals(borradorDel(22), archivo.readText())
    }

    @Test fun guardadaNoSeConecta() {
        copia.guardar(borradorDel(22))
        val r = repo(buzon = { error("no debía conectarse") })
        assertEquals(Motivo.DE_OTRO_DIA, (r.guardada() as EstadoPanel.Viejo).motivo)
        assertEquals(0, llamadas)
        assertEquals(EstadoPanel.SinCuenta, repo(cuenta = null, buzon = { null }).guardada())
    }

    @Test fun olvidarBorraLaCopia() {
        copia.guardar(BORRADOR_PRUEBA)
        repo(buzon = { null }).olvidar()
        assertFalse(archivo.exists())
        assertNull(copia.leer())
    }

    @Test fun quitarMientrasActualizaNoReescribeLaCopia() = runTest {
        var r: RepositorioPanel? = null
        r = repo(buzon = { r!!.olvidar(); BORRADOR_PRUEBA })
        assertEquals(EstadoPanel.SinCuenta, r.actualizar())
        assertFalse(archivo.exists())
        assertEquals(EstadoPanel.SinCuenta, r.estado.value)
    }

    private fun leerPanelDe(t: String) = leerPanel(t)!!
}
