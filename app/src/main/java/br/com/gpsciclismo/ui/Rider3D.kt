package br.com.gpsciclismo.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Ciclista 3D de verdade (malha low-poly com luz suave), para a cena 3D.
 * O modelo é montado em metros a cada quadro a partir de um esqueleto simples
 * (pedal, joelho e quadril por cinemática inversa; tronco, braços e cabeça pela postura),
 * cerca de mil triângulos. A luz é calculada por vértice (sombreado suave) e os triângulos
 * são desenhados de trás para frente numa única chamada drawVertices.
 * Em Android antigo (sem drawVertices na GPU) desenha num bitmap pequeno só do tamanho do ciclista.
 */

/** Vetor 3D simples. */
internal class V(@JvmField val x: Float, @JvmField val y: Float, @JvmField val z: Float) {
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V(x * s, y * s, z * s)
    fun dot(o: V) = x * o.x + y * o.y + z * o.z
    fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len() = sqrt(x * x + y * y + z * z)
    fun norm(): V { val l = len(); return if (l < 1e-9f) this else V(x / l, y / l, z / l) }
}

private fun v(x: Float, y: Float, z: Float) = V(x, y, z)

/** Malha montada a cada quadro: posições e normais por vértice, cor base por triângulo. */
internal class Mesh3D(private val cap: Int = 2600) {
    val pos = FloatArray(cap * 9)
    val nrm = FloatArray(cap * 9)
    val col = IntArray(cap)
    var n = 0; private set

    fun reset() { n = 0 }

    /** Começa a partir de outra malha já montada (a bicicleta, que não muda). */
    fun copyFrom(o: Mesh3D) {
        System.arraycopy(o.pos, 0, pos, 0, o.n * 9)
        System.arraycopy(o.nrm, 0, nrm, 0, o.n * 9)
        System.arraycopy(o.col, 0, col, 0, o.n)
        n = o.n
    }

    fun tri(a: V, b: V, c: V, na: V, nb: V, nc: V, color: Int) {
        if (n >= cap) return
        val o = n * 9
        pos[o] = a.x; pos[o + 1] = a.y; pos[o + 2] = a.z
        pos[o + 3] = b.x; pos[o + 4] = b.y; pos[o + 5] = b.z
        pos[o + 6] = c.x; pos[o + 7] = c.y; pos[o + 8] = c.z
        nrm[o] = na.x; nrm[o + 1] = na.y; nrm[o + 2] = na.z
        nrm[o + 3] = nb.x; nrm[o + 4] = nb.y; nrm[o + 5] = nb.z
        nrm[o + 6] = nc.x; nrm[o + 7] = nc.y; nrm[o + 8] = nc.z
        col[n] = color
        n++
    }

    private fun flat(a: V, b: V, c: V, color: Int) {
        val f = (b - a).cross(c - a).norm()
        tri(a, b, c, f, f, f, color)
    }

    private fun basis(d: V): Pair<V, V> {
        val dn = d.norm()
        val a = if (abs(dn.y) < 0.9f) v(0f, 1f, 0f) else v(1f, 0f, 0f)
        val u = dn.cross(a).norm()
        return u to dn.cross(u)
    }

    /** Tubo cônico de [a] a [b] (membros, tubos do quadro), com tampas. */
    fun tube(a: V, b: V, ra: Float, rb: Float, color: Int, sides: Int = 8, caps: Boolean = true) {
        val (u, w) = basis(b - a)
        val ca = Array(sides) { i -> val t = 2f * PI.toFloat() * i / sides; u * cos(t) + w * sin(t) }
        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val a0 = a + ca[i] * ra; val a1 = a + ca[j] * ra
            val b0 = b + ca[i] * rb; val b1 = b + ca[j] * rb
            tri(a0, b0, b1, ca[i], ca[i], ca[j], color)
            tri(a0, b1, a1, ca[i], ca[j], ca[j], color)
            if (caps) {
                flat(a, a1, a0, color)
                flat(b, b0, b1, color)
            }
        }
    }

    /** Elipsoide com eixos [ex], [ey], [ez] (raios rx, ry, rz). */
    fun ellipsoid(c: V, rx: Float, ry: Float, rz: Float, color: Int, nu: Int = 10, nv: Int = 6,
                  ex: V = v(1f, 0f, 0f), ey: V = v(0f, 1f, 0f), ez: V = v(0f, 0f, 1f)) {
        fun p(i: Int, j: Int): V {
            val th = 2f * PI.toFloat() * i / nu; val ph = PI.toFloat() * j / nv - PI.toFloat() / 2
            return c + ex * (rx * cos(ph) * cos(th)) + ey * (ry * sin(ph)) + ez * (rz * cos(ph) * sin(th))
        }
        fun nn(i: Int, j: Int): V {
            val th = 2f * PI.toFloat() * i / nu; val ph = PI.toFloat() * j / nv - PI.toFloat() / 2
            return (ex * (cos(ph) * cos(th) / rx) + ey * (sin(ph) / ry) + ez * (cos(ph) * sin(th) / rz)).norm()
        }
        for (j in 0 until nv) for (i in 0 until nu) {
            val a = p(i, j); val b = p(i + 1, j); val cc = p(i + 1, j + 1); val d = p(i, j + 1)
            val na = nn(i, j); val nb = nn(i + 1, j); val nc = nn(i + 1, j + 1); val nd = nn(i, j + 1)
            if (j > 0) tri(a, cc, b, na, nc, nb, color)
            if (j < nv - 1) tri(a, d, cc, na, nd, nc, color)
        }
    }

    /** Pneu: toro em volta do eixo [axis]. */
    fun torus(c: V, axis: V, R: Float, r: Float, color: Int, nu: Int = 20, nv: Int = 4) {
        val (u, w) = basis(axis); val ax = axis.norm()
        fun rad(i: Int): V { val t = 2f * PI.toFloat() * i / nu; return u * cos(t) + w * sin(t) }
        fun nn(i: Int, j: Int): V { val ph = 2f * PI.toFloat() * j / nv; return rad(i) * cos(ph) + ax * sin(ph) }
        fun p(i: Int, j: Int): V = c + rad(i) * R + nn(i, j) * r
        for (i in 0 until nu) for (j in 0 until nv) {
            tri(p(i, j), p(i + 1, j), p(i + 1, j + 1), nn(i, j), nn(i + 1, j), nn(i + 1, j + 1), color)
            tri(p(i, j), p(i + 1, j + 1), p(i, j + 1), nn(i, j), nn(i + 1, j + 1), nn(i, j + 1), color)
        }
    }

    /** Aro fechado (roda de perfil alto), visível dos dois lados. */
    fun disk(c: V, axis: V, R: Float, color: Int, n: Int = 18) {
        val (u, w) = basis(axis); val ax = axis.norm()
        for (i in 0 until n) {
            val t0 = 2f * PI.toFloat() * i / n; val t1 = 2f * PI.toFloat() * (i + 1) / n
            val p0 = c + (u * cos(t0) + w * sin(t0)) * R; val p1 = c + (u * cos(t1) + w * sin(t1)) * R
            val off = ax * 0.004f
            tri(c + off, p0 + off, p1 + off, ax, ax, ax, color)
            val m = ax * -1f
            tri(c - off, p1 - off, p0 - off, m, m, m, color)
        }
    }

    /** Tronco: anéis elípticos ligados, com tampas. Normais radiais a partir do centro do anel. */
    fun loft(rings: List<Array<V>>, centers: List<V>, color: Int) {
        val k = rings[0].size
        for (r in 0 until rings.size - 1) {
            val a = rings[r]; val b = rings[r + 1]; val ca = centers[r]; val cb = centers[r + 1]
            for (i in 0 until k) {
                val j = (i + 1) % k
                tri(a[i], b[i], b[j], (a[i] - ca).norm(), (b[i] - cb).norm(), (b[j] - cb).norm(), color)
                tri(a[i], b[j], a[j], (a[i] - ca).norm(), (b[j] - cb).norm(), (a[j] - ca).norm(), color)
            }
        }
        val first = rings.first(); val last = rings.last()
        for (i in 0 until k) {
            val j = (i + 1) % k
            flat(centers.first(), first[j], first[i], color)
            flat(centers.last(), last[i], last[j], color)
        }
    }
}

private fun ik2(h: V, p: V, l1: Float, l2: Float, bend: V): V {
    val d = p - h
    val dist = d.len().coerceIn(abs(l1 - l2) + 1e-3f, l1 + l2 - 1e-3f)
    val dn = d.norm()
    val a = (l1 * l1 + dist * dist - l2 * l2) / (2 * dist)
    val hgt = sqrt(max(l1 * l1 - a * a, 0f))
    val b = (bend - dn * bend.dot(dn)).norm()
    return h + dn * a + b * hgt
}

private fun rgb(c: Long) = c.toInt()

private val JER = rgb(0xFF2BB8AA); private val WHITE = rgb(0xFFF5F5F5); private val SKIN = rgb(0xFFEDB48C)
private val BIB = rgb(0xFF1E212A); private val FRAME = rgb(0xFFF0ECE4); private val DECAL = rgb(0xFFFF6B4A)
private val TIRE = rgb(0xFF16181C); private val RIM = rgb(0xFF2E3440); private val SHOE = rgb(0xFFFF6B4A)
private val HELM = rgb(0xFFF7F7F7); private val METAL = rgb(0xFFB4BAC6); private val VENT = rgb(0xFF282C38)
private val LENS = rgb(0xFF191E2D)

private const val WR = 0.34f
private val REAR = v(0f, WR, -0.41f)
private val FRONT = v(0f, WR, 0.59f)
private val BB = v(0f, 0.27f, 0f)
private val X_AXIS = v(1f, 0f, 0f)

/** A bicicleta parada (rodas, quadro, selim, guidão): montada uma vez só. */
internal fun buildBike(m: Mesh3D) {
    m.reset()
    val R = WR
    val rear = REAR; val front = FRONT; val bb = BB
    val xAxis = X_AXIS
    for (c in arrayOf(rear, front)) {
        m.torus(c, xAxis, R - 0.012f, 0.014f, TIRE, nu = 20, nv = 4)
        m.disk(c, xAxis, R - 0.026f, RIM, n = 16)
        m.tube(c + v(-0.05f, 0f, 0f), c + v(0.05f, 0f, 0f), 0.012f, 0.012f, METAL, sides = 6)
    }
    // quadro
    val st = v(0f, 0.80f, -0.16f); val ht = v(0f, 0.84f, 0.47f); val htb = v(0f, 0.70f, 0.50f)
    m.tube(bb, htb, 0.022f, 0.02f, FRAME, 6); m.tube(bb, st, 0.02f, 0.018f, FRAME, 6)
    m.tube(st, ht, 0.018f, 0.016f, FRAME, 6); m.tube(bb, rear, 0.012f, 0.011f, FRAME, 6)
    m.tube(st, rear, 0.01f, 0.009f, FRAME, 6); m.tube(htb, ht, 0.024f, 0.022f, DECAL, 6)
    m.tube(htb, front, 0.013f, 0.012f, FRAME, 6)
    // canote, selim, mesa e guidão
    val seat = v(0f, 0.96f, -0.21f)
    m.tube(st, seat, 0.012f, 0.012f, BIB, 5)
    m.ellipsoid(seat + v(0f, 0.015f, 0.02f), 0.06f, 0.02f, 0.13f, BIB, 8, 4)
    m.tube(ht, v(0f, 0.90f, 0.56f), 0.015f, 0.015f, BIB, 5)
    m.tube(v(-0.20f, 0.90f, 0.56f), v(0.20f, 0.90f, 0.56f), 0.013f, 0.013f, BIB, 6)
    for (sx in floatArrayOf(-0.20f, 0.20f)) {
        m.tube(v(sx, 0.90f, 0.56f), v(sx, 0.86f, 0.66f), 0.013f, 0.013f, BIB, 5)
        m.tube(v(sx, 0.86f, 0.66f), v(sx, 0.76f, 0.62f), 0.013f, 0.013f, BIB, 5)
    }
}

/** Ciclista em cima da bicicleta, em metros: x = lado, y = para cima, z = para frente; chão em y = 0. */
internal fun buildRider(m: Mesh3D, bike: Mesh3D, crank: Float, posture: Float, wheelRot: Float) {
    m.copyFrom(bike)
    val bb = BB
    val xAxis = X_AXIS
    // marca no aro girando (mostra a roda andando)
    for (c in arrayOf(REAR, FRONT)) {
        val p = c + v(0f, sin(wheelRot), cos(wheelRot)) * (WR - 0.08f)
        m.tube(p + v(-0.006f, 0f, 0f), p + v(0.006f, 0f, 0f), 0.03f, 0.03f, JER, sides = 6)
    }

    // corpo
    val q = posture.coerceIn(0f, 1f)
    val hipc = v(0f, 1.02f, -0.20f)
    val th = Math.toRadians((44 + (15 - 44) * q).toDouble()).toFloat()
    val tdir = v(0f, sin(th), cos(th))
    val tl = 0.60f
    val shc = hipc + tdir * tl
    val up = v(0f, cos(th), -sin(th))
    val rings = ArrayList<Array<V>>(); val centers = ArrayList<V>()
    for (pr in TORSO_PROFILE) {
        val c = hipc + tdir * (tl * pr[0])
        centers += c
        rings += Array(12) { i -> val a = 2f * PI.toFloat() * i / 12; c + xAxis * (pr[1] * cos(a)) + up * (pr[2] * sin(a)) }
    }
    m.loft(rings, centers, JER)
    // faixa branca nas costas
    val c1 = hipc + tdir * (tl * 0.55f); val c2 = hipc + tdir * (tl * 0.62f)
    for (i in 0 until 12) {
        val a0 = 2f * PI.toFloat() * i / 12; val a1 = 2f * PI.toFloat() * (i + 1) / 12
        if (sin(a0) <= -0.2f) continue
        val r1a = c1 + xAxis * (0.183f * cos(a0)) + up * (0.128f * sin(a0)); val r1b = c1 + xAxis * (0.183f * cos(a1)) + up * (0.128f * sin(a1))
        val r2a = c2 + xAxis * (0.188f * cos(a0)) + up * (0.127f * sin(a0)); val r2b = c2 + xAxis * (0.188f * cos(a1)) + up * (0.127f * sin(a1))
        val na = (r1a - c1).norm(); val nb = (r1b - c1).norm()
        m.tri(r1a, r2a, r2b, na, na, nb, WHITE); m.tri(r1a, r2b, r1b, na, nb, nb, WHITE)
    }
    // quadril (bermuda)
    m.ellipsoid(hipc + v(0f, 0.01f, 0.02f), 0.145f, 0.085f, 0.13f, BIB, 10, 5)
    // pernas
    for (sgn in intArrayOf(-1, 1)) {
        val s = sgn.toFloat()
        val a = crank + if (sgn < 0) 0f else PI.toFloat()
        val pedal = bb + v(s * 0.12f, 0.17f * sin(a), 0.17f * cos(a))
        val hip = hipc + v(s * 0.10f, -0.02f, 0f)
        val ankle = pedal + v(0f, 0.06f, -0.04f)
        val knee = ik2(hip, ankle, 0.46f, 0.44f, v(s * 0.08f, 0.3f, 1f))
        m.tube(hip, knee, 0.085f, 0.062f, BIB, 8)
        m.tube(hip + (knee - hip) * 0.75f, knee, 0.066f, 0.06f, SKIN, 8)
        m.tube(knee, ankle, 0.058f, 0.036f, SKIN, 8)
        m.tube(ankle + v(0f, 0.07f, 0f), ankle, 0.037f, 0.036f, WHITE, 7)
        m.ellipsoid(pedal + v(0f, 0.025f, 0.03f), 0.045f, 0.035f, 0.13f, SHOE, 8, 4)
        m.tube(bb + v(s * 0.04f, 0f, 0f), pedal, 0.012f, 0.012f, METAL, 5)
    }
    // braços
    for (sgn in intArrayOf(-1, 1)) {
        val s = sgn.toFloat()
        val sh = shc + v(s * 0.18f, -0.02f, 0f)
        val hoods = v(s * 0.20f, 0.90f, 0.62f); val drops = v(s * 0.20f, 0.80f, 0.63f)
        val hand = hoods + (drops - hoods) * max(0f, (q - 0.5f) * 2f)
        val el = ik2(sh, hand, 0.30f, 0.30f, v(s * 0.6f, -0.6f, -0.3f))
        m.tube(sh, el, 0.058f, 0.046f, JER, 8)
        m.tube(el, hand, 0.042f, 0.034f, SKIN, 8)
        m.ellipsoid(hand, 0.04f, 0.035f, 0.045f, BIB, 6, 4)
    }
    // pescoço, cabeça, capacete e óculos
    val nk = th + 0.30f + 0.45f * q
    val head = shc + v(0f, sin(nk), cos(nk)) * 0.15f
    m.tube(shc - tdir * 0.03f, head, 0.055f, 0.048f, SKIN, 8)
    m.ellipsoid(head, 0.085f, 0.10f, 0.10f, SKIN, 10, 6)
    val fwd = v(0f, sin(nk - 0.9f), cos(nk - 0.9f)).norm()
    val upv = fwd.cross(xAxis).norm()
    val hcn = head + upv * 0.045f - fwd * 0.02f
    m.ellipsoid(hcn, 0.105f, 0.085f, 0.155f, HELM, 12, 6, xAxis, upv, fwd)
    m.tube(hcn + upv * 0.08f - fwd * 0.14f, hcn + upv * 0.085f + fwd * 0.10f, 0.018f, 0.018f, JER, 6)
    for (sx in floatArrayOf(-0.055f, 0.055f)) {
        val o = v(sx, 0f, 0f)
        m.tube(hcn + upv * 0.072f - fwd * 0.10f + o, hcn + upv * 0.078f + fwd * 0.06f + o, 0.012f, 0.012f, VENT, 5)
    }
    m.ellipsoid(head + fwd * 0.075f + upv * 0.01f, 0.085f, 0.025f, 0.03f, LENS, 8, 4, xAxis, upv, fwd)
}

/** Perfil do tronco: posição ao longo do tronco (0 = quadril, 1 = ombros), meia largura, meia espessura. */
private val TORSO_PROFILE = arrayOf(
    floatArrayOf(0f, 0.14f, 0.10f), floatArrayOf(0.2f, 0.15f, 0.115f), floatArrayOf(0.45f, 0.165f, 0.125f),
    floatArrayOf(0.7f, 0.185f, 0.12f), floatArrayOf(0.86f, 0.19f, 0.105f), floatArrayOf(0.96f, 0.16f, 0.08f),
    floatArrayOf(1f, 0.09f, 0.05f),
)

/**
 * Projeta e desenha a malha. A câmera é a mesma da estrada: em (0, camY, 0) olhando para +z,
 * tela x = cx + X·k, y = horizon + (camY − Y)·k, com k = focal / Z.
 */
internal class RiderRenderer {
    private val mesh = Mesh3D()
    private val bike = Mesh3D(1200).also { buildBike(it) }
    private var keys = LongArray(0)
    private var verts = FloatArray(0)
    private var colors = IntArray(0)
    private val paint = Paint().apply { isAntiAlias = true }
    private var bmp: Bitmap? = null
    private var bmpCanvas: Canvas? = null
    // posições já no mundo e projetadas
    private var wpos = FloatArray(0)
    private var spos = FloatArray(0)

    /**
     * Desenha o ciclista com o ponto de contato do chão em ([wx], [wy], [wz]) (unidades do mundo).
     * [scale] = unidades do mundo por metro; [lean] em graus (inclinação na curva).
     */
    fun draw(
        canvas: Canvas, crank: Float, posture: Float, wheelRot: Float,
        wx: Float, wy: Float, wz: Float, scale: Float, lean: Float,
        camY: Float, focal: Float, cx: Float, horizon: Float, alpha: Int = 255,
    ) {
        buildRider(mesh, bike, crank, posture, wheelRot)
        val n = mesh.n
        if (keys.size < n) { keys = LongArray(n); verts = FloatArray(n * 6); colors = IntArray(n * 3) }
        if (wpos.size < n * 9) { wpos = FloatArray(n * 9); spos = FloatArray(n * 6) }
        val lr = Math.toRadians(lean.toDouble())
        val lc = cos(lr).toFloat(); val ls = sin(lr).toFloat()
        val p = mesh.pos; val nr = mesh.nrm
        // luz vindo de cima, um pouco da esquerda e de trás da câmera
        val lx = -0.40f; val ly = 0.80f; val lz = -0.45f
        val ll = sqrt(lx * lx + ly * ly + lz * lz)
        var vis = 0
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (t in 0 until n) {
            val o = t * 9
            // mundo: inclina em volta do eixo z (contato com o chão) e posiciona
            for (k in 0 until 3) {
                val x = p[o + k * 3]; val y = p[o + k * 3 + 1]; val z = p[o + k * 3 + 2]
                wpos[o + k * 3] = wx + (x * lc - y * ls) * scale
                wpos[o + k * 3 + 1] = wy + (x * ls + y * lc) * scale
                wpos[o + k * 3 + 2] = wz + z * scale
            }
            val ax = wpos[o]; val ay = wpos[o + 1]; val az = wpos[o + 2]
            val e1x = wpos[o + 3] - ax; val e1y = wpos[o + 4] - ay; val e1z = wpos[o + 5] - az
            val e2x = wpos[o + 6] - ax; val e2y = wpos[o + 7] - ay; val e2z = wpos[o + 8] - az
            val fx = e1y * e2z - e1z * e2y; val fy = e1z * e2x - e1x * e2z; val fz = e1x * e2y - e1y * e2x
            val ccx = (ax + wpos[o + 3] + wpos[o + 6]) / 3; val ccy = (ay + wpos[o + 4] + wpos[o + 7]) / 3
            val ccz = (az + wpos[o + 5] + wpos[o + 8]) / 3
            val vx = ccx; val vy = ccy - camY; val vz = ccz
            if (fx * vx + fy * vy + fz * vz >= 0f) continue      // de costas para a câmera
            if (ccz < 0.3f) continue
            // projeção
            var ok = true
            for (k in 0 until 3) {
                val z = wpos[o + k * 3 + 2]
                if (z < 0.2f) { ok = false; break }
                val kk = focal / z
                val sx = cx + wpos[o + k * 3] * kk
                val sy = horizon + (camY - wpos[o + k * 3 + 1]) * kk
                spos[t * 6 + k * 2] = sx; spos[t * 6 + k * 2 + 1] = sy
                minX = min(minX, sx); maxX = max(maxX, sx); minY = min(minY, sy); maxY = max(maxY, sy)
            }
            if (!ok) continue
            val dist = sqrt(vx * vx + vy * vy + vz * vz)
            keys[vis++] = (java.lang.Float.floatToIntBits(dist).toLong() shl 20) or t.toLong()
        }
        if (vis == 0) return
        java.util.Arrays.sort(keys, 0, vis)
        // de trás para frente: maior distância primeiro
        var out = 0
        val vlen = sqrt(1f)
        for (i in vis - 1 downTo 0) {
            val t = (keys[i] and 0xFFFFF).toInt()
            val o = t * 9
            val base = mesh.col[t]
            val br = (base shr 16) and 0xFF; val bg = (base shr 8) and 0xFF; val bbv = base and 0xFF
            for (k in 0 until 3) {
                // normal inclinada junto com o corpo
                val nx0 = nr[o + k * 3]; val ny0 = nr[o + k * 3 + 1]; val nz = nr[o + k * 3 + 2]
                val nx = nx0 * lc - ny0 * ls; val ny = nx0 * ls + ny0 * lc
                val diff = max(0f, (nx * lx + ny * ly + nz * lz) / ll)
                // brilho de borda (contorno de luz), deixa a forma mais "redonda"
                val wvx = wpos[o + k * 3]; val wvy = wpos[o + k * 3 + 1] - camY; val wvz = wpos[o + k * 3 + 2]
                val wl = sqrt(wvx * wvx + wvy * wvy + wvz * wvz) * vlen
                val facing = abs((nx * wvx + ny * wvy + nz * wvz) / wl)
                val rim = (1f - facing).let { it * it * it } * 0.30f
                val f = 0.42f + 0.68f * diff + rim
                val r = min(255, (br * f).toInt()); val g = min(255, (bg * f).toInt()); val b = min(255, (bbv * f).toInt())
                colors[out * 3 + k] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
                verts[out * 6 + k * 2] = spos[t * 6 + k * 2]
                verts[out * 6 + k * 2 + 1] = spos[t * 6 + k * 2 + 1]
            }
            out++
        }
        val count = out * 3
        if (Build.VERSION.SDK_INT >= 29 || !canvas.isHardwareAccelerated) {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, count * 2, verts, 0, null, 0, colors, 0, null, 0, 0, paint)
        } else {
            // Android antigo: drawVertices não funciona na GPU; desenha num bitmap só do tamanho do ciclista
            val l = (minX - 2).toInt(); val tp = (minY - 2).toInt()
            val w = (maxX - minX + 4).toInt().coerceIn(1, 2048); val h = (maxY - minY + 4).toInt().coerceIn(1, 2048)
            var b = bmp
            if (b == null || b.width < w || b.height < h) {
                b?.recycle()
                b = Bitmap.createBitmap(max(w, 64), max(h, 64), Bitmap.Config.ARGB_8888)
                bmp = b; bmpCanvas = Canvas(b)
            }
            val bc = bmpCanvas!!
            b.eraseColor(0)
            bc.save(); bc.translate(-l.toFloat(), -tp.toFloat())
            bc.drawVertices(Canvas.VertexMode.TRIANGLES, count * 2, verts, 0, null, 0, colors, 0, null, 0, 0, paint)
            bc.restore()
            canvas.drawBitmap(b, l.toFloat(), tp.toFloat(), null)
        }
    }
}
