// Copiado de app/.../bolita/OrbeCanvas.kt (misma bolita que el celular). Si cambias una, cambia la otra.
package com.fenixasistente.pc.ventanas

import com.fenixasistente.app.bolita.EstadoBolita

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Cuánto gira, brilla, respira y se expande la bolita en cada estado (mismos valores que el boceto). */
private data class Params(val giro: Float, val brillo: Float, val pulso: Float, val onda: Float, val chispa: Float)

private fun params(e: EstadoBolita) = when (e) {
    EstadoBolita.REPOSO -> Params(0.35f, 0.55f, 0f, 0f, 0.5f)
    EstadoBolita.ESCUCHANDO -> Params(0.7f, 0.85f, 0.06f, 0f, 0.8f)
    EstadoBolita.PENSANDO -> Params(2.6f, 0.9f, 0.02f, 0f, 1f)
    EstadoBolita.HABLANDO -> Params(0.9f, 1f, 0f, 0.07f, 1.2f)
}

private class Anillo(val r: Float, val grosor: Float, val vel: Float, val tramos: List<Pair<Float, Float>>, val brillo: Float)
private class Chispa(val a: Float, val r: Float, val v: Float, val t: Float, val tam: Float, val largo: Float)

/** La forma es fija (semilla 7): siempre la misma bolita. 10 anillos y 220 chispas (el boceto tenía 700: aquí gasta menos). */
private object Forma {
    private val R = Random(7)
    val anillos = listOf(0.24f, 0.31f, 0.38f, 0.45f, 0.52f, 0.59f, 0.66f, 0.73f, 0.80f, 0.87f).mapIndexed { i, r ->
        val tramos = mutableListOf<Pair<Float, Float>>()
        var a = R.nextFloat() * 6.28f
        while (a < 6.28f + 1f) { val l = 0.15f + R.nextFloat() * 0.9f; tramos += a to l; a += l + 0.08f + R.nextFloat() * 0.5f }
        Anillo(r, 1f + R.nextFloat() * if (i % 2 == 1) 2.5f else 5f, (R.nextFloat() * 0.5f + 0.15f) * if (i % 2 == 1) -1 else 1,
            tramos, 0.6f + R.nextFloat() * 0.4f)
    }
    val chispas = List(220) {
        Chispa(R.nextFloat() * 6.28f, 0.2f + R.nextFloat().pow(0.7f) * 0.72f, (R.nextFloat() - 0.5f) * 0.6f, R.nextFloat() * 3f,
            0.6f + R.nextFloat() * 2.2f, if (R.nextFloat() < 0.35f) 0.02f + R.nextFloat() * 0.08f else 0f)
    }
}

private const val GRADOS = (180 / PI).toFloat()

/** La bolita animada. Solo anima mientras está en pantalla (Compose deja de pedir cuadros al quitarla). */
@Composable
fun Orbe(estado: EstadoBolita, paleta: PaletaBolita, modifier: Modifier = Modifier) {
    val p = params(estado)
    val giro by animateFloatAsState(p.giro, tween(600), label = "giro")
    val brillo by animateFloatAsState(p.brillo, tween(600), label = "brillo")
    val pulso by animateFloatAsState(p.pulso, tween(600), label = "pulso")
    val onda by animateFloatAsState(p.onda, tween(600), label = "onda")
    val chispa by animateFloatAsState(p.chispa, tween(600), label = "chispa")
    val tiempo = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val inicio = withFrameNanos { it }
        while (true) withFrameNanos { tiempo.floatValue = (it - inicio) / 1e9f }
    }
    Canvas(modifier) { dibujar(tiempo.floatValue, Params(giro, brillo, pulso, onda, chispa), paleta) }
}

private fun DrawScope.dibujar(t: Float, p: Params, k: PaletaBolita) {
    val c = center
    val w = size.minDimension
    val base = w * 0.46f
    val escala = w / 340f
    val voz = abs(sin(t * 9) * 0.6f + sin(t * 23) * 0.4f) * (0.6f + 0.4f * sin(t * 1.7f))   // voz simulada
    val respiro = 1 + p.pulso * sin(t * 4.5f) + p.onda * voz

    // Fondo oscuro para verse sobre fondos claros, y halo/núcleo
    drawCircle(Brush.radialGradient(0.55f to Color(0xD9020810), 1f to Color.Transparent, center = c, radius = w / 2), w / 2, c)
    drawCircle(
        Brush.radialGradient(
            0f to k.nucleo.copy(alpha = 0.95f * p.brillo),
            0.12f to k.halo.copy(alpha = 0.6f * p.brillo),
            0.45f to k.fondoHalo.copy(alpha = 0.25f * p.brillo),
            1f to Color.Transparent, center = c, radius = base * respiro,
        ), base * respiro, c, blendMode = BlendMode.Plus,
    )

    // Remolino del núcleo
    repeat(3) { brazo ->
        val camino = Path()
        val a0 = t * p.giro * 1.8f + brazo * 2.09f
        for (s in 0..40) {
            val a = a0 + s * 0.11f
            val r = base * (0.05f + s * 0.0045f) * respiro
            val pt = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
            if (s == 0) camino.moveTo(pt.x, pt.y) else camino.lineTo(pt.x, pt.y)
        }
        drawPath(camino, k.nucleo.copy(alpha = 0.85f * p.brillo), style = Stroke(w * 0.009f, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus)
    }

    // Anillos partidos (con un trazo ancho y tenue debajo que hace de resplandor)
    Forma.anillos.forEachIndexed { i, an ->
        val r = base * an.r * respiro * (1 + if (i % 3 == 0) p.onda * voz * 0.5f else 0f)
        val rot = t * an.vel * p.giro
        val caja = Size(r * 2, r * 2)
        val esquina = Offset(c.x - r, c.y - r)
        an.tramos.forEachIndexed { j, (a, l) ->
            val parpadeo = 0.75f + 0.25f * sin(t * 3 + i * 1.3f + j)
            val color = lerp(k.anilloDesde, k.anilloHasta, i / (Forma.anillos.size - 1).coerceAtLeast(1).toFloat())
            val inicio = (a + rot) * GRADOS
            drawArc(color.copy(alpha = 0.18f * an.brillo * p.brillo), inicio, l * GRADOS, false, esquina, caja,
                style = Stroke(an.grosor * escala * 3.5f), blendMode = BlendMode.Plus)
            drawArc(color.copy(alpha = an.brillo * p.brillo * parpadeo), inicio, l * GRADOS, false, esquina, caja,
                style = Stroke(an.grosor * escala), blendMode = BlendMode.Plus)
        }
    }

    // Marcas de escala en el borde
    val rm = base * 0.96f * respiro
    for (i in 0 until 72) {
        val a = i / 72f * 6.283f - t * 0.12f * p.giro
        val l = if (i % 6 == 0) base * 0.06f else base * 0.025f
        drawLine(k.marcas.copy(alpha = 0.4f * p.brillo), Offset(c.x + cos(a) * rm, c.y + sin(a) * rm),
            Offset(c.x + cos(a) * (rm - l), c.y + sin(a) * (rm - l)), escala)
    }

    // Chispas y fragmentos
    Forma.chispas.forEach { s ->
        val a = s.a + t * s.v * p.giro
        val r = base * s.r * respiro * (1 + p.onda * voz * 0.6f * s.r)
        val al = ((0.3f + 0.7f * abs(sin(t * 2 * p.chispa + s.t))) * p.brillo).coerceIn(0f, 1f)
        if (s.largo > 0f) {
            drawArc(k.chispa.copy(alpha = al), a * GRADOS, s.largo * GRADOS, false, Offset(c.x - r, c.y - r),
                Size(r * 2, r * 2), style = Stroke(s.tam * w / 500f), blendMode = BlendMode.Plus)
        } else {
            drawRect(k.fragmento.copy(alpha = al), Offset(c.x + cos(a) * r, c.y + sin(a) * r),
                Size(s.tam * escala, s.tam * escala), blendMode = BlendMode.Plus)
        }
    }
}
