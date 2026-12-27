package com.kpoplibrary.ui.home.animation

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineGeometryTest {
    // The same viewport with a tall or short drawing area, including the scroll allowance.
    private val normalSpan = 3.62f
    private val wideSpan = 6.95f
    private val spanning = setOf(
        LineForm.FAN, LineForm.RIBBON, LineForm.HELIX, LineForm.DOUBLE_HELIX,
        LineForm.SINE, LineForm.THREAD, LineForm.HEARTBEAT
    )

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
        val frame = LineFrame()
        repeat(12) { seed ->
            val halfSpan = if (seed % 2 == 0) normalSpan else wideSpan
            val geometry = LineGeometry(halfSpan)
            val program = LineProgram.create(Random(seed))
            var start = 0L
            for ((index, scene) in program.scenes.withIndex()) {
                fun signature(time: Int): Int {
                    frame.sample(scene, time, halfSpan)
                    return (0 until frame.count).fold(1) { code, i -> code * 31 + frame.lines[i].xy.contentHashCode() }
                }
                assertNotEquals(scene.form.name, signature(0), signature(840))
                // Even an overhanging helix fits inside 1.4 spans. Keep the tighter
                // original bounds for compact forms and transitions between them.
                val limit = if (scene.form in spanning) halfSpan * 1.4f else 2f
                for (ms in -1800..scene.durationMs step 173) {
                    frame.sample(scene, ms, halfSpan)
                    checkBounds(frame, scene.form, limit)
                }
                val next = program.scenes[(index + 1) % program.scenes.size]
                val transitionLimit = if (next.form in spanning) halfSpan * 1.4f else limit
                for (elapsed in 0..scene.morphMs step 97) {
                    val transition = geometry.frame(program, start + scene.holdMs + elapsed)
                    checkBounds(transition, scene.form, transitionLimit)
                }
                start += scene.durationMs
            }
        }
    }

    private fun checkBounds(frame: LineFrame, form: LineForm, limit: Float) {
        assertTrue(frame.count in 1..MAX_LINES)
        assertTrue(frame.sweep in 0f..1f)
        var visible = false
        for (k in 0 until frame.count) {
            val line = frame.lines[k]
            visible = visible || line.alpha > .4f
            assertTrue(line.alpha in 0f..1f && line.width in .8f..1.4f)
            assertTrue(line.startDot in 0f..2.5f && line.endDot in 0f..2.5f)
            for (i in 0..SEGMENTS) {
                val x = line.xy[2 * i]
                val y = line.xy[2 * i + 1]
                check(abs(x) <= limit && abs(y) <= 1f) { "$form ($x, $y)" }
            }
        }
        assertTrue(form.name, visible)
    }

    @Test
    fun onlyOpenStrandsReachTheBezelAndClosedMotifsKeepTheirSize() {
        val normal = LineFrame()
        val wide = LineFrame()
        repeat(8) { seed ->
            for (scene in LineProgram.create(Random(seed)).scenes) {
                for (ms in 0..scene.holdMs step 197) {
                    normal.sample(scene, ms, normalSpan)
                    wide.sample(scene, ms, wideSpan)
                    val heartbeat = scene.form == LineForm.HEARTBEAT
                    if (heartbeat && ms > scene.holdMs * .29f && ms < scene.holdMs * .79f) continue
                    if (scene.form !in spanning || heartbeat && ms >= scene.holdMs * .79f) {
                        for (k in 0 until normal.count) {
                            assertArrayEquals(scene.form.name, normal.lines[k].xy, wide.lines[k].xy, .00001f)
                        }
                    } else {
                        // The layer can shrink to 85% during a scroll. Cross both edges even then.
                        fun checkEnds(frame: LineFrame, span: Float) {
                            val strands = if (scene.form == LineForm.DOUBLE_HELIX) 2 else frame.count
                            for (k in 0 until strands) {
                                val xy = frame.lines[k].xy
                                assertTrue("${scene.form} at $ms ms", xy[0] < -span * .85f && xy[2 * SEGMENTS] > span * .85f)
                            }
                        }
                        checkEnds(normal, normalSpan)
                        checkEnds(wide, wideSpan)
                    }
                }
            }
        }
    }

    @Test
    fun crossbarsRetractInPlaceInsteadOfStretchingAcrossTheDial() {
        val base = LineProgram.create(Random(13))
        val helix = base.scenes.first { it.form == LineForm.DOUBLE_HELIX }
        val bars = base.scenes.first { it.form == LineForm.SOUND_WAVE }
        val program = LineProgram(listOf(helix, bars), base.palette)
        val geometry = LineGeometry(normalSpan)
        fun checkBars(time: Int, firstBar: Int) {
            val frame = geometry.frame(program, time.toLong())
            assertTrue(frame.count > firstBar)
            for (i in firstBar until frame.count) {
                val line = frame.lines[i]
                assertTrue(line.alpha > 0f)
                assertEquals(line.xy[0], line.xy[2 * SEGMENTS], .0001f)
            }
        }
        checkBars(helix.holdMs + helix.morphMs / 8, 2)
        checkBars(helix.durationMs - helix.morphMs / 4, 1)
    }

    @Test
    fun coilFlattensAcrossTheScreenBeforeContractingAndOpensInReverse() {
        val base = LineProgram.create(Random(8))
        val coil = base.scenes.first { it.form == LineForm.HELIX }
        val orbit = base.scenes.first { it.form == LineForm.ORBIT }
        val program = LineProgram(listOf(coil, orbit), base.palette)
        val geometry = LineGeometry(4f)
        fun checkBeam(time: Int) {
            val frame = geometry.frame(program, time.toLong())
            val line = frame.lines[0]
            assertEquals(1f, frame.sweep, .0001f)
            assertEquals(-4f, line.xy[0], .0001f)
            assertEquals(4f, line.xy[2 * SEGMENTS], .0001f)
            for (i in 0..SEGMENTS) assertEquals(0f, line.xy[2 * i + 1], .0001f)
        }
        checkBeam(coil.holdMs + coil.morphMs / 3)
        checkBeam(coil.holdMs + coil.morphMs / 2)
        checkBeam(program.durationMs - orbit.morphMs / 3)
    }

    @Test
    fun neighboringMillisecondsMeetAtEachJoinFoldAndLoopWithoutAPop() {
        val before = LineGeometry(3.8f)
        val after = LineGeometry(3.8f)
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
                    assertEquals(a.sweep, b.sweep, .005f)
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
