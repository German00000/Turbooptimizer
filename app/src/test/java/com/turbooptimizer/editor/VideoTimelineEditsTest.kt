package com.turbooptimizer.editor

import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.MediaSource
import com.turbooptimizer.editor.model.VideoProject
import com.turbooptimizer.editor.timeline.EditCommand
import com.turbooptimizer.editor.timeline.VideoTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class VideoTimelineEditsTest {

    private val source = MediaSource("content://v/1", "a.mp4", 10_000, 1920, 1080, hasAudio = true)
    private var counter = 0
    private val ids: () -> String = { "id${++counter}" }

    private fun clip(id: String, inMs: Long, outMs: Long) = Clip(id, source, inMs, outMs)
    private fun project(vararg clips: Clip) = VideoProject(clips = clips.toList())

    @Test
    fun cutRange_inTheMiddle_leavesTwoPieces() {
        val p = project(clip("a", 0, 10_000))
        val r = VideoTimeline.applyCommand(p, EditCommand.CutRange(0, 2_000, 5_000), ids)
        assertEquals(2, r.clips.size)
        assertEquals(0L to 2_000L, r.clips[0].inMs to r.clips[0].outMs)
        assertEquals(5_000L to 10_000L, r.clips[1].inMs to r.clips[1].outMs)
        assertEquals(7_000L, r.durationMs)
    }

    @Test
    fun cutRange_respectsSourceOffsetOfClip() {
        val p = project(clip("a", 1_000, 4_000))
        val r = VideoTimeline.applyCommand(p, EditCommand.CutRange(0, 500, 1_000), ids)
        assertEquals(1_000L to 1_500L, r.clips[0].inMs to r.clips[0].outMs)
        assertEquals(2_000L to 4_000L, r.clips[1].inMs to r.clips[1].outMs)
    }

    @Test
    fun cutRange_atStart_keepsOnlyTail() {
        val p = project(clip("a", 0, 10_000))
        val r = VideoTimeline.applyCommand(p, EditCommand.CutRange(0, 0, 3_000), ids)
        assertEquals(1, r.clips.size)
        assertEquals(3_000L, r.clips[0].inMs)
    }

    @Test
    fun cutRange_coveringWholeClip_removesIt() {
        val p = project(clip("a", 0, 1_000), clip("b", 0, 2_000))
        val r = VideoTimeline.applyCommand(p, EditCommand.CutRange(0, 0, 1_000), ids)
        assertEquals(listOf("b"), r.clips.map { it.id })
    }

    @Test
    fun cutRange_tooShortOrInvalidIndex_isIgnored() {
        val p = project(clip("a", 0, 10_000))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.CutRange(0, 1_000, 1_050), ids))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.CutRange(3, 0, 5_000), ids))
    }

    @Test
    fun splitEvenly_makesContiguousEqualParts() {
        val p = project(clip("a", 0, 9_000), clip("z", 0, 1_000))
        val r = VideoTimeline.applyCommand(p, EditCommand.SplitEvenly(0, 3), ids)
        assertEquals(4, r.clips.size)
        val parts = r.clips.take(3)
        assertEquals(listOf(0L, 3_000L, 6_000L), parts.map { it.inMs })
        assertEquals(listOf(3_000L, 6_000L, 9_000L), parts.map { it.outMs })
        assertEquals("z", r.clips[3].id)
        assertEquals(10_000L, r.durationMs)
    }

    @Test
    fun splitEvenly_rejectsTooFewOrTooManyTinyParts() {
        val p = project(clip("a", 0, 1_000))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.SplitEvenly(0, 1), ids))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.SplitEvenly(0, 20), ids))
    }

    @Test
    fun appendAll_addsSourcesInOrder() {
        val other = source.copy(uri = "content://v/2", durationMs = 4_000)
        val r = VideoTimeline.applyCommand(VideoProject(), EditCommand.AppendAll(listOf(source, other)), ids)
        assertEquals(listOf(10_000L, 4_000L), r.clips.map { it.durationMs })
        assertEquals(14_000L, r.durationMs)
    }
}
