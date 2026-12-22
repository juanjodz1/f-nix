package com.fenixasistente.pc.datos

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.datos.Recordatorio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AlmacenJsonTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun guardaYReleeDesdeDisco() = runBlocking {
        val f = File(tmp.root, "datos.json")
        val a = AlmacenJson(f)
        val idNota = a.notas.insertar(Nota(texto = "comprar pan", creada = 1))
        val idDato = a.datos.insertar(Dato(texto = "mi mamá cumple el 3 de mayo", creado = 2))
        a.recordatorios.insertar(Recordatorio(mensaje = "estufa", cuando = 100))
        val b = AlmacenJson(f)
        assertEquals(listOf("comprar pan"), b.notas.todos().map { it.texto })
        assertEquals(listOf("mi mamá cumple el 3 de mayo"), b.datos.todos().map { it.texto })
        assertEquals(listOf("estufa"), b.recordatorios.pendientes().map { it.mensaje })
        assertTrue(idNota >= 1 && idDato >= 1 && idNota != idDato)
    }

    @Test fun ordenYBorrado() = runBlocking {
        val a = AlmacenJson(File(tmp.root, "datos.json"))
        a.notas.insertar(Nota(texto = "vieja", creada = 1))
        val id = a.notas.insertar(Nota(texto = "nueva", creada = 5))
        assertEquals(listOf("nueva", "vieja"), a.notas.todos().map { it.texto })
        a.notas.borrar(id)
        assertEquals(listOf("vieja"), a.notas.todos().map { it.texto })
        val r1 = a.recordatorios.insertar(Recordatorio(mensaje = "tarde", cuando = 50))
        a.recordatorios.insertar(Recordatorio(mensaje = "pronto", cuando = 10))
        assertEquals(listOf("pronto", "tarde"), a.recordatorios.pendientes().map { it.mensaje })
        a.recordatorios.marcarHecho(r1)
        assertEquals(listOf("pronto"), a.recordatorios.pendientes().map { it.mensaje })
        assertEquals(2, a.recordatorios.todos().size)
    }

    @Test fun congeladoYaNoEscribe() = runBlocking {
        val f = File(tmp.root, "datos.json")
        val a = AlmacenJson(f)
        a.notas.insertar(Nota(texto = "antes", creada = 1))
        val id = a.recordatorios.insertar(Recordatorio(mensaje = "estufa", cuando = 100))
        a.congelar()
        f.writeText("""{"notas":[{"id":9,"texto":"restaurada","creada":1}]}""")

        a.notas.insertar(Nota(texto = "despues", creada = 2))
        a.recordatorios.marcarHecho(id)

        assertEquals(listOf("restaurada"), AlmacenJson(f).notas.todos().map { it.texto })
    }

    @Test fun archivoDanadoNoTumbaLaApp() = runBlocking {
        val f = File(tmp.root, "datos.json").apply { writeText("{basura") }
        val a = AlmacenJson(f)
        assertTrue(a.notas.todos().isEmpty())
        assertTrue(File(tmp.root, "datos.json.danado").exists())
        a.notas.insertar(Nota(texto = "ok", creada = 1))
        assertEquals(listOf("ok"), AlmacenJson(f).notas.todos().map { it.texto })
    }
}
