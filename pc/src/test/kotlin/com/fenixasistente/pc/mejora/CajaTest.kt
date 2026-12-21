package com.fenixasistente.pc.mejora

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class CajaTest {
    @get:Rule val tmp = TemporaryFolder()

    private val path = mapOf("PATH" to "/usr/bin:/bin")

    private fun pares(args: List<String>, opcion: String): List<Pair<String, String>> =
        args.indices.filter { args[it] == opcion && it + 2 < args.size }.map { args[it + 1] to args[it + 2] }

    @Test fun argumentosBasicos() {
        val dir = tmp.newFolder("copia")
        val a = enCaja(listOf("true"), dir, tmp.newFolder("home"), emptyList(), emptyList(), false, mapOf("A" to "1"))
        assertTrue(a.contains("--unshare-net"))
        assertTrue(a.contains("--unshare-pid"))
        assertTrue(a.contains("--die-with-parent"))
        assertTrue(a.contains("--new-session"))
        assertTrue(a.contains("--unshare-ipc"))
        assertTrue(a.contains("--clearenv"))
        val i = a.indexOf("--chdir")
        assertEquals(dir.path, a[i + 1])
        assertTrue(a.indices.any { a[it] == "--setenv" && a[it + 1] == "A" && a[it + 2] == "1" })
        assertEquals("true", a.last())
    }

    @Test fun conRedNoCortaLaRed() {
        val a = enCaja(listOf("true"), tmp.newFolder("c"), tmp.newFolder("h"), emptyList(), emptyList(), true, emptyMap())
        assertFalse(a.contains("--unshare-net"))
    }

    @Test fun omiteLoQueNoExiste() {
        val falta = File(tmp.root, "no-existe")
        val a = enCaja(listOf("true"), tmp.newFolder("c"), tmp.newFolder("h"), listOf(falta), listOf(falta), false, emptyMap())
        assertFalse(a.contains(falta.path))
    }

    @Test fun homeEsTmpfsAntesDeLosBinds() {
        val home = tmp.newFolder("home")
        val lect = File(home, "l").also { it.mkdirs() }
        val escr = File(home, "e").also { it.mkdirs() }
        val a = enCaja(listOf("true"), escr, home, listOf(escr), listOf(lect), false, emptyMap())
        val iHome = a.indices.first { a[it] == "--tmpfs" && a[it + 1] == home.path }
        assertTrue(iHome < a.indexOf(escr.path))
        // escritura primero, lectura después: un ro-bind anidado en uno rw debe quedar encima.
        assertTrue(a.indexOf(escr.path) < a.indexOf(lect.path))
        assertTrue(pares(a, "--ro-bind").contains(lect.path to lect.path))
        assertTrue(pares(a, "--bind").contains(escr.path to escr.path))
    }

    @Test fun nuncaMontaDbusNiRunUser() {
        val a = enCaja(listOf("true"), tmp.newFolder("c"), tmp.newFolder("h"), emptyList(), emptyList(), true, emptyMap())
        assertFalse(a.any { it.startsWith("/run/user") || it.contains("dbus") })
    }

    @Test fun dnsMontaLaCarpetaRealDelResolvConf() {
        val destino = tmp.newFolder("run", "stub")
        File(destino, "resolv.conf").writeText("nameserver 1.1.1.1\n")
        val enlace = File(tmp.newFolder("etc-falso"), "resolv.conf")
        Files.createSymbolicLink(enlace.toPath(), File(destino, "resolv.conf").toPath())
        val con = enCaja(listOf("true"), tmp.newFolder("c"), tmp.newFolder("h"), emptyList(), emptyList(), true, emptyMap(), enlace)
        assertTrue(pares(con, "--ro-bind").contains(destino.canonicalPath to destino.canonicalPath))
        val sin = enCaja(listOf("true"), tmp.newFolder("c2"), tmp.newFolder("h2"), emptyList(), emptyList(), false, emptyMap(), enlace)
        assertFalse(sin.contains(destino.canonicalPath))
    }

    @Test fun dnsNoMontaNadaSiResolvConfVivePorDentroDeEtc() {
        val sinSystemd = File(tmp.root, "no-existe-resolve")
        val a = enCaja(
            listOf("true"), tmp.newFolder("c"), tmp.newFolder("h"), emptyList(), emptyList(), true, emptyMap(),
            File("/etc/hostname"), sinSystemd,
        )
        assertEquals(listOf("/usr", "/etc"), pares(a, "--ro-bind").map { it.first })
        assertTrue(pares(a, "--bind").isEmpty())
    }

    // --- con bwrap de verdad ---
    private fun hayBwrap() = Assume.assumeTrue(File("/usr/bin/bwrap").canExecute())

    private fun correrEnCaja(
        comando: List<String>, dir: File, home: File, escritura: List<File> = emptyList(),
        lectura: List<File> = emptyList(), conRed: Boolean = false,
    ) = runBlocking {
        LanzadorReal().correr(enCaja(comando, dir, home, escritura, lectura, conRed, path), dir, path, 20_000)
    }

    @Test fun noVeElHome() {
        hayBwrap()
        val home = tmp.newFolder("home")
        File(home, "secreto.txt").writeText("clave")
        val copia = File(home, "copia").also { it.mkdirs() }
        val fin = correrEnCaja(listOf("sh", "-c", "cat ${home.path}/secreto.txt"), copia, home, listOf(copia))
        assertNotEquals(fin.salida, 0, fin.codigo)
        assertFalse(fin.salida, fin.salida.contains("clave"))
    }

    @Test fun escribeEnLaCopia() {
        hayBwrap()
        val home = tmp.newFolder("home")
        val copia = File(home, "copia").also { it.mkdirs() }
        val fin = correrEnCaja(listOf("sh", "-c", "echo hola > x"), copia, home, listOf(copia))
        assertEquals(fin.salida, 0, fin.codigo)
        assertTrue(File(copia, "x").exists())
    }

    @Test fun lecturaEsSoloLectura() {
        hayBwrap()
        val home = tmp.newFolder("home")
        val copia = File(home, "copia").also { it.mkdirs() }
        val ro = File(home, "ro").also { it.mkdirs(); File(it, "a").writeText("dato") }
        val fin = correrEnCaja(listOf("sh", "-c", "cat ${ro.path}/a && ! touch ${ro.path}/b"), copia, home, listOf(copia), listOf(ro))
        assertEquals(fin.salida, 0, fin.codigo)
        assertTrue(fin.salida.contains("dato"))
        assertFalse(File(ro, "b").exists())
    }

    @Test fun sinRed() {
        hayBwrap()
        val home = tmp.newFolder("home")
        val copia = File(home, "copia").also { it.mkdirs() }
        // /sys no está montado en la caja: el /proc de la caja refleja su propio espacio de red.
        val fin = correrEnCaja(listOf("sh", "-c", "cat /proc/net/dev"), copia, home, listOf(copia))
        assertEquals(fin.salida, 0, fin.codigo)
        val interfaces = fin.salida.lines().filter { it.contains(":") && !it.contains("|") }.map { it.substringBefore(":").trim() }
        assertEquals(fin.salida, listOf("lo"), interfaces)
    }

    @Test fun roAnidadoEnRwNoSePuedeEscribir() {
        hayBwrap()
        val home = tmp.newFolder("home")
        val d = File(home, "d").also { it.mkdirs() }
        val sub = File(d, "sub").also { it.mkdirs() }
        File(sub, "f").writeText("orig")
        val fin = correrEnCaja(
            listOf("sh", "-c", "! sh -c 'echo malo > ${sub.path}/f' && echo ok > ${d.path}/x"),
            d, home, listOf(d), listOf(sub),
        )
        assertEquals(fin.salida, 0, fin.codigo)
        assertEquals("orig", File(sub, "f").readText())
        assertTrue(File(d, "x").exists())
    }

    @Test fun archivoRoDentroDeRwNoSePuedeModificar() {
        hayBwrap()
        val home = tmp.newFolder("home")
        val d = File(home, "d").also { it.mkdirs() }
        val ajustes = File(d, "settings.json").also { it.writeText("orig") }
        val fin = correrEnCaja(
            listOf("sh", "-c", "! sh -c 'echo malo > ${ajustes.path}' && echo ok > ${d.path}/otro"),
            d, home, listOf(d), listOf(ajustes),
        )
        assertEquals(fin.salida, 0, fin.codigo)
        assertEquals("orig", ajustes.readText())
        assertTrue(File(d, "otro").exists())
    }
}
