package br.com.gpsciclismo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import br.com.gpsciclismo.core.CogganZones
import br.com.gpsciclismo.core.PowerCoach
import br.com.gpsciclismo.core.SceneTrack
import br.com.gpsciclismo.recording.LiveRide
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Cena 3D do treino: estrada em perspectiva vista de trás do ciclista (câmera de perseguição),
 * com curvas e ondulações, faixas laterais na cor da zona do bloco, pórticos anunciando cada bloco
 * e o "fantasma" do alvo pedalando ao lado. É pseudo-3D (projeção de segmentos de estrada, como
 * nos jogos de corrida clássicos): só formas simples em Canvas, sem OpenGL e sem imagens,
 * a no máximo 30 quadros/s. Leve para o tablet Fire.
 */

@Composable
fun RideScene3D(live: LiveRide, track: SceneTrack, modifier: Modifier = Modifier) {
    val sim = remember { SceneSim() }
    val liveNow by rememberUpdatedState(live)
    val trackNow by rememberUpdatedState(track)
    var frame by remember { mutableLongStateOf(0L) }
    val measurer = rememberTextMeasurer()
    val painter = remember(measurer) { Road3DPainter(measurer) }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) last = now
                val dt = (now - last) / 1e9f
                if (dt >= 1f / 31f) {       // no máximo ~30 quadros/s
                    last = now
                    val d = min(dt, 0.1f)
                    sim.step(d, liveNow, trackNow)
                    painter.advance(d, sim, liveNow)
                    frame = now
                }
            }
        }
    }

    Canvas(modifier) {
        if (frame >= 0L) painter.draw(this, sim, trackNow)
    }
}

private class Road3DPainter(private val measurer: TextMeasurer) {
    private val path = Path()
    private val texts = HashMap<String, TextLayoutResult>()

    // estado próprio da câmera (suavizado)
    private var bgShift = 0f          // deslocamento do fundo nas curvas
    private var lean = 0f             // inclinação do ciclista na curva
    private var inZone = false
    private var zoneGlow = 0f
    private var lastDist = 0f

    // buffers dos segmentos (reaproveitados a cada quadro)
    private val sx = FloatArray(N + 1)
    private val sy = FloatArray(N + 1)
    private val sw = FloatArray(N + 1)
    private val sz = FloatArray(N + 1)
    private val sWorld = FloatArray(N + 1)

    fun advance(dt: Float, sim: SceneSim, live: LiveRide) {
        val w = world(sim)
        val moved = w - lastDist
        lastDist = w
        // o fundo anda para o lado contrário da curva, proporcional ao quanto se andou
        bgShift += curvature(w) * moved * 600f
        lean += (curvature(w) * 500f - lean) * min(1f, dt * 2f)
        val c = live.coach
        inZone = c != null && c.status != PowerCoach.Status.FINISHED &&
            PowerCoach.compare(live.powerAvg, c.range) == PowerCoach.Status.IN_ZONE
        zoneGlow += ((if (inZone) 1f else 0f) - zoneGlow) * min(1f, dt * 3f)
    }

    private fun world(sim: SceneSim) = sim.dist * 0.08f

    /** Curvatura da estrada em cada ponto (curvas suaves que vêm e vão). */
    private fun curvature(w: Float): Float =
        0.010f * sin(w * 0.021f) + 0.006f * sin(w * 0.057f + 1.3f)

    /** Altura da estrada (ondulações leves). */
    private fun elevation(w: Float): Float =
        0.55f * sin(w * 0.018f + 0.7f) + 0.22f * sin(w * 0.047f + 2.1f)

    fun draw(ds: DrawScope, sim: SceneSim, track: SceneTrack) = with(ds) {
        val W = size.width; val H = size.height
        if (W <= 0f || H <= 0f) return@with
        val horizon = H * 0.30f
        val focal = W * 0.5f * FOCAL
        val w0 = world(sim)
        val phase = w0 % SEG

        // ---- projeção dos segmentos (de perto para longe) ----
        val camY = elevation(w0 + RIDER_Z) + CAM_H
        var x = 0f; var dx = 0f
        var riderX = 0f
        for (i in 0..N) {
            val z = NEAR + i * SEG - phase
            val wz = w0 + z
            if (i > 0) { dx += curvature(wz) * SEG; x += dx * SEG * 3f }
            sz[i] = z; sWorld[i] = wz
            sx[i] = x
            if (z <= RIDER_Z) riderX = x
        }
        for (i in 0..N) {
            val z = sz[i]
            val k = focal / z
            sx[i] = W / 2 + (sx[i] - riderX) * k
            sy[i] = horizon + (camY - elevation(sWorld[i])) * k
            sw[i] = ROAD_W * k
        }

        drawSky(W, horizon)
        drawMountains(W, horizon)

        // chão até o horizonte
        drawRect(Color(0xFF1C2A2E), Offset(0f, horizon), Size(W, H - horizon))

        // ---- estrada, de longe para perto (o mais perto cobre o mais longe) ----
        // (atrás de um morro o segmento fica de costas e é pulado; o de perto, desenhado depois, cobre o resto)
        for (i in N downTo 1) {
            val y1 = sy[i]; val y0 = sy[i - 1]
            if (y0 <= y1) continue
            val stripe = (floor((sWorld[i] / SEG) / 3f).toInt() and 1) == 0
            val fog = (sz[i] / (NEAR + N * SEG)).coerceIn(0f, 1f)
            // grama
            drawRect(
                mix(if (stripe) Color(0xFF2F5A44) else Color(0xFF285040), FOG, fog * 0.85f),
                Offset(0f, y1), Size(W, y0 - y1 + 1f),
            )
            // acostamento colorido pela zona do bloco que vai estar ali
            val tAhead = sim.t + (sz[i] - RIDER_Z) / Z_PER_SEC
            val zone = if (track.blockCount > 0 && tAhead <= track.totalSec) track.zones[track.blockAt(tAhead)] else 0
            val edge = if (stripe) zoneColor(zone) else Color(0xFFEDEDED)
            quad(sx[i], y1, sw[i] * 1.18f, sx[i - 1], y0, sw[i - 1] * 1.18f, mix(edge, FOG, fog * 0.8f))
            // asfalto
            quad(sx[i], y1, sw[i], sx[i - 1], y0, sw[i - 1], mix(if (stripe) Color(0xFF3A3F4B) else Color(0xFF353A45), FOG, fog * 0.8f))
            // faixa central tracejada
            if (stripe) quad(sx[i], y1, sw[i] * 0.03f, sx[i - 1], y0, sw[i - 1] * 0.03f, mix(Color(0xFFF2E6C8), FOG, fog * 0.8f))
            // brilho verde na estrada quando está na zona
            if (zoneGlow > 0.02f && sz[i] < RIDER_Z + 6f && sz[i] > RIDER_Z - 0.4f) {
                quad(sx[i], y1, sw[i] * 0.5f, sx[i - 1], y0, sw[i - 1] * 0.5f, Green.copy(alpha = 0.10f * zoneGlow))
            }
        }

        // ---- objetos da beira (de longe para perto) ----
        for (i in N downTo 1) {
            val wz = sWorld[i]
            val idx = floor(wz / SEG).toInt()
            if (idx % 5 != 0 || sz[i] < 0.9f) continue
            if (sy[i] > sy[i - 1]) continue
            val k = focal / sz[i]
            val fog = (sz[i] / (NEAR + N * SEG)).coerceIn(0f, 1f)
            val side = if (rnd3(idx) < 0.5f) -1f else 1f
            val off = 1.6f + rnd3(idx + 7) * 1.6f
            val bx = sx[i] + side * off * k
            if (rnd3(idx + 3) < 0.7f) tree(bx, sy[i], k * (0.8f + rnd3(idx + 11) * 0.6f), fog)
            else post(sx[i] + side * 1.25f * k, sy[i], k, fog)
        }

        // ---- pórticos: próximo bloco e chegada ----
        if (track.blockCount > 0) {
            for (b in 1 until track.blockCount) {
                val z = RIDER_Z + ((track.starts[b] - sim.t) * Z_PER_SEC).toFloat()
                if (z < NEAR + 0.3f || z > NEAR + N * SEG * 0.8f) continue
                val zn = track.zones[b]; val wt = track.watts[b]
                val top = if (wt != null) (if (zn > 0) "Z$zn · $wt W" else "$wt W") else "LIVRE"
                val sub = if (zn > 0) CogganZones.zone(zn).name.uppercase() else "PEDAL LIVRE"
                gantry(z, w0, top, sub, zoneColor(zn), focal, horizon, camY, W)
            }
            val zf = RIDER_Z + ((track.totalSec - sim.t) * Z_PER_SEC).toFloat()
            if (zf > NEAR + 0.3f && zf < NEAR + N * SEG * 0.8f) gantry(zf, w0, "CHEGADA", "FIM DO TREINO", Color.White, focal, horizon, camY, W, finish = true)
        }

        // ---- fantasma (alvo) e ciclista ----
        val kR = focal / RIDER_Z
        val ry = horizon + (camY - elevation(w0 + RIDER_Z)) * kR
        if (sim.ghostTarget != null) {
            val gz = RIDER_Z - sim.lead * 40f
            if (gz > NEAR + 0.2f) {
                val kg = focal / gz
                val gy = horizon + (camY - elevation(w0 + gz)) * kg
                val gxRoad = interpX(gz, W)
                rider(gxRoad - 0.42f * kg, gy, kg, sim.ghostCrank, sim.ghostPosture, 0f, ghost = true)
                val lbl = text("ALVO", 15f * density, FontWeight.Bold, Color.White.copy(alpha = 0.8f))
                drawText(lbl, topLeft = Offset(gxRoad - 0.42f * kg - lbl.size.width / 2f, gy - 1.45f * kg - lbl.size.height))
            }
        }
        // sombra + aura verde na zona
        val rx = W / 2 + 0.30f * kR
        if (zoneGlow > 0.02f) drawOval(
            Brush.radialGradient(listOf(Green.copy(alpha = 0.45f * zoneGlow), Color.Transparent), Offset(rx, ry), 0.45f * kR),
            Offset(rx - 0.45f * kR, ry - 0.12f * kR), Size(0.9f * kR, 0.24f * kR),
        )
        rider(rx, ry, kR, sim.crank, sim.posture, sim.effort, ghost = false)

        speedLines(sim, W, H, horizon)
    }

    /** x da estrada (centro) numa profundidade z, interpolando os segmentos. */
    private fun interpX(z: Float, W: Float): Float {
        for (i in 1..N) if (sz[i] >= z) {
            val t = ((z - sz[i - 1]) / (sz[i] - sz[i - 1])).coerceIn(0f, 1f)
            return sx[i - 1] + (sx[i] - sx[i - 1]) * t
        }
        return W / 2
    }

    // ---------- fundo ----------

    private fun DrawScope.drawSky(W: Float, horizon: Float) {
        drawRect(Brush.verticalGradient(
            0f to Color(0xFF0F1934), 0.55f to Color(0xFF3B3F70), 0.85f to Color(0xFFE08A5F), 1f to Color(0xFFF6C48A),
            startY = 0f, endY = horizon,
        ), size = Size(W, horizon + 1f))
        val sun = Offset(W * 0.5f + wrap(-bgShift * 0.15f, W * 1.4f) - W * 0.2f, horizon - W * 0.06f)
        drawCircle(Brush.radialGradient(listOf(Color(0x99FFD8A0), Color.Transparent), sun, W * 0.2f), W * 0.2f, sun)
        drawCircle(Color(0xFFFFEFD0), W * 0.04f, sun)
    }

    private fun DrawScope.drawMountains(W: Float, horizon: Float) {
        ridge(W, horizon, W * 0.10f, 0.35f, 1.1f, Color(0xFF5B5784))
        ridge(W, horizon, W * 0.06f, 0.6f, 4.3f, Color(0xFF3A4268))
    }

    private fun DrawScope.ridge(W: Float, horizon: Float, amp: Float, par: Float, seed: Float, c: Color) {
        val off = bgShift * par
        path.reset(); path.moveTo(0f, horizon + 1f)
        var x = 0f
        while (x <= W + 12f) {
            val u = (x + off) / W * 6f
            val h = amp * (0.6f + 0.4f * sin(u + seed) * sin(u * 2.3f + seed * 1.7f) + 0.2f * sin(u * 5.1f + seed))
            path.lineTo(x, horizon - h.coerceAtLeast(0f))
            x += 12f
        }
        path.lineTo(W, horizon + 1f); path.close()
        drawPath(path, c)
    }

    // ---------- peças ----------

    private fun DrawScope.quad(x1: Float, y1: Float, w1: Float, x0: Float, y0: Float, w0: Float, c: Color) {
        path.reset()
        path.moveTo(x1 - w1, y1); path.lineTo(x1 + w1, y1)
        path.lineTo(x0 + w0, y0 + 1f); path.lineTo(x0 - w0, y0 + 1f); path.close()
        drawPath(path, c)
    }

    private fun DrawScope.tree(x: Float, y: Float, k: Float, fog: Float) {
        val h = 1.5f * k; val w = 0.45f * k
        drawRect(mix(Color(0xFF3B2B22), FOG, fog * 0.8f), Offset(x - 0.05f * k, y - 0.3f * k), Size(0.1f * k, 0.3f * k))
        path.reset(); path.moveTo(x, y - h); path.lineTo(x + w, y - 0.25f * k); path.lineTo(x - w, y - 0.25f * k); path.close()
        drawPath(path, mix(Color(0xFF1F4A3A), FOG, fog * 0.8f))
        path.reset(); path.moveTo(x, y - h * 1.12f); path.lineTo(x + w * 0.7f, y - h * 0.5f); path.lineTo(x - w * 0.7f, y - h * 0.5f); path.close()
        drawPath(path, mix(Color(0xFF2A5E48), FOG, fog * 0.8f))
    }

    private fun DrawScope.post(x: Float, y: Float, k: Float, fog: Float) {
        drawRect(mix(Color(0xFFE6E0D2), FOG, fog * 0.8f), Offset(x - 0.03f * k, y - 0.45f * k), Size(0.06f * k, 0.45f * k))
        drawRect(mix(Color(0xFFFF7A3D), FOG, fog * 0.8f), Offset(x - 0.03f * k, y - 0.42f * k), Size(0.06f * k, 0.07f * k))
    }

    /** Pórtico atravessando a estrada com o próximo bloco (zona e watts). */
    private fun DrawScope.gantry(z: Float, w0: Float, top: String, sub: String, col: Color, focal: Float, horizon: Float, camY: Float, W: Float, finish: Boolean = false) {
        val k = focal / z
        val y = horizon + (camY - elevation(w0 + z)) * k
        val cx = interpX(z, W)
        val half = ROAD_W * 1.35f * k
        val hgt = 1.9f * k
        val pole = max(2f, 0.07f * k)
        drawRect(Color(0xFFCFD3DC), Offset(cx - half - pole / 2, y - hgt), Size(pole, hgt))
        drawRect(Color(0xFFCFD3DC), Offset(cx + half - pole / 2, y - hgt), Size(pole, hgt))
        val bh = 0.55f * k
        val by = y - hgt - bh * 0.2f
        drawRoundRect(Color(0xE60A0E18), Offset(cx - half, by), Size(half * 2, bh), CornerRadius(0.06f * k))
        if (finish) {
            val n = 12; val cw = half * 2 / n
            for (i in 0 until n) for (j in 0 until 2) if ((i + j) % 2 == 0)
                drawRect(Color.White, Offset(cx - half + i * cw, by + j * bh / 2), Size(cw, bh / 2))
        } else drawRect(col, Offset(cx - half, by), Size(half * 2, bh * 0.12f))
        if (finish) return
        val a = text(top, 30f, FontWeight.Bold, col)
        val b = text(sub, 18f, FontWeight.SemiBold, Color(0xFFD8DDE8))
        val contentH = a.size.height + b.size.height
        val sc = (bh * 0.85f / contentH).coerceAtMost((half * 1.9f) / max(a.size.width, b.size.width).toFloat())
        if (sc < 0.12f) return
        withTransform({ scale(sc, sc, Offset(cx, by + bh * 0.1f)) }) {
            drawText(a, topLeft = Offset(cx - a.size.width / 2f, by + bh * 0.1f))
            drawText(b, topLeft = Offset(cx - b.size.width / 2f, by + bh * 0.1f + a.size.height))
        }
    }

    /** Membro afinando de [wa] para [wb] (pontas redondas). */
    private fun DrawScope.limb(a: Offset, b: Offset, wa: Float, wb: Float, c: Color) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val l = max(kotlin.math.hypot(dx, dy), 0.001f)
        val nx = -dy / l; val ny = dx / l
        path.reset()
        path.moveTo(a.x + nx * wa / 2, a.y + ny * wa / 2); path.lineTo(b.x + nx * wb / 2, b.y + ny * wb / 2)
        path.lineTo(b.x - nx * wb / 2, b.y - ny * wb / 2); path.lineTo(a.x - nx * wa / 2, a.y - ny * wa / 2); path.close()
        drawPath(path, c)
        drawCircle(c, wa / 2, a); drawCircle(c, wb / 2, b)
    }

    /**
     * Ciclista visto de trás e de cima: costas em V com listras, braços indo ao guidão,
     * pernas subindo e descendo na cadência, capacete oval com luz traseira.
     * [k] = pixels por unidade do mundo naquela profundidade. O fantasma é desenhado
     * numa camada transparente única (não mancha onde as partes se cruzam).
     */
    private fun DrawScope.rider(x: Float, y0: Float, kIn: Float, crank: Float, posture: Float, effort: Float, ghost: Boolean) {
        val k = kIn * RIDER_SCALE
        val y = y0
        if (ghost) drawIntoCanvas {
            it.saveLayer(Rect(x - 0.4f * k, y - 1.2f * k, x + 0.4f * k, y + 0.1f * k), ghostPaint)
        } else drawOval(Color.Black.copy(alpha = 0.32f), Offset(x - 0.22f * k, y - 0.045f * k), Size(0.44f * k, 0.09f * k))
        val pal = if (ghost) GhostPal else SolidPal
        val sway = sin(crank) * 0.02f * k * effort
        fun p(u: Float, v: Float) = Offset(x + u * k, y + v * k)
        withTransform({ rotate(lean * (if (ghost) 0.5f else 1f) + sin(crank) * 2f * effort, Offset(x, y)) }) {
            val q = posture.coerceIn(0f, 1f)
            val back = 0.28f + 0.08f * q
            val hip = -0.50f; val wy = hip - 0.02f; val sy = wy - back
            val hb = sy - 0.05f
            // roda dianteira (mais à frente: aparece acima do guidão) e guidão, atrás do corpo
            drawRoundRect(pal.tire, Offset(x - 0.02f * k, y + (hb - 0.15f) * k), Size(0.04f * k, 0.19f * k), CornerRadius(0.02f * k))
            limb(p(-0.15f, hb), p(0.15f, hb), 0.03f * k, 0.03f * k, pal.bar)
            // roda traseira
            drawRoundRect(pal.tire, Offset(x - 0.03f * k, y - 0.40f * k), Size(0.06f * k, 0.40f * k), CornerRadius(0.03f * k))
            drawRoundRect(pal.rim, Offset(x - 0.011f * k, y - 0.36f * k), Size(0.022f * k, 0.32f * k), CornerRadius(0.011f * k))
            // pernas (o pé que está embaixo fica mais claro, o de cima mais na sombra)
            for (side in intArrayOf(-1, 1)) {
                val sd = side.toFloat()
                val s = sin(crank + if (side < 0) 0f else PI.toFloat())
                val foot = Offset(sd * 0.075f, -0.20f + 0.10f * s)
                val knee = Offset(sd * 0.115f, -0.37f + 0.05f * s)
                val skin = if (s > 0) pal.skin2 else pal.skin
                limb(p(knee.x, knee.y), p(foot.x, foot.y - 0.05f), 0.072f * k, 0.05f * k, skin)
                limb(p(foot.x, foot.y - 0.06f), p(foot.x, foot.y - 0.02f), 0.05f * k, 0.05f * k, pal.sock)
                drawRoundRect(pal.shoe, p(foot.x - 0.035f, foot.y - 0.03f), Size(0.07f * k, 0.06f * k), CornerRadius(0.02f * k))
                limb(p(sd * 0.06f + sway / k, hip), p(knee.x, knee.y), 0.11f * k, 0.08f * k, pal.bib)
            }
            drawOval(pal.bib, p(-0.12f + sway / k, hip - 0.06f), Size(0.24f * k, 0.11f * k))
            // costas em V com ombros arredondados
            val ox = sway / k
            fun pp(u: Float, v: Float) = p(u + ox, v)
            path.reset()
            pp(-0.11f, wy).let { path.moveTo(it.x, it.y) }
            fun qd(cu: Float, cv: Float, u: Float, v: Float) { val c = pp(cu, cv); val e = pp(u, v); path.quadraticBezierTo(c.x, c.y, e.x, e.y) }
            qd(-0.15f, wy - back * 0.6f, -0.17f, sy + 0.05f)
            qd(-0.17f, sy - 0.01f, -0.10f, sy - 0.02f)
            qd(0f, sy - 0.04f, 0.10f, sy - 0.02f)
            qd(0.17f, sy - 0.01f, 0.17f, sy + 0.05f)
            qd(0.15f, wy - back * 0.6f, 0.11f, wy)
            path.close()
            drawPath(path, pal.jersey)
            if (!ghost) {
                // luz no meio das costas
                path.reset()
                pp(-0.05f, wy - 0.01f).let { path.moveTo(it.x, it.y) }
                qd(-0.08f, wy - back * 0.5f, -0.05f, sy)
                pp(0.05f, sy).let { path.lineTo(it.x, it.y) }
                qd(0.08f, wy - back * 0.5f, 0.05f, wy - 0.01f)
                path.close()
                drawPath(path, JerseyLight)
                // listras branca e coral acompanhando a curva das costas
                val yy = wy - back * 0.45f
                path.reset(); pp(-0.155f, yy + 0.01f).let { path.moveTo(it.x, it.y) }; qd(0f, yy - 0.02f, 0.155f, yy + 0.01f)
                drawPath(path, Color.White, style = Stroke(0.028f * k))
                path.reset(); pp(-0.15f, yy + 0.04f).let { path.moveTo(it.x, it.y) }; qd(0f, yy + 0.01f, 0.15f, yy + 0.04f)
                drawPath(path, Coral3D, style = Stroke(0.014f * k))
                drawRoundRect(JerseyDark, pp(-0.10f, wy - 0.05f), Size(0.20f * k, 0.05f * k), CornerRadius(0.015f * k))
            }
            // braços: manga, antebraço e luva no guidão
            for (side in intArrayOf(-1, 1)) {
                val sd = side.toFloat()
                val sh = pp(sd * 0.15f, sy + 0.03f); val el = pp(sd * 0.20f, sy - 0.005f); val hd = p(sd * 0.15f, hb)
                limb(sh, el, 0.075f * k, 0.06f * k, pal.jersey)
                limb(el, hd, 0.052f * k, 0.045f * k, pal.skin)
                drawCircle(pal.bib, 0.028f * k, hd)
            }
            // nuca e capacete oval (visto de cima)
            val hy = sy - 0.03f + 0.02f * q
            drawOval(pal.skin, pp(-0.04f, hy - 0.03f), Size(0.08f * k, 0.07f * k))
            drawOval(pal.helmet, pp(-0.085f, hy - 0.19f), Size(0.17f * k, 0.20f * k))
            if (!ghost) {
                limb(pp(0f, hy - 0.18f), pp(0f, hy), 0.035f * k, 0.03f * k, Jersey3D)
                for (u in floatArrayOf(-0.05f, 0.05f)) limb(pp(u, hy - 0.14f), pp(u, hy - 0.05f), 0.018f * k, 0.016f * k, Color(0xFF2A2F3B))
                drawRoundRect(Color(0xFFFF3B30), pp(-0.03f, hy - 0.015f), Size(0.06f * k, 0.023f * k), CornerRadius(0.01f * k))
            }
        }
        if (ghost) drawIntoCanvas { it.restore() }
    }

    private class Pal(
        val tire: Color, val rim: Color, val bar: Color, val skin: Color, val skin2: Color, val sock: Color,
        val shoe: Color, val bib: Color, val jersey: Color, val helmet: Color,
    )

    private val ghostPaint = androidx.compose.ui.graphics.Paint().apply { alpha = 0.35f }

    /** Riscos de velocidade saindo do horizonte quando a potência sobe. */
    private fun DrawScope.speedLines(sim: SceneSim, W: Float, H: Float, horizon: Float) {
        val n = ((sim.power - 120f) / 8f).toInt().coerceIn(0, sim.winds.size)
        val cx = W / 2; val cy = horizon
        for (i in 0 until n) {
            val w = sim.winds[i]
            val ang = (w[1] * 2f - 1f) * 1.3f + if (w[1] < 0.5f) Math.PI.toFloat() else 0f
            val r0 = (1.1f - w[0]) * W * 0.6f
            val len = W * (0.04f + w[2] * 0.06f)
            val dx = kotlin.math.cos(ang); val dy = kotlin.math.sin(ang) * 0.55f
            val p0 = Offset(cx + dx * r0, cy + kotlin.math.abs(dy) * r0)
            val p1 = Offset(cx + dx * (r0 + len), cy + kotlin.math.abs(dy) * (r0 + len))
            if (p0.y > H || p0.x < 0 || p0.x > W) continue
            drawLine(Color(0x40FFF0DC), p0, p1, 2f)
        }
    }

    private fun DrawScope.text(t: String, sizePx: Float, weight: FontWeight, color: Color): TextLayoutResult {
        val key = "$t|$sizePx|$weight|${color.value}"
        texts[key]?.let { return it }
        if (texts.size > 60) texts.clear()
        val sp = (sizePx / (density * fontScale)).sp
        return measurer.measure(t, TextStyle(fontSize = sp, fontWeight = weight, color = color, fontFamily = Condensed))
            .also { texts[key] = it }
    }

    private fun mix(a: Color, b: Color, t: Float): Color {
        val u = t.coerceIn(0f, 1f)
        return Color(a.red + (b.red - a.red) * u, a.green + (b.green - a.green) * u, a.blue + (b.blue - a.blue) * u, a.alpha)
    }

    private fun wrap(v: Float, m: Float) = ((v % m) + m) % m

    private val SolidPal = Pal(
        tire = Color(0xFF111318), rim = Color(0xFF444B5C), bar = Color(0xFF22262F), skin = Color(0xFFEDB48C),
        skin2 = Color(0xFFCF8F66), sock = Color(0xFFF4F4F4), shoe = Coral3D, bib = Color(0xFF1B1E27),
        jersey = Jersey3D, helmet = Color(0xFFF7F7F7),
    )
    private val GhostPal = run {
        val g = Color.White; val f = Color(0xFFC9D2E2)
        Pal(f, f, f, g, f, g, g, f, g, g)
    }

    companion object {
        const val N = 90                // segmentos desenhados
        const val SEG = 0.5f            // comprimento de um segmento (unidades do mundo)
        const val NEAR = 0.6f           // primeiro segmento à frente da câmera
        const val RIDER_Z = 4.6f        // ciclista à frente da câmera
        const val CAM_H = 3.0f         // altura da câmera
        const val FOCAL = 0.95f
        const val ROAD_W = 1.15f        // meia largura da estrada
        /** Quanto do treino cabe à frente: profundidade por segundo de treino (placas chegando). */
        const val Z_PER_SEC = 0.6f
        val FOG = Color(0xFF8A7C93)
        /** Tamanho do ciclista em relação à estrada (um pouco maior que o real, para aparecer bem). */
        const val RIDER_SCALE = 1.25f
        val Jersey3D = Color(0xFF2BB8AA)
        val JerseyLight = Color(0xFF45D3C5)
        val JerseyDark = Color(0xFF1E9387)
        val Coral3D = Color(0xFFFF6B4A)
    }
}

private fun rnd3(i: Int): Float {
    val x = sin(i * 91.7 + 47.3) * 43758.5453
    return (x - floor(x)).toFloat()
}
