package com.kpoplibrary.ui.home.animation

import com.kpoplibrary.ui.home.animation.LineForm.*
import kotlin.math.PI
import kotlin.random.Random

internal enum class LineForm {
    RIBBON, SINE, HELIX, DOUBLE_HELIX, THREAD, FAN,
    ORBIT, INFINITY, MOBIUS, SPIROGRAPH, LISSAJOUS, TORUS,
    CONSTELLATION, STARBURST, SHOOTING_STAR, GALAXY, SPARKLE,
    FLOWER, BUTTERFLY, RIPPLE, BLOOM,
    DOUBLE_HEART, HEARTBEAT, SOUND_WAVE, HEART_ORBIT, TWINKLE
}

internal enum class LinePalette(first: Long, mid: Long, last: Long) {
    PINK_BLUE(0xFF9FC8, 0xC4B5FF, 0x89DFFF),
    LAVENDER(0xD8B4FE, 0xA78BFA, 0x93C5FD),
    PEACH(0xFF9FAF, 0xFFBE98, 0xFFE0B2),
    AURORA(0x67E8DA, 0x82C8FF, 0xB8A5FF),
    STARLIGHT(0xFFFFFF, 0xD4DEFF, 0xA5B4FC),
    ROSE(0xFFB3D9, 0xFF82AE, 0xE6ABFF),
    MONOCHROME(0xFFFFFF, 0xC8C8C8, 0x929292);

    val colors = intArrayOf(first.toInt(), mid.toInt(), last.toInt()).apply {
        for (i in indices) this[i] = this[i] or 0xFF000000.toInt()
    }
}

internal data class LineScene(
    val form: LineForm,
    val strands: Int,
    val petals: Int,
    val phase: Float,
    val speed: Float,
    val amplitude: Float,
    val tilt: Float,
    val holdMs: Int,
    val morphMs: Int
) {
    val durationMs = holdMs + morphMs
}

/** Pick a complete score once per visit. The clock never samples random values. */
internal class LineProgram(val scenes: List<LineScene>, val palette: LinePalette) {
    val durationMs = scenes.sumOf { it.durationMs }
    val firstForm get() = scenes.first().form

    companion object {
        private val phrases = listOf(
            listOf(STARBURST, FAN, RIBBON, HELIX, ORBIT),
            listOf(CONSTELLATION, SHOOTING_STAR, TWINKLE, SPARKLE),
            listOf(SINE, DOUBLE_HELIX, SOUND_WAVE, THREAD),
            listOf(TORUS, MOBIUS, GALAXY, SPIROGRAPH, LISSAJOUS),
            listOf(RIPPLE, BLOOM, FLOWER, BUTTERFLY),
            listOf(HEARTBEAT, DOUBLE_HEART, HEART_ORBIT, INFINITY)
        )

        fun create(random: Random = Random.Default, previous: String? = null): LineProgram {
            val forms = phrases.shuffled(random).flatMap { if (random.nextBoolean()) it else it.reversed() }
            var start = random.nextInt(forms.size)
            if (forms[start].name == previous) start = (start + 1) % forms.size
            val scenes = List(forms.size) { i ->
                LineScene(
                    form = forms[(start + i) % forms.size],
                    strands = random.nextInt(5, 8),
                    petals = random.nextInt(5, 8),
                    phase = random.nextFloat() * (2 * PI).toFloat(),
                    speed = (.84f + random.nextFloat() * .48f) * if (random.nextBoolean()) 1f else -1f,
                    amplitude = .86f + random.nextFloat() * .14f,
                    tilt = random.nextFloat() * .54f - .27f,
                    holdMs = random.nextInt(2800, 4651),
                    morphMs = random.nextInt(1150, 1801)
                )
            }
            return LineProgram(scenes, LinePalette.entries.random(random))
        }
    }
}
