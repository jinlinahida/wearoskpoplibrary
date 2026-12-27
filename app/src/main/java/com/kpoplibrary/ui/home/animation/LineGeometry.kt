package com.kpoplibrary.ui.home.animation

import com.kpoplibrary.ui.home.animation.LineForm.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val TAU = (2 * PI).toFloat()
internal const val SEGMENTS = 120
internal const val MAX_LINES = 16

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun smooth(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Units are the vertical radius of the drawing. Each curve is sampled in the same direction. */
internal class Strand {
    val xy = FloatArray(2 * (SEGMENTS + 1))
    var alpha = 1f
    var width = 1f
    var startDot = 0f
    var endDot = 0f
    var straight = false

    fun point(i: Int, x: Float, y: Float) {
        xy[2 * i] = x
        xy[2 * i + 1] = y
    }

    fun segment(x0: Float, y0: Float, x1: Float, y1: Float) {
        straight = true
        for (i in 0..SEGMENTS) {
            val u = i.toFloat() / SEGMENTS
            point(i, mix(x0, x1, u), mix(y0, y1, u))
        }
    }
}

internal class LineFrame(capacity: Int = MAX_LINES) {
    val lines = Array(capacity) { Strand() }
    var count = 0
    var sweep = 0f

    fun add(alpha: Float = .94f, width: Float = 1f, start: Float = 0f, end: Float = 0f): Strand {
        val line = lines[count++]
        line.alpha = alpha
        line.width = width
        line.startDot = start
        line.endDot = end
        line.straight = false
        return line
    }
}

/** Reused samples on a clockwise circle starting at twelve o'clock. */
internal object Circle {
    val angle = FloatArray(SEGMENTS + 1) { TAU * it / SEGMENTS }
    val x = FloatArray(SEGMENTS + 1) { sin(angle[it]) }
    val y = FloatArray(SEGMENTS + 1) { -cos(angle[it]) }
}

/**
 * A transition borrows the next scene's negative time, so that its first fully displayed
 * frame is also the exact end of the transition. This also holds at the loop boundary.
 */
internal class LineGeometry(private val halfSpan: Float) {
    private val from = LineFrame()
    private val to = LineFrame()
    private val result = LineFrame()
    private val beam = LineFrame(1).apply {
        sweep = 1f
        add(.98f, 1.1f).segment(-halfSpan, 0f, halfSpan, 0f)
    }

    fun frame(program: LineProgram, millis: Long): LineFrame {
        var local = (millis % program.durationMs).toInt()
        var index = 0
        while (local >= program.scenes[index].durationMs) {
            local -= program.scenes[index++].durationMs
        }
        val scene = program.scenes[index]
        if (local <= scene.holdMs) {
            from.sample(scene, local, halfSpan)
            return from
        }
        val next = program.scenes[(index + 1) % program.scenes.size]
        val fraction = (local - scene.holdMs).toFloat() / scene.morphMs
        val mode = transition(scene.form, next.form)
        val guide = if (mode == Transition.SWEEP) beam else mode.guide
        if (guide == null) {
            from.sample(scene, local, halfSpan)
            to.sample(next, local - scene.durationMs, halfSpan)
            blend(from, to, smooth(fraction), result)
        } else {
            // Only one moving shape is needed on either side of the same fixed fold.
            val outgoing = fraction < .5f
            val current = if (outgoing) scene else next
            val progress = if (outgoing) fraction else 1f - fraction
            from.sample(current, if (outgoing) local else local - scene.durationMs, halfSpan)
            // Flatten a wave quickly and leave a short beat before its ends pull in.
            // When both sides are waves they share that beat.
            val foldDuration = when {
                mode != Transition.SWEEP || from.sweep == 0f -> .5f
                scene.form in longLines && (next.form in longLines || next.form == HEARTBEAT) -> .38f
                else -> .24f
            }
            val bars = current.form == DOUBLE_HELIX || current.form == SOUND_WAVE
            blend(from, guide, smooth(progress / foldDuration), result, collapseBars = bars && guide === beam)
        }
        return result
    }
}

// Sample each common contour just once, in the same direction as the moving curves.
internal enum class Transition(val guide: LineFrame?) {
    DIRECT(null), SWEEP(null),
    BEAM(guideLine { i -> point(i, (i.toFloat() / SEGMENTS - .5f) * 3.25f, .05f * Circle.x[i]) }),
    RING(guideLine { i -> point(i, .73f * Circle.x[i], .73f * Circle.y[i]) }),
    HUB(LineFrame(1).apply { add(.98f, 1.1f, start = 1.65f).segment(-.43f, 0f, .43f, 0f) })
}

private fun guideLine(sample: Strand.(Int) -> Unit) = LineFrame(1).apply {
    val line = add(.98f, 1.1f)
    for (i in 0..SEGMENTS) line.sample(i)
}

private val waves = setOf(FAN, RIBBON, SINE, THREAD, HELIX)
internal val longLines = waves + DOUBLE_HELIX
private val outlines = setOf(FLOWER, RIPPLE, SPARKLE, TWINKLE)
private val rings = outlines + setOf(BLOOM, ORBIT, MOBIUS, TORUS, SPIROGRAPH, LISSAJOUS, INFINITY, GALAXY)

internal fun transition(a: LineForm, b: LineForm): Transition = when {
    a in waves && b in waves || a in outlines && b in outlines -> Transition.DIRECT
    a == DOUBLE_HEART && b == HEART_ORBIT || a == HEART_ORBIT && b == DOUBLE_HEART -> Transition.DIRECT
    a == STARBURST || b == STARBURST -> Transition.HUB
    a in rings && b in rings -> Transition.RING
    a in longLines || b in longLines || b == HEARTBEAT -> Transition.SWEEP
    else -> Transition.BEAM
}

/** Additional strands grow out of existing contours, with zero visibility at the join. */
private fun blend(a: LineFrame, b: LineFrame, t: Float, out: LineFrame, collapseBars: Boolean = false) {
    out.count = 0
    out.sweep = mix(a.sweep, b.sweep, t)
    val count = maxOf(a.count, b.count)
    for (i in 0 until count) {
        val first = a.lines[i % a.count]
        val last = b.lines[i % b.count]
        val path = out.add(
            alpha = mix(if (i < a.count) first.alpha else 0f, if (i < b.count) last.alpha else 0f, t),
            width = mix(first.width, last.width, t),
            start = mix(first.startDot, last.startDot, t),
            end = mix(first.endDot, last.endDot, t)
        )
        if (collapseBars && i > 0 && first.straight) {
            // Rungs meet the beam at their own x instead of fanning out into diagonals.
            val x = first.xy[0]
            path.segment(x, first.xy[1] * (1f - t), x, first.xy.last() * (1f - t))
            continue
        }
        path.straight = first.straight && last.straight
        for (j in path.xy.indices) path.xy[j] = mix(first.xy[j], last.xy[j], t)
    }
}
