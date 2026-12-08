package com.fenixasistente.app.herramientas

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordatoriosTest {
    private val ahora = LocalDateTime.of(2026, 12, 8, 15, 0)

    // 8 de diciembre de 2026 es martes, 15:00.
    @Test fun mananaALas9() = assertEquals(LocalDateTime.of(2026, 12, 9, 9, 0), calcularMomento(null, "09:00", ahora, "mañana"))
    @Test fun mananaALasMasTardeQueAhora() = assertEquals(LocalDateTime.of(2026, 12, 9, 17, 0), calcularMomento(null, "17:00", ahora, "Mañana"))
    @Test fun pasadoManana() = assertEquals(LocalDateTime.of(2026, 12, 10, 8, 0), calcularMomento(null, "8:00", ahora, "pasado mañana"))
    @Test fun elViernes() = assertEquals(LocalDateTime.of(2026, 12, 11, 17, 0), calcularMomento(null, "17:00", ahora, "viernes"))
    @Test fun elMartesQueYaPasoEsLaOtraSemana() = assertEquals(LocalDateTime.of(2026, 12, 15, 9, 0), calcularMomento(null, "9:00", ahora, "el martes"))
    @Test fun hoyEsComoSinDia() = assertEquals(LocalDateTime.of(2026, 12, 8, 17, 30), calcularMomento(null, "17:30", ahora, "hoy"))
    @Test fun diaSinHoraEsNull() = assertNull(calcularMomento(null, null, ahora, "mañana"))
    @Test fun diaRaroEsNull() = assertNull(calcularMomento(null, "9:00", ahora, "el mes que viene"))

    @Test fun enMinutos() = assertEquals(LocalDateTime.of(2026, 12, 8, 15, 10), calcularMomento("10", null, ahora))
    @Test fun minutosDecimales() = assertEquals(LocalDateTime.of(2026, 12, 8, 15, 1, 30), calcularMomento("1.5", null, ahora))
    @Test fun horaDeHoy() = assertEquals(LocalDateTime.of(2026, 12, 8, 17, 30), calcularMomento(null, "17:30", ahora))
    @Test fun horaAmQueYaPasoEsManana() = assertEquals(LocalDateTime.of(2026, 12, 9, 9, 0), calcularMomento(null, "9:00 am", ahora))
    @Test fun horaPmSinMinutosIgualAAhoraEsManana() = assertEquals(LocalDateTime.of(2026, 12, 9, 15, 0), calcularMomento(null, "3 pm", ahora))
    @Test fun docePmEsMediodia() = assertEquals(LocalDateTime.of(2026, 12, 9, 12, 0), calcularMomento(null, "12:00 pm", ahora))
    @Test fun doceAmEsMedianoche() = assertEquals(LocalDateTime.of(2026, 12, 9, 0, 0), calcularMomento(null, "12 am", ahora))
    @Test fun minutosNegativos() = assertNull(calcularMomento("-5", null, ahora))
    @Test fun horaImposible() = assertNull(calcularMomento(null, "25:00", ahora))
    @Test fun nadaEsNulo() = assertNull(calcularMomento(null, null, ahora))
    @Test fun basura() = assertNull(calcularMomento("diez", "luego", ahora))

    @Test fun frasesDeHora() {
        assertEquals("las 3:10 de la tarde", horaEnVoz(LocalDateTime.of(2026, 12, 8, 15, 10), ahora))
        assertEquals("mañana a las 9:00 de la mañana", horaEnVoz(LocalDateTime.of(2026, 12, 9, 9, 0), ahora))
        assertEquals("las 8:05 de la noche", horaEnVoz(LocalDateTime.of(2026, 12, 8, 20, 5), ahora))
        assertEquals("las 12:00 del mediodía", horaEnVoz(LocalDateTime.of(2026, 12, 9, 12, 0), LocalDateTime.of(2026, 12, 9, 8, 0)))
    }

    @Test fun preguntarPorRecordatoriosNoEsMemoria() {
        assertNull(atajoQueSabes("¿Cuándo es mi próximo recordatorio?"))
        assertNull(atajoQueSabes("¿Cuáles son mis recordatorios?"))
        assertNull(atajoQueSabes("¿Cuándo es mi próxima alarma?"))
        assertNull(atajoQueSabes("¿Cómo está el clima en mi ciudad?"))
        assertNull(atajoQueSabes("¿Cuáles son las noticias de mi país?"))
    }

    @Test fun atajoVerRecordatorios() {
        assertEquals(true, esVerRecordatorios("¿Qué recordatorios tengo?"))
        assertEquals(true, esVerRecordatorios("¿Cuáles son mis recordatorios?"))
        assertEquals(true, esVerRecordatorios("Fénix, léeme mis recordatorios"))
        assertEquals(false, esVerRecordatorios("Recuérdame en 10 minutos sacar la ropa"))
    }
}

class HerramientaRecordatorioTest {
    private val ahora = java.time.LocalDateTime.of(2026, 12, 8, 15, 0)
    private val dao = RecordatorioDaoFalso()

    private fun args(vararg p: Pair<String, String>) =
        kotlinx.serialization.json.JsonObject(p.associate { it.first to kotlinx.serialization.json.JsonPrimitive(it.second) })

    @Test fun guardaProgramaYLoDice() = kotlinx.coroutines.test.runTest {
        val programados = mutableListOf<com.fenixasistente.app.datos.Recordatorio>()
        val h = HerramientaRecordatorio(dao, { programados += it; true }) { ahora }
        val r = h.ejecutar(args("mensaje" to "sacar la ropa", "minutos" to "10"))
        assertEquals(ResultadoHerramienta.Ok("Te lo recuerdo a las 3:10 de la tarde."), r)
        assertEquals(listOf("sacar la ropa"), programados.map { it.mensaje })
        assertEquals(1, dao.pendientes().size)
    }

    @Test fun mananaSinLaA() = kotlinx.coroutines.test.runTest {
        val h = HerramientaRecordatorio(dao, { true }) { ahora }
        assertEquals(ResultadoHerramienta.Ok("Te lo recuerdo mañana a las 9:00 de la mañana."),
            h.ejecutar(args("mensaje" to "pagar", "hora" to "09:00")))
    }

    @Test fun sinPermisoExactoLoAvisa() = kotlinx.coroutines.test.runTest {
        val h = HerramientaRecordatorio(dao, { false }) { ahora }
        val r = h.ejecutar(args("mensaje" to "x", "minutos" to "5")) as ResultadoHerramienta.Ok
        org.junit.Assert.assertTrue(r.texto.contains("unos minutos tarde"))
        // No afirma haber abierto una pantalla (con la app de fondo o bloqueada Android no la deja abrir): dice dónde.
        org.junit.Assert.assertFalse(r.texto.contains("te abrí"))
        org.junit.Assert.assertTrue(r.texto.contains("Alarmas y recordatorios"))
    }

    @Test fun sinCuandoPregunta() = kotlinx.coroutines.test.runTest {
        val h = HerramientaRecordatorio(dao, { true }) { ahora }
        assertEquals(ResultadoHerramienta.Error("¿Para cuándo? Dime en cuántos minutos, o qué día y a qué hora."), h.ejecutar(args("mensaje" to "x")))
        assertEquals(0, dao.pendientes().size)
    }

    @Test fun verPendientes() = kotlinx.coroutines.test.runTest {
        HerramientaRecordatorio(dao, { true }) { ahora }.ejecutar(args("mensaje" to "sacar la ropa", "minutos" to "10"))
        assertEquals(ResultadoHerramienta.Ok("sacar la ropa, a las 3:10 de la tarde."),
            HerramientaVerRecordatorios(dao) { ahora }.ejecutar(args()))
    }
}

class RecordatorioDaoFalso : com.fenixasistente.app.datos.RecordatorioDao {
    private val lista = mutableListOf<com.fenixasistente.app.datos.Recordatorio>()
    override suspend fun insertar(r: com.fenixasistente.app.datos.Recordatorio): Long { val id = lista.size + 1L; lista += r.copy(id = id); return id }
    override suspend fun todos() = lista.toList()
    override suspend fun borrar(id: Long) { lista.removeAll { it.id == id } }
    override suspend fun pendientes() = lista.filter { !it.hecho }.sortedBy { it.cuando }
    override suspend fun marcarHecho(id: Long) { lista.replaceAll { if (it.id == id) it.copy(hecho = true) else it } }
}

/** El recordatorio solo se dice en voz alta con el timbre normal y sin «No molestar» (ni durante una llamada). */
class HablarRecordatorioTest {
    private val normal = android.media.AudioManager.MODE_NORMAL
    private val timbre = android.media.AudioManager.RINGER_MODE_NORMAL
    private val todas = android.app.NotificationManager.INTERRUPTION_FILTER_ALL

    @Test fun normalHabla() = org.junit.Assert.assertTrue(debeHablarRecordatorio(normal, timbre, todas))
    @Test fun desconocidoHabla() =
        org.junit.Assert.assertTrue(debeHablarRecordatorio(normal, timbre, android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
    @Test fun enSilencioNo() =
        org.junit.Assert.assertFalse(debeHablarRecordatorio(normal, android.media.AudioManager.RINGER_MODE_SILENT, todas))
    @Test fun enVibracionNo() =
        org.junit.Assert.assertFalse(debeHablarRecordatorio(normal, android.media.AudioManager.RINGER_MODE_VIBRATE, todas))
    @Test fun noMolestarNo() =
        org.junit.Assert.assertFalse(debeHablarRecordatorio(normal, timbre, android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY))
    @Test fun enLlamadaNo() =
        org.junit.Assert.assertFalse(debeHablarRecordatorio(android.media.AudioManager.MODE_IN_CALL, timbre, todas))
}
