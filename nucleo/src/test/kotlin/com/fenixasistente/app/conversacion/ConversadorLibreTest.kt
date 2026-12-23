package com.fenixasistente.app.conversacion

import com.fenixasistente.app.asistente.EventoTurno
import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reloj falso en milisegundos. */
private class RelojFalso { var ms = 0L }

/**
 * Oído para la ventana de cancelar: apunta las llamadas a escucharEn y devuelve [respuesta] (null = espera para siempre).
 * Antes de responder adelanta [reloj] en [tarda] ms (lo que duró la escucha).
 */
private class OidoVentana(private val respuesta: ResultadoOido?, private val reloj: RelojFalso? = null, private val tarda: Long = 10_000L) : Oido {
    val esperas = mutableListOf<Long>()
    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = ResultadoOido.Silencio
    override suspend fun escucharEn(maxSilencioMs: Long, idioma: Idioma): ResultadoOido {
        esperas += maxSilencioMs
        reloj?.let { it.ms += tarda }
        return respuesta ?: CompletableDeferred<ResultadoOido>().await()
    }
    override fun cancelar() {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConversadorLibreTest {
    private class Cuenta { var hechas = 0; var canceladas = 0 }

    private fun accion(c: Cuenta, modo: SinPreguntar, aviso: String? = null) = AccionPendiente(
        "Correo a mamá", "¿Envío el correo a mamá?", alCancelar = { c.canceladas++ }, sinPreguntar = modo, aviso = aviso,
    ) { c.hechas++; "Enviado." }

    private fun crear(oido: Oido, voz: VozFalsa, alcance: TestScope, a: AccionPendiente, reloj: RelojFalso = RelojFalso()) = Conversador(
        oido = oido, voz = voz,
        responder = { _, _ -> flowOf(EventoTurno.UsandoHerramienta("enviar_correo"), EventoTurno.HacerSinPreguntar(a), EventoTurno.Fin) },
        segundosConversacion = { 7 }, alcance = alcance.backgroundScope,
        relojMs = { reloj.ms },
    )

    private val aviso = "Envío el correo a mamá en 10 segundos; di «cancela» para pararlo."

    @Test fun alMomentoEjecutaSinEscuchar() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val voz = VozFalsa(); val oido = OidoVentana(ResultadoOido.Silencio)
        val vm = crear(oido, voz, this, accion(c, SinPreguntar.AL_MOMENTO))
        vm.enviarTexto("mueve la foto"); advanceUntilIdle()
        assertEquals(1, c.hechas)
        assertTrue(oido.esperas.isEmpty())
        assertEquals("Enviado.", voz.dicho.last())
        assertNull(vm.estado.value.confirmacion)
    }

    @Test fun conAvisoYSilencioEjecuta() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val voz = VozFalsa(); val reloj = RelojFalso()
        val oido = OidoVentana(ResultadoOido.Silencio, reloj, tarda = 10_000L)
        val vm = crear(oido, voz, this, accion(c, SinPreguntar.CON_AVISO, aviso), reloj)
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(listOf(aviso, "Enviado."), voz.dicho)
        assertEquals(listOf(10_000L), oido.esperas)
        assertEquals(1, c.hechas)
        assertEquals(0, c.canceladas)
        assertNull(vm.estado.value.confirmacion)
    }

    @Test fun conAvisoYCualquierPalabraCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val voz = VozFalsa()
        val vm = crear(OidoVentana(ResultadoOido.Texto("qué bonito día")), voz, this, accion(c, SinPreguntar.CON_AVISO, aviso))
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(0, c.hechas)
        assertEquals(1, c.canceladas)
        assertEquals("Cancelado.", voz.dicho.last())
        assertNull(vm.estado.value.confirmacion)
    }

    @Test fun conAvisoYSilencioTempranoCancela() = runTest(UnconfinedTestDispatcher()) {
        // El oído del PC filtra «gracias», «música» o vacío como Silencio al segundo: algo se oyó, así que se cancela.
        val c = Cuenta(); val voz = VozFalsa(); val reloj = RelojFalso()
        val vm = crear(OidoVentana(ResultadoOido.Silencio, reloj, tarda = 0L), voz, this, accion(c, SinPreguntar.CON_AVISO, aviso), reloj)
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(0, c.hechas)
        assertEquals(1, c.canceladas)
        assertEquals("Cancelado.", voz.dicho.last())
        assertNull(vm.estado.value.confirmacion)
    }

    @Test fun conAvisoYSilencioAntesDelMargenCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val reloj = RelojFalso()
        val vm = crear(OidoVentana(ResultadoOido.Silencio, reloj, tarda = 9_000L), VozFalsa(), this, accion(c, SinPreguntar.CON_AVISO, aviso), reloj)
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(0, c.hechas)
    }

    @Test fun conAvisoYSilencioDentroDelMargenEjecuta() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val reloj = RelojFalso()
        val vm = crear(OidoVentana(ResultadoOido.Silencio, reloj, tarda = 9_500L), VozFalsa(), this, accion(c, SinPreguntar.CON_AVISO, aviso), reloj)
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(1, c.hechas)
    }

    @Test fun conAvisoYUnSiTambienCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta()
        val vm = crear(OidoVentana(ResultadoOido.Texto("sí")), VozFalsa(), this, accion(c, SinPreguntar.CON_AVISO, aviso))
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(0, c.hechas)
    }

    @Test fun conAvisoYErrorDelOidoCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val voz = VozFalsa()
        val vm = crear(OidoVentana(ResultadoOido.Error("micrófono")), voz, this, accion(c, SinPreguntar.CON_AVISO, aviso))
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(0, c.hechas)
        assertEquals(1, c.canceladas)
        assertEquals("Cancelado.", voz.dicho.last())
    }

    @Test fun conAvisoYBotonCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val voz = VozFalsa()
        val vm = crear(OidoVentana(null), voz, this, accion(c, SinPreguntar.CON_AVISO, aviso))
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertNotNull(vm.estado.value.confirmacion)
        vm.cancelar(); advanceUntilIdle()
        vm.cancelar(); advanceUntilIdle()
        assertEquals(0, c.hechas)
        assertEquals(1, c.canceladas)
        assertEquals("Cancelado.", voz.dicho.last())
        assertNull(vm.estado.value.confirmacion)
    }

    @Test fun conAvisoSinFrasePideElSi() = runTest(UnconfinedTestDispatcher()) {
        // Por si llega mal armada: sin frase de aviso no hay ventana, se pregunta como siempre (y el silencio cancela).
        val c = Cuenta(); val voz = VozFalsa()
        val vm = crear(OidoVentana(ResultadoOido.Silencio), voz, this, accion(c, SinPreguntar.CON_AVISO, null))
        vm.enviarTexto("escríbele a mamá"); advanceUntilIdle()
        assertEquals(0, c.hechas)
        assertEquals(listOf("¿Envío el correo a mamá?", "Cancelado."), voz.dicho)
    }

    @Test fun laSiguienteAccionEncadenadaSiguePidiendoElSi() = runTest(UnconfinedTestDispatcher()) {
        val c = Cuenta(); val voz = VozFalsa(); var segunda = 0
        val otra = AccionPendiente("Otra", "¿Hago la otra?") { segunda++; "Hecha." }
        val a = AccionPendiente("Mover", "¿Muevo?", siguiente = { otra }, sinPreguntar = SinPreguntar.AL_MOMENTO) { c.hechas++; "Movida." }
        val vm = crear(OidoVentana(ResultadoOido.Silencio), voz, this, a)
        vm.enviarTexto("mueve"); advanceUntilIdle()
        assertEquals(1, c.hechas)
        assertEquals(0, segunda)
        assertEquals(listOf("Movida.", "¿Hago la otra?", "Cancelado."), voz.dicho)
    }

    @Test fun laPrimeraEsDirectaLaSiguienteNo() = runTest(UnconfinedTestDispatcher()) {
        val vistos = mutableListOf<Pair<String, Boolean>>()
        val vm = Conversador(
            oido = OidoFalso(ResultadoOido.Texto("uno"), ResultadoOido.Texto("dos"), ResultadoOido.Silencio), voz = VozFalsa(),
            responder = { t, d -> vistos += t to d; flowOf(EventoTurno.Fragmento("ok"), EventoTurno.Fin) },
            segundosConversacion = { 7 }, alcance = backgroundScope,
        )
        vm.activadoPorVoz(); advanceUntilIdle()
        assertEquals(listOf("uno" to true, "dos" to false), vistos)
        vistos.clear()
        vm.enviarTexto("tres"); advanceUntilIdle()
        assertEquals(listOf("tres" to true), vistos)
    }

    @Test fun microfonoEInicioRapidoTambienSonDirectos() = runTest(UnconfinedTestDispatcher()) {
        val vistos = mutableListOf<Pair<String, Boolean>>()
        val oido = OidoFalso(ResultadoOido.Texto("a"), ResultadoOido.Texto("b"), ResultadoOido.Silencio,
            ResultadoOido.Texto("c"), ResultadoOido.Silencio)
        val vm = Conversador(
            oido = oido, voz = VozFalsa(),
            responder = { t, d -> vistos += t to d; flowOf(EventoTurno.Fragmento("ok"), EventoTurno.Fin) },
            segundosConversacion = { 7 }, alcance = backgroundScope,
        )
        vm.microfono(); advanceUntilIdle()
        vm.inicioRapido(); advanceUntilIdle()
        assertEquals(listOf("a" to true, "b" to false, "c" to true), vistos)
    }
}
