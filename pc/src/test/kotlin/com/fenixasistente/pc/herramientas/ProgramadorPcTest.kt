package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.pc.datos.AlmacenJson
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ProgramadorPcTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun suenaALaHora() = runTest {
        val dao = AlmacenJson(File(tmp.root, "d.json")).recordatorios
        val avisos = mutableListOf<String>()
        val p = ProgramadorPc(dao, { _, texto -> avisos += texto }, backgroundScope, ahora = { testScheduler.currentTime })
        val r = Recordatorio(mensaje = "apagar la estufa", cuando = 60_000)
        assertTrue(p.programar(r.copy(id = dao.insertar(r))))
        advanceTimeBy(59_000); runCurrent()
        assertTrue(avisos.isEmpty())
        advanceTimeBy(2_000); runCurrent()
        assertEquals(listOf("apagar la estufa"), avisos)
        assertTrue(dao.pendientes().isEmpty())
    }

    @Test fun vencidoAlIniciarSeAvisaComoPasado() = runTest {
        val dao = AlmacenJson(File(tmp.root, "d.json")).recordatorios
        dao.insertar(Recordatorio(mensaje = "llamar a mamá", cuando = 0))
        dao.insertar(Recordatorio(mensaje = "más tarde", cuando = 500_000))
        val avisos = mutableListOf<String>()
        advanceTimeBy(100_000)
        val p = ProgramadorPc(dao, { _, texto -> avisos += texto }, backgroundScope, ahora = { testScheduler.currentTime })
        p.rearmarAlIniciar(); runCurrent()
        assertEquals(listOf("Se te pasó: llamar a mamá"), avisos)
        advanceTimeBy(400_001); runCurrent()
        assertEquals(listOf("Se te pasó: llamar a mamá", "más tarde"), avisos)
    }
}
