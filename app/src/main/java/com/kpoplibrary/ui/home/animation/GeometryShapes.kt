package com.kpoplibrary.ui.home.animation

import com.kpoplibrary.ui.home.animation.LineForm.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Only open curves use the extra horizontal span. One unit is always the original radius. */
internal fun LineFrame.sample(scene: LineScene, millis: Int, halfSpan: Float) {
    count = 0
    sweep = if (scene.form in longLines) 1f else 0f
    val time = millis * .001f * scene.speed
    val t = scene.phase + time + .17f * sin(time * 1.7f)
    val breath = .5f + .5f * sin(t * 1.37f)
    val amplitude = scene.amplitude
    val n = scene.strands
    val petals = scene.petals
    when (scene.form) {
        RIBBON -> {
            for (k in 0 until n) add(.92f - .31f * abs(lane(k, n)), .94f)
            for (i in 0..SEGMENTS) {
                val x = halfSpan * axis(i)
                val z = x / 1.82f
                val fold = z * 3.6f - t
                val cross = .31f * cos(2.3f * z + t * .6f)
                val tail = .14f * sin(z * 5f + t)
                for (k in 0 until n) {
                    val v = lane(k, n)
                    val y = .39f * sin(fold + .67f * v) + v * cross + tail
                    lines[k].point(i, x, amplitude * y)
                }
            }
        }
        SINE -> for (k in 0..2) {
            val line = add(.96f - .2f * k, 1.16f - .14f * k)
            val freq = 4.1f + 1.55f * k + .58f * sin(.72f * t)
            for (i in 0..SEGMENTS) {
                val z = axis(i)
                val x = halfSpan * z
                val wave = sin(freq * x / 1.84f + t * (1f + .52f * k) + 2.1f * k)
                line.point(i, x, (.77f - .16f * k) * amplitude * wave * (1f - .64f * z * z))
            }
        }
        HELIX -> {
            val line = add(.98f, 1.09f)
            // Continue the coils past each edge, including the part of a turn that
            // doubles back. This keeps the cut at the bezel stable as the phase moves.
            // Let the initially tight turns unwind from left to right.
            val extra = 1.8f * (1f - smooth(millis / 1400f))
            val turns = n + 2.1f + extra + .34f * sin(.85f * t)
            val coil = 1.1f * halfSpan / (turns - 1.1f)
            for (i in 0..SEGMENTS) {
                val z = axis(i)
                val a = (z * turns + extra) * TAU * .5f - t
                line.point(i, (halfSpan + coil) * z + coil * cos(a), (.62f + .17f * breath) * sin(a))
            }
        }
        DOUBLE_HELIX -> {
            fun wave(x: Float) = .61f * amplitude * sin(x * (5.95f / 1.68f) - t * 1.45f)
            for (side in -1..1 step 2) {
                val line = add(.98f, 1.12f)
                for (i in 0..SEGMENTS) {
                    val x = halfSpan * axis(i)
                    line.point(i, x, side * wave(x))
                }
            }
            for (i in 0..10) {
                val x = halfSpan * lane(i, 11)
                val y = wave(x)
                add(.45f, .81f).segment(x, -y, x, y)
            }
        }
        THREAD -> for (k in 0..2) {
            val line = add(.95f - .16f * k)
            val twist = .54f + .26f * sin(t + k * .58f)
            for (i in 0..SEGMENTS) {
                val z = axis(i)
                val a = 5.4f * z + k * .71f - .75f * t
                val gather = 1f - z * z
                val x = 1.77f * z + (halfSpan - 1.77f) * z * z * z
                line.point(i, x - twist * gather * sin(a),
                    .7f * gather * cos(a) + (k - 1) * .13f + .1f * sin(z * 3f + t))
            }
        }
        FAN -> for (k in 0 until n) {
            val v = lane(k, n)
            val line = add(.95f - .22f * abs(v), .93f, start = if (k == 0) 1.65f else 0f)
            // A shared origin travels off the left edge. The tips pass the opposite
            // edge in succession, then the spacing opens back along the strands.
            val open = smooth(millis / (scene.holdMs * .45f))
            val tip = halfSpan * (1f + (.1f * sin(k * 2.4f) - .02f) * (1f - open))
            val height = .68f + .15f * breath
            for (i in 0..SEGMENTS) {
                val u = i.toFloat() / SEGMENTS
                val bow = 1f - .22f * axis(i) * axis(i)
                val spread = smooth(u + open * .88f) * height * bow
                line.point(i, mix(-halfSpan, tip, u), v * spread + .07f * sin(t + 3f * u))
            }
        }
        ORBIT -> {
            val orbits = n - 2
            for (k in 0 until orbits) {
                val v = lane(k, orbits)
                val angle = v * (.5f + .25f * breath) + .12f * cos(t + k)
                val a = 1.22f - .14f * abs(v)
                val b = .28f + .11f * sin(t + k * 1.7f)
                val phase = t * (1.2f + k * .22f) + 1.8f * k
                ellipse(0f, 0f, a, b, angle, phase, .78f, dot = if (k % 2 == 0) 1.7f else 0f)
            }
        }
        INFINITY -> for (k in -1..1) {
            val path = add(if (k == 0) .98f else .57f, 1f)
            val phase = k * (.14f + .12f * breath)
            val slant = .14f * cos(t)
            for (i in 0..SEGMENTS) {
                val a = Circle.angle[i]
                path.point(i, (1.35f + .07f * k) * Circle.x[i],
                    .57f * sin(2f * a + phase) + slant * Circle.x[i] + .08f * k)
            }
        }
        MOBIUS -> {
            for (k in 0 until n) add(.5f + .43f * abs(lane(k, n)), .86f)
            for (i in 0..SEGMENTS) {
                val twist = Circle.angle[i] * .5f + t * .72f
                val extension = .35f * cos(twist)
                val depth = .32f * sin(twist)
                for (k in 0 until n) {
                    val v = lane(k, n)
                    val r = 1.03f + v * extension
                    lines[k].point(i, r * Circle.x[i],
                        .52f * r * Circle.y[i] + v * depth + .10f * Circle.x[i])
                }
            }
        }
        SPIROGRAPH -> {
            val line = add(.95f, 1.01f)
            for (i in 0..SEGMENTS) {
                val a = Circle.angle[i]
                val b = a * (if (petals == 6) 5 else petals) + t * .58f
                val r = .29f + .14f * breath
                line.point(i, .51f * sin(a * 2) + r * sin(b), -.51f * cos(a * 2) + r * cos(b))
            }
        }
        LISSAJOUS -> {
            val line = add(.95f, 1.01f, start = 1.45f)
            val ratio = if (n == 5) 2 else 3
            for (i in 0..SEGMENTS) {
                val a = Circle.angle[i]
                line.point(i, 1.06f * sin(a * ratio + t * .79f), .81f * sin(a * (ratio + 1) - t * .23f))
            }
        }
        TORUS -> {
            val slices = n * 2
            val tilt = .62f + .09f * sin(t)
            // The two visible silhouettes bind the rotating cross sections together.
            ellipse(0f, 0f, 1.155f, .89f * tilt + .27f, 0f, 0f, .86f)
            ellipse(0f, 0f, .625f, .89f * tilt - .27f, 0f, 0f, .77f)
            for (k in 0 until slices) {
                val a = k * TAU / slices + .24f * t
                val x = sin(a)
                val y = cos(a)
                val line = add(.68f + .28f * y, .89f)
                for (i in 0..SEGMENTS) {
                    val radius = .89f + .265f * Circle.x[i]
                    line.point(i, radius * x, tilt * radius * y + .22f * Circle.y[i])
                }
            }
        }
        CONSTELLATION -> {
            // Adjacent stars share the very same moving endpoint.
            var x = 0f
            var y = 0f
            for (i in CONSTELLATION_X.indices) {
                val nx = CONSTELLATION_X[i] + .115f * sin(t * .86f + 1.74f * i)
                val ny = CONSTELLATION_Y[i] + .155f * cos(t + 1.5f * i)
                if (i != 0) {
                    add(.84f, .83f, if (i == 1) 1.7f else 0f, 1.66f + .57f * sin(t + i))
                        .segment(x, y, nx, ny)
                }
                x = nx
                y = ny
            }
        }
        STARBURST -> {
            val rays = n * 2
            for (k in 0 until rays) {
                val a = TAU * k / rays + .17f * sin(.7f * t) + scene.tilt
                val length = .76f + .16f * sin(t * 1.6f + k * 2.48f)
                val start = .055f + .11f * (.5f + .5f * cos(t + k))
                val dot = if (k % 3 == 0) 1.6f + .48f * cos(t + k) else 0f
                add(.84f + .14f * sin(t + k), if (k % 2 == 0) 1.26f else .9f, end = dot)
                    .segment(start * cos(a), start * sin(a), length * cos(a), length * sin(a))
            }
        }
        SHOOTING_STAR -> {
            val x = .85f + .46f * sin(t * .83f)
            val y = -.12f + .23f * sin(1.66f * t)
            for (k in 0..2) {
                val line = add(.93f - .22f * k, 1.12f - .12f * k)
                for (i in 0..SEGMENTS) {
                    val u = i.toFloat() / SEGMENTS
                    val v = 1f - u
                    line.point(i, mix(-1.56f + .24f * k, x - .16f, u),
                        mix(.56f + .09f * k, y, u) - (2.58f - .49f * k) * u * v)
                }
            }
            sparkle(x, y, .32f + .095f * breath, scene.tilt + t * .33f)
        }
        GALAXY -> for (k in 0..2) {
            val path = add(.91f, 1f, end = 1.42f)
            val twist = 6.25f + sin(t)
            for (i in 0..SEGMENTS) {
                val u = i.toFloat() / SEGMENTS
                val a = TAU * k / 3f + t * .47f + twist * u
                val r = .083f + .86f * u * u
                path.point(i, r * cos(a), r * sin(a))
            }
        }
        SPARKLE -> {
            val angle = scene.tilt + .33f * sin(t * .73f)
            sparkle(0f, 0f, .81f + .13f * breath, angle)
            sparkle(0f, 0f, .41f + .19f * (1f - breath), -.4f * angle)
        }
        FLOWER -> for (layer in 0..1) {
            val line = add(if (layer == 0) .98f else .68f, 1.07f)
            for (i in 0..SEGMENTS) {
                val a = Circle.angle[i]
                val r = (.66f - layer * .18f) + (.17f + breath * .115f) *
                    cos(a * petals - .95f * t + .43f * layer)
                line.point(i, r * Circle.x[i], r * Circle.y[i])
            }
        }
        BUTTERFLY -> {
            val lift = .065f * cos(t)
            for (side in -1..1 step 2) {
                val spread = (.81f + .39f * breath) * side
                for (layer in 0..1) {
                    val path = add(.98f - .46f * layer, 1.01f - .15f * layer)
                    for (i in 0..SEGMENTS) {
                        val x = WING.xy[i * 2]
                        val y = WING.xy[i * 2 + 1]
                        path.point(i, spread * x * (1f - .32f * layer),
                            y * (1f - .36f * layer) + lift * x)
                    }
                }
                add(.8f, .85f, end = 1.05f).segment(0f, -.12f, .17f * side, -.47f)
            }
            add(.95f, 1.25f).segment(0f, -.16f, 0f, .37f)
        }
        RIPPLE -> for (k in 0..3) {
            val r = .19f + .22f * k + .072f * sin(t * 1.9f - k * 1.32f)
            val drift = .56f * (1f - r)
            ellipse(drift * sin(t), drift * cos(t), r, r, 0f, 0f, .92f - .10f * k)
        }
        BLOOM -> for (k in 0 until petals) {
            val a = TAU * k / petals + scene.tilt + .16f * sin(t)
            val radius = .37f + .085f * breath
            val spread = .13f + .135f * (.5f + .5f * cos(1.37f * t))
            ellipse(radius * cos(a), radius * sin(a), .485f, spread, a + .42f * cos(t), 0f, .9f)
        }
        DOUBLE_HEART -> for (side in -1..1 step 2) {
            val shift = side * (.39f + .15f * sin(t))
            val bob = side * .135f * cos(t)
            val line = add(.96f, 1.1f)
            for (i in 0..SEGMENTS) {
                line.point(i, shift + .69f * HEART_X[i], .69f * HEART_Y[i] + bob)
            }
        }
        HEARTBEAT -> {
            val line = add(.98f, 1.18f)
            val fold = smooth((millis.toFloat() / scene.holdMs - .29f) / .5f)
            sweep = 1f - fold
            val shift = .083f * sin(t * 2.1f)
            val scale = .87f + .062f * sin(3.28f * t)
            for (i in 0..SEGMENTS) {
                val z = axis(i)
                val x = z + shift
                val pulse = .19f * peak(x + .34f, .1f) - .18f * peak(x + .105f, .055f) +
                    .85f * peak(x, .075f) - .54f * peak(x - .104f, .067f) + .21f * peak(x - .32f, .14f)
                // Keep the pulse narrow. Only the flat leads extend out to the bezel.
                val lead = z * (halfSpan - 1.76f) * smooth((abs(z) - .55f) / .45f)
                line.point(i, mix(z * 1.76f + lead, scale * HEART_X[i], fold),
                    mix(-pulse * amplitude, scale * HEART_Y[i], fold))
            }
        }
        SOUND_WAVE -> {
            val bars = n * 2 + 1
            // The central bar is the strand that becomes the beam during a wave transition.
            for (i in 0 until bars) {
                val k = (i + n) % bars
                val z = lane(k, bars)
                val beat = .5f + .5f * sin(3.13f * t + k * 1.39f)
                val h = .071f + (.4f + .38f * beat) * (1f - .76f * z * z) *
                    (.78f + .22f * cos(t * 2.35f - k))
                add(.97f - .39f * abs(z), 1.38f).segment(z * 1.33f, -h, z * 1.33f, h)
            }
        }
        HEART_ORBIT -> {
            val path = add(.99f, 1.13f)
            val scale = .66f + .069f * sin(2.3f * t)
            for (i in 0..SEGMENTS) path.point(i, scale * HEART_X[i], scale * HEART_Y[i])
            ellipse(0f, .05f, 1.27f, .36f, -.36f + .19f * sin(.91f * t), 1.88f * t, .75f, 1.8f)
        }
        TWINKLE -> {
            sparkle(-.29f, .025f, .59f + .17f * breath, scene.tilt + .16f * cos(t))
            sparkle(.62f, -.43f, .26f + .135f * sin(t * 1.71f), -.18f)
            sparkle(.68f, .43f, .19f + .116f * sin(1.71f * t + 2.1f), .14f)
            sparkle(-1.11f, -.4f, .128f + .075f * cos(t * 2f), .22f)
        }
    }
}

private fun axis(i: Int) = 2f * i / SEGMENTS - 1f
private fun lane(i: Int, n: Int) = 2f * i / (n - 1) - 1f
private fun peak(x: Float, width: Float) = (1f - abs(x) / width).coerceAtLeast(0f)

private fun LineFrame.ellipse(
    cx: Float, cy: Float, rx: Float, ry: Float, tilt: Float, phase: Float, alpha: Float, dot: Float = 0f
) {
    val line = add(alpha, .96f, dot)
    val c = cos(tilt)
    val s = sin(tilt)
    val cp = cos(phase)
    val sp = sin(phase)
    for (i in 0..SEGMENTS) {
        val x = rx * (Circle.x[i] * cp - Circle.y[i] * sp)
        val y = ry * (Circle.x[i] * sp + Circle.y[i] * cp)
        line.point(i, cx + x * c - y * s, cy + y * c + x * s)
    }
}

private fun LineFrame.sparkle(cx: Float, cy: Float, r: Float, angle: Float) {
    val line = add(.98f, 1.09f)
    val c = cos(angle)
    val s = sin(angle)
    for (i in 0..SEGMENTS) {
        val x = Circle.x[i]
        val y = Circle.y[i]
        val dx = r * x * (.13f + .87f * x * x)
        val dy = r * y * (.13f + .87f * y * y)
        line.point(i, cx + dx * c - dy * s, cy + dy * c + dx * s)
    }
}

private val CONSTELLATION_X = floatArrayOf(-1.54f, -.99f, -.52f, .08f, .48f, 1.32f, 1.1f)
private val CONSTELLATION_Y = floatArrayOf(.06f, -.48f, -.34f, .29f, -.46f, -.04f, .51f)
private val WING = Strand().apply {
    // A closed chain of four cubics with a notch between the forewing and hindwing.
    val x = floatArrayOf(.025f, .08f, .81f, .99f, 1.18f, .93f, .63f, .89f, .68f, .38f, .14f, .08f, .025f)
    val y = floatArrayOf(.02f, -.36f, -1.02f, -.74f, -.48f, -.01f, .05f, .21f, .83f, .73f, .65f, .28f, .02f)
    for (i in 0..SEGMENTS) {
        val pos = 4f * i / SEGMENTS
        val section = minOf(3, pos.toInt())
        val u = pos - section
        val v = 1f - u
        val j = section * 3
        fun cubic(p: FloatArray) = v * v * v * p[j] + 3f * u * v * v * p[j + 1] +
            3f * u * u * v * p[j + 2] + u * u * u * p[j + 3]
        point(i, cubic(x), cubic(y))
    }
}
private val HEART_X = FloatArray(SEGMENTS + 1) { i ->
    val s = -Circle.x[i]
    s * s * s
}
private val HEART_Y = FloatArray(SEGMENTS + 1) { i ->
    val a = Circle.angle[i]
    (13f * cos(a) + 5f * cos(2f * a) - 2f * cos(3f * a) + cos(4f * a) - 2.5f) / 15f
}
