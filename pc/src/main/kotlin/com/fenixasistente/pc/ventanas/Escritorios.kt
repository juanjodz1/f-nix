package com.fenixasistente.pc.ventanas

import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11

/**
 * Le pide al gestor de ventanas (vía X11: la app corre en XWayland) que la ventana esté en todos los escritorios,
 * como «Siempre en el área de trabajo visible» del menú de GNOME. Llamar con la ventana ya visible.
 * Devuelve un texto para el registro: "pedido enviado…" o "FALLÓ: …". Probado en el GNOME de Juan.
 */
fun enTodosLosEscritorios(ventana: java.awt.Window): String = try {
    val x = X11.INSTANCE
    val d = x.XOpenDisplay(null) ?: error("no hay conexión X11")
    try {
        val id = Native.getWindowID(ventana)
        val raiz = x.XDefaultRootWindow(d)
        fun mensaje(tipo: String, vararg datos: Long) {
            val ev = X11.XEvent()
            ev.type = X11.ClientMessage
            ev.setType(X11.XClientMessageEvent::class.java)
            val cm = ev.xclient
            cm.type = X11.ClientMessage
            cm.send_event = 1
            cm.display = d
            cm.window = X11.Window(id)
            cm.message_type = x.XInternAtom(d, tipo, false)
            cm.format = 32
            cm.data.setType(Array<NativeLong>::class.java)
            datos.forEachIndexed { i, v -> cm.data.l[i] = NativeLong(v) }
            ev.write()
            x.XSendEvent(d, raiz, 0, NativeLong((X11.SubstructureRedirectMask or X11.SubstructureNotifyMask).toLong()), ev)
        }
        // _NET_WM_STATE: añadir (1) STICKY; fuente = aplicación normal (1).
        mensaje("_NET_WM_STATE", 1, x.XInternAtom(d, "_NET_WM_STATE_STICKY", false).toLong(), 0, 1)
        // _NET_WM_DESKTOP = 0xFFFFFFFF significa «todos los escritorios».
        mensaje("_NET_WM_DESKTOP", 0xFFFFFFFFL, 1)
        x.XFlush(d)
        "pedido enviado (ventana X11 0x${id.toString(16)})"
    } finally {
        x.XCloseDisplay(d)
    }
} catch (e: Throwable) {
    "FALLÓ: ${e.javaClass.simpleName}: ${e.message}"
}
