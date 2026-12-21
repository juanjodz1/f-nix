package com.fenixasistente.pc.mejora

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/**
 * Las dos cajas de una mejora y lo que ve cada una, pensado para que nada escrito dentro pueda ejecutarse
 * después fuera (en el Fénix de verdad, en el Claude de Juan o en el Gradle de Juan):
 *
 * - **Claude** (con red): la copia; `<repo>/.git` con escritura para hacer commits, pero `hooks/` y `config`
 *   solo lectura; `~/.claude` con escritura (sesión) salvo ajustes, CLAUDE.md, hooks, órdenes, agentes,
 *   skills y plugins; una copia desechable de `~/.claude.json`; su propio Gradle en `mejoras/gradle`.
 * - **Pruebas** (sin red): solo la copia y un Gradle nuevo en `mejoras/<id>-gradle`, que se borra al acabar.
 *   Así nada que Claude deje en un Gradle compartido (scripts de init, cachés) puede falsear las pruebas.
 *
 * En las dos, `~/.gradle/caches` va de solo lectura como `GRADLE_RO_DEP_CACHE` y la distribución del
 * wrapper (`~/.gradle/wrapper/dists`) de solo lectura, con un cerrojo `.lck` propio con escritura encima
 * (el wrapper abre su cerrojo para escribir). `~/.gradle` nunca va con escritura.
 */
internal class CajasMejora(
    private val repo: File,
    private val home: File,
    private val carpeta: File,
    private val id: String,
    private val entorno: Map<String, String>,
) {
    val gradleClaude = File(carpeta, "gradle")
    val gradlePruebas = File(carpeta, "$id-gradle")
    val claudeJson = File(carpeta, "$id-claude.json")
    val cerrojos = File(carpeta, "$id-cerrojos")

    private val gradleHome = File(home, ".gradle")
    private val dists = File(gradleHome, "wrapper/dists")

    /** Un montaje con origen y destino distintos (enCaja solo monta cada ruta sobre sí misma). */
    private data class Montaje(val opcion: String, val origen: File, val destino: File)

    /** Prepara en el host lo que necesita la caja de Claude y devuelve los argumentos de bwrap. */
    fun paraClaude(
        comando: List<String>, copia: File, programas: List<File>, identidad: Map<String, String> = emptyMap(),
    ): List<String> {
        val dotGit = File(repo, ".git")
        File(dotGit, "hooks").mkdirs()
        val claude = File(home, ".claude").apply { mkdirs() }
        val protegidosClaude = listOf("settings.json", "settings.local.json", "CLAUDE.md").map { File(claude, it) } +
            listOf("hooks", "commands", "agents", "skills", "plugins").map { File(claude, it).apply { mkdirs() } }
        for (f in protegidosClaude) if (!f.exists()) f.writeText(if (f.name.endsWith(".json")) "{}" else "")
        val extra = mutableListOf<Montaje>()
        val real = File(home, ".claude.json")
        if (real.isFile) {
            Files.copy(real.toPath(), claudeJson.toPath(), StandardCopyOption.REPLACE_EXISTING)
            extra += Montaje("--bind", claudeJson, real)
        }
        gradleClaude.mkdirs()
        extra += distribucion(gradleClaude)
        val escritura = listOf(copia, dotGit, claude, gradleClaude)
        val lectura = listOf(File(dotGit, "hooks"), File(dotGit, "config")) + protegidosClaude + comunes() + programas
        val path = (programas.map { it.path } + listOfNotNull(entorno["PATH"])).joinToString(":")
        return armar(comando, copia, escritura, lectura, extra, conRed = true, variables(gradleClaude) + identidad + ("PATH" to path))
    }

    /** Prepara en el host lo que necesita la caja de pruebas y devuelve los argumentos de bwrap. */
    fun paraPruebas(comando: List<String>, copia: File): List<String> {
        gradlePruebas.mkdirs()
        val extra = distribucion(gradlePruebas)
        return armar(comando, copia, listOf(copia, gradlePruebas), comunes(), extra, conRed = false, variables(gradlePruebas))
    }

    /** Lo de solo lectura que ven las dos cajas: caché de dependencias, JDKs de Gradle, SDK de Android y Java. */
    private fun comunes(): List<File> = listOfNotNull(
        File(gradleHome, "caches"),
        File(gradleHome, "jdks"),
        File(home, "Android/Sdk"),
        entorno["JAVA_HOME"]?.let(::File)?.takeIf { it.path.startsWith(home.path + "/") },
    )

    private fun variables(gradle: File): Map<String, String> {
        val v = entornoLimpio(entorno).toMutableMap()
        v["HOME"] = home.path
        v["GRADLE_USER_HOME"] = gradle.path
        v["GRADLE_RO_DEP_CACHE"] = File(gradleHome, "caches").path
        entorno["JAVA_HOME"]?.let { v["JAVA_HOME"] = it }
        return v
    }

    /**
     * La distribución del wrapper, de solo lectura, en `<gradle>/wrapper/dists`, con un cerrojo propio por
     * versión. Si falta el `.lck` de una versión ya descargada se crea vacío en el host para poder taparlo.
     */
    private fun distribucion(gradle: File): List<Montaje> {
        if (!dists.isDirectory) return emptyList()
        val destino = File(gradle, "wrapper/dists")
        val m = mutableListOf(Montaje("--ro-bind", dists, destino))
        val oks = dists.listFiles().orEmpty().flatMap { v -> v.listFiles().orEmpty().toList() }
            .flatMap { h -> h.listFiles { f -> f.name.endsWith(".zip.ok") }.orEmpty().toList() }
            .sortedBy { it.path }
        cerrojos.mkdirs()
        for ((i, ok) in oks.withIndex()) {
            val lck = File(ok.parentFile, ok.name.removeSuffix(".ok") + ".lck")
            if (!lck.exists()) lck.createNewFile()
            val propio = File(cerrojos, "$i.lck").apply { if (!exists()) createNewFile() }
            m += Montaje("--bind", propio, File(destino, lck.relativeTo(dists).path))
        }
        return m
    }

    private fun armar(
        comando: List<String>, dir: File, escritura: List<File>, lectura: List<File>, extra: List<Montaje>,
        conRed: Boolean, variables: Map<String, String>,
    ): List<String> {
        val a = enCaja(comando, dir, home, escritura, lectura, conRed, variables).toMutableList()
        // Los montajes con destino propio van después de los de enCaja (anidados encima) y antes de --chdir.
        val i = a.lastIndexOf("--chdir")
        a.addAll(i, extra.filter { it.origen.exists() }.flatMap { listOf(it.opcion, it.origen.path, it.destino.path) })
        return a
    }
}

/** El archivo real (sin enlaces) de [nombre] en las carpetas de [path], o null si no está. */
internal fun buscarPrograma(nombre: String, path: String?): File? =
    path.orEmpty().split(':').filter { it.isNotBlank() }.firstNotNullOfOrNull { d ->
        val f = File(d, nombre)
        if (f.isFile && f.canExecute()) runCatching { f.toPath().toRealPath().toFile() }.getOrNull() else null
    }

/** Borra [f] y lo que tenga dentro sin seguir enlaces simbólicos (un enlace se borra, su destino no). */
@OptIn(ExperimentalPathApi::class)
internal fun borrarSinSeguirEnlaces(f: File) {
    val p = f.toPath()
    if (Files.isSymbolicLink(p) || Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) Files.deleteIfExists(p)
    else if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)) runCatching { p.deleteRecursively() }
}
