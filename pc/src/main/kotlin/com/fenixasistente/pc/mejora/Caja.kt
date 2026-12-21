package com.fenixasistente.pc.mejora

import java.io.File

private const val BWRAP = "/usr/bin/bwrap"

/**
 * Envuelve [comando] en bwrap. Ve: /usr, /etc, /opt (solo lectura), /proc, /dev, /tmp vacío, y del home
 * SOLO [escritura] (lectura y escritura) y [lectura] (solo lectura). Sin bus de D-Bus (no hay llavero).
 * [conRed] = false → --unshare-net. Siempre --unshare-pid, --die-with-parent, --clearenv y las [variables].
 *
 * Escritura se monta antes que lectura (el ro-bind anidado gana). También --new-session y --unshare-ipc.
 * El home real nunca se monta: [home] es un tmpfs y solo se enlazan las rutas listadas (las que no existen
 * se omiten). Con red se monta además, solo lectura, el DNS: `/run/systemd/resolve` y la carpeta real a la
 * que apunte [resolvConf] si queda fuera de /etc y /usr (p. ej. NetworkManager en /run).
 */
fun enCaja(
    comando: List<String>, dir: File, home: File, escritura: List<File>, lectura: List<File>,
    conRed: Boolean, variables: Map<String, String>,
    resolvConf: File = File("/etc/resolv.conf"),
    resolveSystemd: File = File("/run/systemd/resolve"),
): List<String> {
    val a = mutableListOf(
        BWRAP, "--die-with-parent", "--new-session", "--unshare-pid", "--unshare-ipc", "--clearenv",
    )
    if (!conRed) a += "--unshare-net"
    a += listOf(
        "--ro-bind", "/usr", "/usr",
        "--symlink", "usr/lib", "/lib",
        "--symlink", "usr/lib64", "/lib64",
        "--symlink", "usr/bin", "/bin",
        "--symlink", "usr/bin", "/sbin",
        "--ro-bind", "/etc", "/etc",
        "--ro-bind-try", "/opt", "/opt",
        "--proc", "/proc",
        "--dev", "/dev",
        "--tmpfs", "/tmp",
        "--tmpfs", home.path,
    )
    if (conRed) {
        val dns = linkedSetOf<String>()
        if (resolveSystemd.exists()) dns += resolveSystemd.path
        val real = runCatching { resolvConf.toPath().toRealPath().parent?.toString() }.getOrNull()
        if (real != null && !"$real/".startsWith("/etc/") && !"$real/".startsWith("/usr/") && File(real).isDirectory) dns += real
        for (d in dns) a += listOf("--ro-bind", d, d)
    }
    // Primero escritura y después lectura: un ro-bind anidado en uno rw debe montarse encima para seguir
    // siendo de solo lectura. Las entradas pueden ser carpetas o archivos sueltos.
    for (f in escritura) if (f.exists()) a += listOf("--bind", f.path, f.path)
    for (f in lectura) if (f.exists()) a += listOf("--ro-bind", f.path, f.path)
    for ((k, v) in variables) a += listOf("--setenv", k, v)
    a += listOf("--chdir", dir.path)
    a += comando
    return a
}
