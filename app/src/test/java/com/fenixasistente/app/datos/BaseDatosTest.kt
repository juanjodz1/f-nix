package com.fenixasistente.app.datos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class BaseDatosTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries().build()

    @After fun cerrar() = db.close()

    @Test
    fun notasInsertaLeeYBorra() = runTest {
        val dao = db.notas()
        dao.insertar(Nota(texto = "vieja", creada = 1))
        val id = dao.insertar(Nota(texto = "nueva", creada = 2))
        assertEquals(listOf("nueva", "vieja"), dao.todos().map { it.texto })
        dao.borrar(id)
        assertEquals(listOf("vieja"), dao.todos().map { it.texto })
    }

    @Test
    fun datosMasRecientePrimero() = runTest {
        val dao = db.datos()
        dao.insertar(Dato(texto = "a", creado = 1))
        dao.insertar(Dato(texto = "b", creado = 5))
        assertEquals(listOf("b", "a"), dao.todos().map { it.texto })
    }

    @Test
    fun recordatoriosPendientes() = runTest {
        val dao = db.recordatorios()
        dao.insertar(Recordatorio(mensaje = "tarde", cuando = 20))
        dao.insertar(Recordatorio(mensaje = "hecho", cuando = 5, hecho = true))
        dao.insertar(Recordatorio(mensaje = "pronto", cuando = 10))
        assertEquals(listOf("pronto", "tarde"), dao.pendientes().map { it.mensaje })
    }
}
