package com.kpoplibrary.ui.home.animation

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineGeometryTest {
    @Test
    fun scoresHaveBoundedParametersAndVaryBetweenVisits() {
        val palettes = mutableSetOf<LinePalette>()
        val openings = mutableSetOf<LineForm>()
        repeat(150) { seed ->
            val program = LineProgram.create(Random(seed))
            assertEquals(LineForm.entries.toSet(), program.scenes.map { it.form }.toSet())
            assertEquals(LineForm.entries.size, program.scenes.size)
            assertEquals(program.scenes, LineProgram.create(Random(seed)).scenes)
            val other = LineProgram.create(Random(seed), program.firstForm.name)
            assertNotEquals(program.firstForm, other.firstForm)
            assertTrue(program.palette.colors.all { it ushr 24 == 255 })
            openings += program.firstForm
            palettes += program.palette
            for (scene in program.scenes) {
                assertTrue(scene.strands in 5..7 && scene.petals in 5..7)
                assertTrue(scene.phase in 0f..TAU && scene.tilt in -0.27f..0.27f)
                assertTrue(abs(scene.speed) in .83f..1.33f && scene.amplitude in .85f..1f)
                assertTrue(scene.holdMs in 1500..5000 && scene.morphMs in 800..2000)
            }
        }
        assertTrue(openings.size >= 20)
        assertEquals(LinePalette.entries.toSet(), palettes)
    }

    @Test
    fun allShapesEvolveAndStayInBoundsIncludingIncomingAndTransitionFrames() {
        val geometry = LineGeometry()
        val frame = LineFrame()
        repeat(12) { seed ->
            val program = LineProgram.create(Random(seed))
            var start = 0L
            for (scene in program.scenes) {
                fun signature(time: Int): Int {
                    frame.sample(scene, time)
                    return (0 until frame.count).fold(1) { code, i -> code * 31 + frame.lines[i].xy.contentHashCode() }
                }
                assertNotEquals(scene.form.name, signature(0), signature(840))
                for (ms in -1800..scene.durationMs step 173) {
                    frame.sample(scene, ms)
                    checkBounds(frame, scene.form)
                }
                for (elapsed in 0..scene.morphMs step 97) {
                    checkBounds(geometry.frame(program, start + scene.holdMs + elapsed), scene.form)
                }
                start += scene.durationMs
            }
        }
    }

    private fun checkBounds(frame: LineFrame, form: LineForm) {
        assertTrue(frame.count in 1..MAX_LINES)
        var visible = false
        for (k in 0 until frame.count) {
            val line = frame.lines[k]
            visible = visible || line.alpha > .4f
            assertTrue(line.alpha in 0f..1f && line.width in .8f..1.4f)
            assertTrue(line.startDot in 0f..2.5f && line.endDot in 0f..2.5f)
            for (i in 0..SEGMENTS) {
                val x = line.xy[2 * i]
                val y = line.xy[2 * i + 1]
                check(abs(x) <= 2f && abs(y) <= 1f) { "$form ($x, $y)" }
            }
        }
        assertTrue(form.name, visible)
    }

    @Test
    fun neighboringMillisecondsMeetAtEachJoinFoldAndLoopWithoutAPop() {
        val before = LineGeometry()
        val after = LineGeometry()
        val modes = mutableSetOf<Transition>()
        repeat(10) { seed ->
            val program = LineProgram.create(Random(seed))
            var start = 0L
            for ((index, scene) in program.scenes.withIndex()) {
                val next = program.scenes[(index + 1) % program.scenes.size]
                modes += transition(scene.form, next.form)
                val hold = start + scene.holdMs
                val end = start + scene.durationMs
                for (time in listOf(hold, hold + scene.morphMs / 2, end)) {
                    val a = before.frame(program, time - 1)
                    val b = after.frame(program, time + 1)
                    for (k in 0 until maxOf(a.count, b.count)) {
                        val first = a.lines[k]
                        val last = b.lines[k]
                        val firstAlpha = if (k < a.count) first.alpha else 0f
                        val lastAlpha = if (k < b.count) last.alpha else 0f
                        assertEquals(firstAlpha, lastAlpha, .005f)
                        if (maxOf(firstAlpha, lastAlpha) < .005f) continue
                        assertEquals(first.startDot, last.startDot, .01f)
                        assertEquals(first.endDot, last.endDot, .01f)
                        for (i in first.xy.indices) {
                            check(abs(first.xy[i] - last.xy[i]) < .03f) { "${scene.form} → ${next.form} at $time" }
                        }
                    }
                }
                start = end
            }
            assertEquals(program.durationMs.toLong(), start)
            assertTrue(before.frame(program, 0).lines[0].xy.contentEquals(after.frame(program, start).lines[0].xy))
        }
        assertEquals(Transition.entries.toSet(), modes)
    }
}
