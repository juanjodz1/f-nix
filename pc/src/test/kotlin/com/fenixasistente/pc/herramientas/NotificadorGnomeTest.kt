package com.fenixasistente.pc.herramientas

import com.fenixasistente.pc.sistema.ComandosFalsos
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NotificadorGnomeTest {
    @Test fun ningunArgumentoEmpiezaConGuion() = runTest {
        // gdbus toma cualquier argumento que empiece por «-» como una opción y no envía nada (probado con gdbus real).
        val c = ComandosFalsos()
        NotificadorGnome(c, backgroundScope).avisar("Fénix: recordatorio", "-5 grados afuera")
        runCurrent()
        val args = c.llamadas.single()
        val posicionales = args.drop(args.indexOf("org.freedesktop.Notifications.Notify") + 1)
        assertFalse(posicionales.toString(), posicionales.any { it.startsWith("-") })
        assertEquals("int32 -1", posicionales.last())
        assertEquals(listOf("Fénix", "0", "", "Fénix: recordatorio"), posicionales.take(4))
    }
}
