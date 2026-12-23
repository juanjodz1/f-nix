package com.fenixasistente.app.conversacion

import com.fenixasistente.app.asistente.EventoTurno
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.app.voz.Voz
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oído falso: devuelve resultados guionados y apunta con qué tiempo de silencio se le llamó. */
class OidoFalso(vararg resultados: ResultadoOido) : Oido {
    private val cola = ArrayDeque(resultados.toList())
    val llamadas = mutableListOf<Long>()
    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido {
        llamadas += maxSilencioMs
        return cola.removeFirstOrNull() ?: ResultadoOido.Silencio
    }
    override fun cancelar() {}
}

class VozFalsa : Voz {
    val dicho = mutableListOf<String>()
    override var velocidad: Float = 1f
    override fun decir(frase: String) { dicho += frase }
    override suspend fun esperarFin() {}
    override fun callar() {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConversadorTest {
    private fun crear(oido: Oido, voz: Voz, alcance: TestScope) = Conversador(
        oido = oido, voz = voz,
        responder = { t, _ -> flowOf(EventoTurno.Fragmento("Dijiste: "), EventoTurno.Fragmento("$t."), EventoTurno.Fin) },
        segundosConversacion = { 7 },
        alcance = alcance.backgroundScope,
    )

    @Test
    fun anunciarMuestraYDiceSinEscuchar() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso()
        val voz = VozFalsa()
        val vm = crear(oido, voz, this)
        vm.anunciar("Recordatorio: apagar la estufa")
        advanceUntilIdle()
        assertEquals(listOf("Recordatorio: apagar la estufa"), voz.dicho)
        assertEquals(listOf(false), vm.estado.value.mensajes.map { it.delUsuario })
        assertEquals("listo", vm.estado.value.estado)
        assertEquals(0, oido.llamadas.size)
    }

    @Test
    fun respondeYSigueEscuchando7Segundos() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso(ResultadoOido.Texto("hola"), ResultadoOido.Silencio)
        val voz = VozFalsa()
        val vm = crear(oido, voz, this)
        vm.microfono(); advanceUntilIdle()
        assertEquals(listOf("Dijiste: hola."), voz.dicho)
        assertEquals(7000L, oido.llamadas[1])
        assertEquals(listOf(true, false), vm.estado.value.mensajes.map { it.delUsuario })
    }

    @Test
    fun silencioTrasRespuestaVuelveAListo() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso(ResultadoOido.Texto("hola"), ResultadoOido.Silencio)
        val vm = crear(oido, VozFalsa(), this)
        vm.microfono(); advanceUntilIdle()
        assertEquals("listo", vm.estado.value.estado)
        assertEquals(2, oido.llamadas.size)
        assertFalse(vm.estado.value.escuchando)
    }

    @Test
    fun errorDelReconocedorSeMuestraYNoQuedaEscuchando() = runTest(UnconfinedTestDispatcher()) {
        val vm = crear(OidoFalso(ResultadoOido.Error("sin red")), VozFalsa(), this)
        vm.microfono(); advanceUntilIdle()
        assertTrue(vm.estado.value.estado.contains("sin red"))
        assertFalse(vm.estado.value.escuchando)
    }

    @Test
    fun silencioAlPrimerIntentoDiceNoTeEscuche() = runTest(UnconfinedTestDispatcher()) {
        val vm = crear(OidoFalso(ResultadoOido.Silencio), VozFalsa(), this)
        vm.microfono(); advanceUntilIdle()
        assertEquals("no te escuché", vm.estado.value.estado)
    }

    @Test
    fun textoEscritoSeRespondeSinVolverAEscuchar() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso()
        val voz = VozFalsa()
        val vm = crear(oido, voz, this)
        vm.enviarTexto("qué tal"); advanceUntilIdle()
        assertEquals(listOf("Dijiste: qué tal."), voz.dicho)
        assertEquals(0, oido.llamadas.size)
    }

    @Test
    fun muestraLaHerramientaQueEstaUsando() = runTest(UnconfinedTestDispatcher()) {
        val seguir = CompletableDeferred<Unit>()
        val vm = Conversador(
            oido = OidoFalso(), voz = VozFalsa(),
            responder = { _, _ ->
                flow {
                    emit(EventoTurno.UsandoHerramienta("calcular"))
                    seguir.await()
                    emit(EventoTurno.Fragmento("Listo."))
                    emit(EventoTurno.Fin)
                }
            },
            segundosConversacion = { 7 }, alcance = backgroundScope,
        )
        vm.enviarTexto("15 por 23")
        assertEquals("usando calcular…", vm.estado.value.estado)
        seguir.complete(Unit); advanceUntilIdle()
        assertEquals("listo", vm.estado.value.estado)
    }

    @Test
    fun permisoDenegadoLoDice() = runTest(UnconfinedTestDispatcher()) {
        val vm = crear(OidoFalso(), VozFalsa(), this)
        vm.permisoDenegado()
        assertEquals("necesito permiso de micrófono", vm.estado.value.estado)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConversadorSinModeloTest {
    @Test
    fun sinModeloAvisaQueFaltaDescargarlo() = runTest(UnconfinedTestDispatcher()) {
        val vm = Conversador(
            oido = OidoFalso(), voz = VozFalsa(), responder = { _, _ -> flowOf() }, segundosConversacion = { 7 },
            faltaModelo = { true }, alcance = backgroundScope,
        )
        assertEquals("falta descargar el modelo (toca ⚙)", vm.estado.value.estado)
    }

    @Test
    fun alVolverConElModeloYaDescargadoQuitaElAviso() = runTest(UnconfinedTestDispatcher()) {
        var falta = true
        val vm = Conversador(
            oido = OidoFalso(), voz = VozFalsa(), responder = { _, _ -> flowOf() }, segundosConversacion = { 7 },
            faltaModelo = { falta }, alcance = backgroundScope,
        )
        falta = false
        vm.revisarModelo()
        assertEquals("listo", vm.estado.value.estado)
    }

    private class Contador { var veces = 0 }

    private fun conConfirmacion(oido: Oido, voz: Voz, alcance: TestScope, c: Contador, idioma: IdiomaActual = IdiomaActual()) = Conversador(
        oido = oido, voz = voz,
        responder = { _, _ ->
            flowOf(EventoTurno.UsandoHerramienta("borrar_nota"),
                EventoTurno.PedirConfirmacion(com.fenixasistente.app.herramientas.AccionPendiente("Borrar nota 1", "¿Borro la nota 1: pan?") { c.veces++; "Nota borrada." }),
                EventoTurno.Fin)
        },
        segundosConversacion = { 7 },
        alcance = alcance.backgroundScope,
        idioma = idioma,
    )

    private fun todos(i: Idioma) = IdiomaActual(Idioma.entries.toSet()).apply { valor = i }

    /** Conversador que apunta en qué idioma estaba Fénix cuando se le pidió responder. */
    private fun conIdioma(oido: Oido, voz: Voz, alcance: TestScope, idioma: IdiomaActual, vistos: MutableList<Idioma>) = Conversador(
        oido = oido, voz = voz,
        responder = { _, _ -> vistos += idioma.valor; flowOf(EventoTurno.Fragmento("ok"), EventoTurno.Fin) },
        segundosConversacion = { 7 },
        alcance = alcance.backgroundScope,
        idioma = idioma,
    )

    @Test
    fun vozCambiaElIdioma() = runTest(UnconfinedTestDispatcher()) {
        val i = todos(Idioma.ES); val vistos = mutableListOf<Idioma>()
        val vm = conIdioma(OidoFalso(ResultadoOido.Texto("what time is it now", Idioma.EN)), VozFalsa(), this, i, vistos)
        vm.microfono(); advanceUntilIdle()
        assertEquals(listOf(Idioma.EN), vistos)
    }

    @Test
    fun vozCortaDejaLaPistaDeLoQueSeOyo() = runTest(UnconfinedTestDispatcher()) {
        val i = todos(Idioma.ES); val pistas = mutableListOf<Idioma?>()
        val vm = Conversador(
            oido = OidoFalso(ResultadoOido.Texto("pause", Idioma.EN)), voz = VozFalsa(),
            responder = { _, _ -> pistas += i.oido; flowOf(EventoTurno.Fragmento("ok"), EventoTurno.Fin) },
            segundosConversacion = { 7 }, alcance = backgroundScope, idioma = i,
        )
        vm.microfono(); advanceUntilIdle()
        assertEquals(listOf<Idioma?>(Idioma.EN), pistas)
        assertEquals(Idioma.ES, i.valor)
    }

    @Test
    fun vozCortaNoCambia() = runTest(UnconfinedTestDispatcher()) {
        val i = todos(Idioma.FR); val vistos = mutableListOf<Idioma>()
        val vm = conIdioma(OidoFalso(ResultadoOido.Texto("ok", Idioma.EN)), VozFalsa(), this, i, vistos)
        vm.microfono(); advanceUntilIdle()
        assertEquals(listOf(Idioma.FR), vistos)
    }

    @Test
    fun textoEscritoDetectaIdioma() = runTest(UnconfinedTestDispatcher()) {
        val i = todos(Idioma.ES); val vistos = mutableListOf<Idioma>()
        val vm = conIdioma(OidoFalso(), VozFalsa(), this, i, vistos)
        vm.enviarTexto("what is the weather like today"); advanceUntilIdle()
        assertEquals(listOf(Idioma.EN), vistos)
    }

    @Test
    fun confirmacionAceptaYesYNoCambiaIdioma() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val i = todos(Idioma.FR)
        val vm = conConfirmacion(OidoFalso(ResultadoOido.Texto("yes please", Idioma.EN)), VozFalsa(), this, c, i)
        vm.enviarTexto("efface la note un"); advanceUntilIdle()
        assertEquals(1, c.veces)
        assertEquals(Idioma.FR, i.valor)
    }

    @Test
    fun canceladoEnElIdioma() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val vm = conConfirmacion(OidoFalso(ResultadoOido.Texto("no", Idioma.IT)), voz, this, c, todos(Idioma.IT))
        vm.enviarTexto("cancella la nota uno"); advanceUntilIdle()
        assertEquals(0, c.veces)
        assertEquals("Annullato.", voz.dicho.last())
    }

    @Test
    fun androidNoAceptaYes() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val vm = conConfirmacion(OidoFalso(ResultadoOido.Texto("yes")), voz, this, c)
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        assertEquals(0, c.veces)
        assertEquals("Cancelado.", voz.dicho.last())
    }

    @Test
    fun mostrarNoHabla() = runTest(UnconfinedTestDispatcher()) {
        val voz = VozFalsa()
        val vm = conIdioma(OidoFalso(), voz, this, IdiomaActual(), mutableListOf())
        vm.mostrar("Falta la voz")
        advanceUntilIdle()
        assertEquals(listOf("Falta la voz"), vm.estado.value.mensajes.map { it.texto })
        assertTrue(voz.dicho.isEmpty())
    }

    @Test
    fun confirmacionConSiEjecutaUnaVez() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val oido = OidoFalso(ResultadoOido.Texto("Sí."))
        val vm = conConfirmacion(oido, voz, this, c)
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        assertEquals(1, c.veces)
        assertEquals(listOf("¿Borro la nota 1: pan?", "Nota borrada."), voz.dicho)
        assertEquals(10_000L, oido.llamadas.first())
        assertEquals(null, vm.estado.value.confirmacion)
    }

    @Test
    fun confirmacionConSilencioCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val vm = conConfirmacion(OidoFalso(ResultadoOido.Silencio), voz, this, c)
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        assertEquals(0, c.veces)
        assertEquals("Cancelado.", voz.dicho.last())
        assertEquals(null, vm.estado.value.confirmacion)
    }

    @Test
    fun confirmacionConOtraCosaCancela() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val vm = conConfirmacion(OidoFalso(ResultadoOido.Texto("sí, pero no")), voz, this, c)
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        assertEquals(0, c.veces)
        assertEquals("Cancelado.", voz.dicho.last())
    }

    @Test
    fun laConfirmacionSeEscuchaEnElIdiomaDeLaPregunta() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val pedidos = mutableListOf<Idioma?>()
        val oido = object : Oido {
            override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido { pedidos += null; return ResultadoOido.Texto("See.") }
            override suspend fun escucharEn(maxSilencioMs: Long, idioma: Idioma): ResultadoOido { pedidos += idioma; return ResultadoOido.Texto("sí") }
            override fun cancelar() {}
        }
        val vm = conConfirmacion(oido, VozFalsa(), this, c, todos(Idioma.ES))
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        assertEquals(listOf<Idioma?>(Idioma.ES), pedidos)
        assertEquals(1, c.veces)
    }

    @Test
    fun microfonoDuranteConfirmacionLlamaAlCancelar() = runTest(UnconfinedTestDispatcher()) {
        var canceladas = 0; var hechas = 0
        val oido = object : Oido {
            override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = CompletableDeferred<ResultadoOido>().await()
            override fun cancelar() {}
        }
        val vm = Conversador(
            oido = oido, voz = VozFalsa(),
            responder = { _, _ ->
                flowOf(EventoTurno.PedirConfirmacion(com.fenixasistente.app.herramientas.AccionPendiente(
                    "Borrar", "¿Borro?", alCancelar = { canceladas++ }) { hechas++; "Borrado." }), EventoTurno.Fin)
            },
            segundosConversacion = { 7 }, alcance = backgroundScope,
        )
        vm.enviarTexto("borra"); advanceUntilIdle()
        assertTrue(vm.estado.value.confirmacion != null)
        vm.microfono(); advanceUntilIdle()
        assertEquals(null, vm.estado.value.confirmacion)
        assertEquals(1, canceladas)
        assertEquals(0, hechas)
    }

    @Test
    fun botonConfirmarEjecutaAunqueEsteEscuchando() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val oido = object : Oido {
            override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = CompletableDeferred<ResultadoOido>().await()
            override fun cancelar() {}
        }
        val vm = conConfirmacion(oido, voz, this, c)
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        assertTrue(vm.estado.value.confirmacion != null)
        vm.confirmar(); advanceUntilIdle()
        vm.confirmar(); advanceUntilIdle()
        assertEquals(1, c.veces)
        assertEquals("Nota borrada.", voz.dicho.last())
        assertEquals(null, vm.estado.value.confirmacion)
    }

    @Test
    fun botonCancelar() = runTest(UnconfinedTestDispatcher()) {
        val c = Contador(); val voz = VozFalsa()
        val oido = object : Oido {
            override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = CompletableDeferred<ResultadoOido>().await()
            override fun cancelar() {}
        }
        val vm = conConfirmacion(oido, voz, this, c)
        vm.enviarTexto("borra la nota 1"); advanceUntilIdle()
        vm.cancelar(); advanceUntilIdle()
        assertEquals(0, c.veces)
        assertEquals("Cancelado.", voz.dicho.last())
        assertEquals(null, vm.estado.value.confirmacion)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConversadorActivacionTest {
    private var hoy = java.time.LocalDate.of(2026, 12, 8)

    private fun crear(oido: Oido, voz: Voz, alcance: TestScope,
                      responder: (String, Boolean) -> kotlinx.coroutines.flow.Flow<EventoTurno> = { t, _ -> flowOf(EventoTurno.Fragmento("Dijiste: $t."), EventoTurno.Fin) }) =
        Conversador(oido = oido, voz = voz, responder = responder, segundosConversacion = { 7 },
            alcance = alcance.backgroundScope, hoy = { hoy })

    @Test
    fun activadoPorVozConSilencioNoHablaYCuentaCancelada() = runTest(UnconfinedTestDispatcher()) {
        val voz = VozFalsa(); val oido = OidoFalso(ResultadoOido.Silencio)
        val c = crear(oido, voz, this)
        c.activadoPorVoz(); advanceUntilIdle()
        assertTrue(voz.dicho.isEmpty())
        assertEquals(1, c.contadores.value.activaciones)
        assertEquals(1, c.contadores.value.canceladas)
        assertFalse(c.ocupado.value)
        assertEquals("listo", c.estado.value.estado)
    }

    @Test
    fun activadoPorVozConPreguntaResponde() = runTest(UnconfinedTestDispatcher()) {
        val voz = VozFalsa(); val oido = OidoFalso(ResultadoOido.Texto("hola"), ResultadoOido.Silencio)
        val c = crear(oido, voz, this)
        c.activadoPorVoz(); advanceUntilIdle()
        assertEquals(listOf("Dijiste: hola."), voz.dicho)
        assertEquals(8000L, oido.llamadas.first())
        assertEquals(1, c.contadores.value.activaciones)
        assertEquals(0, c.contadores.value.canceladas)
    }

    @Test
    fun ocupadoDuranteElTurno() = runTest(UnconfinedTestDispatcher()) {
        val espera = CompletableDeferred<Unit>()
        val c = crear(OidoFalso(ResultadoOido.Texto("hola"), ResultadoOido.Silencio), VozFalsa(), this,
            responder = { _, _ -> flow { espera.await(); emit(EventoTurno.Fragmento("ya.")); emit(EventoTurno.Fin) } })
        assertFalse(c.ocupado.value)
        c.microfono(); advanceUntilIdle()
        assertTrue(c.ocupado.value)
        espera.complete(Unit); advanceUntilIdle()
        assertFalse(c.ocupado.value)
    }

    @Test
    fun callarCortaSinDecirNada() = runTest(UnconfinedTestDispatcher()) {
        val espera = CompletableDeferred<Unit>()
        val voz = VozFalsa()
        val c = crear(OidoFalso(ResultadoOido.Texto("hola")), voz, this,
            responder = { _, _ -> flow { emit(EventoTurno.Fragmento("Primera frase. ")); espera.await(); emit(EventoTurno.Fragmento("Segunda.")); emit(EventoTurno.Fin) } })
        c.activadoPorVoz(); advanceUntilIdle()
        assertTrue(c.ocupado.value)
        c.callar(); advanceUntilIdle()
        espera.complete(Unit); advanceUntilIdle()
        assertEquals(listOf("Primera frase."), voz.dicho)
        assertFalse(c.ocupado.value)
    }

    @Test
    fun contadoresSeReinicianAlCambiarDeDia() = runTest(UnconfinedTestDispatcher()) {
        val c = crear(OidoFalso(ResultadoOido.Silencio, ResultadoOido.Silencio), VozFalsa(), this)
        c.activadoPorVoz(); advanceUntilIdle()
        hoy = hoy.plusDays(1)
        c.activadoPorVoz(); advanceUntilIdle()
        assertEquals(1, c.contadores.value.activaciones)
        assertEquals(hoy, c.contadores.value.dia)
    }

    @Test
    fun precargarLlamaAlModeloSinBloquear() = runTest(UnconfinedTestDispatcher()) {
        var cargas = 0
        val c = Conversador(OidoFalso(), VozFalsa(), { _, _ -> flowOf(EventoTurno.Fin) }, { 7 }, alcance = backgroundScope,
            precargarModelo = { cargas++ })
        c.precargar(); advanceUntilIdle()
        assertEquals(1, cargas)
    }
}

/** Widget y atajo «Hablar con Fénix»: escuchar en el acto mientras el modelo carga en paralelo. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConversadorInicioRapidoTest {
    @Test
    fun empiezaAEscucharSinEsperarLaCarga() = runTest(UnconfinedTestDispatcher()) {
        val carga = CompletableDeferred<Unit>()
        var cargas = 0
        val oido = OidoFalso()
        val c = Conversador(oido, VozFalsa(), { _, _ -> flowOf(EventoTurno.Fin) }, { 10 }, alcance = backgroundScope,
            precargarModelo = { cargas++; carga.await() })
        c.inicioRapido()
        assertEquals(1, cargas)
        assertEquals(listOf(8_000L), oido.llamadas)   // ya escuchó aunque la carga no termine
        assertFalse(c.contadores.value.activaciones > 0) // no cuenta como «Fénix, despierta»
    }

    @Test
    fun siTerminaDeHablarAntesDeCargarMuestraCargando() = runTest(UnconfinedTestDispatcher()) {
        val carga = CompletableDeferred<Unit>()
        var listo = false
        val voz = VozFalsa()
        val oido = OidoFalso(ResultadoOido.Texto("¿Qué hora es?"))
        val c = Conversador(oido, voz,
            responder = { _, _ -> flow { carga.await(); emit(EventoTurno.Fragmento("Son las 3.")); emit(EventoTurno.Fin) } },
            segundosConversacion = { 10 }, alcance = backgroundScope,
            precargarModelo = { carga.await(); listo = true }, modeloListo = { listo })
        c.inicioRapido()
        assertEquals("cargando el modelo…", c.estado.value.estado)
        carga.complete(Unit); advanceUntilIdle()
        assertEquals(listOf("Son las 3."), voz.dicho)
        assertEquals(listOf(8_000L, 10_000L), oido.llamadas)  // luego sigue escuchando 10 s (modo conversación)
    }

    @Test
    fun conElModeloYaCargadoDicePensando() = runTest(UnconfinedTestDispatcher()) {
        val espera = CompletableDeferred<Unit>()
        val c = Conversador(OidoFalso(ResultadoOido.Texto("hola")), VozFalsa(),
            responder = { _, _ -> flow { espera.await(); emit(EventoTurno.Fin) } },
            segundosConversacion = { 7 }, alcance = backgroundScope, modeloListo = { true })
        c.inicioRapido()
        assertEquals("pensando…", c.estado.value.estado)
        espera.complete(Unit)
    }

    private fun conAccion(oido: Oido, voz: Voz, alcance: TestScope, a: com.fenixasistente.app.herramientas.AccionPendiente) = Conversador(
        oido = oido, voz = voz,
        responder = { _, _ -> flowOf(EventoTurno.UsandoHerramienta("usar_navegador"), EventoTurno.PedirConfirmacion(a), EventoTurno.Fin) },
        segundosConversacion = { 7 },
        alcance = alcance.backgroundScope,
    )

    @Test
    fun confirmacionEncadenadaPideLaSiguiente() = runTest(UnconfinedTestDispatcher()) {
        val hechas = mutableListOf<String>(); val voz = VozFalsa()
        val segunda = com.fenixasistente.app.herramientas.AccionPendiente("Pagar", "¿Pago?") { hechas += "pagar"; "Pagado." }
        val primera = com.fenixasistente.app.herramientas.AccionPendiente(
            "Enviar", "¿Envío?", ejecutar = { hechas += "enviar"; "Enviado." }, siguiente = { segunda },
        )
        val vm = conAccion(OidoFalso(ResultadoOido.Texto("Sí."), ResultadoOido.Texto("Sí.")), voz, this, primera)
        vm.enviarTexto("haz la tarea"); advanceUntilIdle()
        assertEquals(listOf("enviar", "pagar"), hechas)
        assertEquals(listOf("¿Envío?", "Enviado.", "¿Pago?", "Pagado."), voz.dicho)
    }

    @Test
    fun cancelarLlamaAlCancelar() = runTest(UnconfinedTestDispatcher()) {
        var ejecutada = 0; var canceladas = 0; val voz = VozFalsa()
        val a = com.fenixasistente.app.herramientas.AccionPendiente(
            "Enviar", "¿Envío?", ejecutar = { ejecutada++; "Enviado." }, alCancelar = { canceladas++ },
        )
        val vm = conAccion(OidoFalso(ResultadoOido.Texto("no")), voz, this, a)
        vm.enviarTexto("haz la tarea"); advanceUntilIdle()
        assertEquals(0, ejecutada)
        assertEquals(1, canceladas)
    }
}
