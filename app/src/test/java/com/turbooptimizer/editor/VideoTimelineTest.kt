package com.turbooptimizer.editor

import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.MediaSource
import com.turbooptimizer.editor.model.VideoProject
import com.turbooptimizer.editor.timeline.EditCommand
import com.turbooptimizer.editor.timeline.TimelinePosition
import com.turbooptimizer.editor.timeline.VideoTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class VideoTimelineTest {

    private val source = MediaSource("content://v/1", "a.mp4", 10_000, 1920, 1080, hasAudio = true)
    private var counter = 0
    private val ids: () -> String = { "id${++counter}" }

    private fun clip(id: String, inMs: Long, outMs: Long, volume: Float = 1f) =
        Clip(id, source, inMs, outMs, volume)

    private fun project(vararg clips: Clip) = VideoProject(clips = clips.toList())

    @Test
    fun locate_findsClipAndOffsetAcrossBoundaries() {
        val clips = listOf(clip("a", 0, 1_000), clip("b", 0, 2_000))
        assertEquals(TimelinePosition(0, 0), VideoTimeline.locate(clips, 0))
        assertEquals(TimelinePosition(0, 999), VideoTimeline.locate(clips, 999))
        assertEquals(TimelinePosition(1, 0), VideoTimeline.locate(clips, 1_000))
        assertNull(VideoTimeline.locate(clips, 3_000))
    }

    @Test
    fun split_createsTwoAdjacentClipsWithNewId() {
        val p = project(clip("a", 0, 5_000))
        val result = VideoTimeline.applyCommand(p, EditCommand.Split(0, 2_000), ids)
        assertEquals(2, result.clips.size)
        assertEquals(0L, result.clips[0].inMs)
        assertEquals(2_000L, result.clips[0].outMs)
        assertEquals(2_000L, result.clips[1].inMs)
        assertEquals(5_000L, result.clips[1].outMs)
        assertEquals("id1", result.clips[1].id)
        assertEquals(5_000L, result.durationMs)
    }

    @Test
    fun split_nearEdgeIsIgnored() {
        val p = project(clip("a", 0, 5_000))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.Split(0, 50), ids))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.Split(0, 4_990), ids))
    }

    @Test
    fun trim_clampsToSourceAndRejectsTooShort() {
        val p = project(clip("a", 1_000, 2_000))
        val wide = VideoTimeline.applyCommand(p, EditCommand.Trim(0, -500, 99_999), ids)
        assertEquals(0L, wide.clips[0].inMs)
        assertEquals(10_000L, wide.clips[0].outMs)

        val tooShort = VideoTimeline.applyCommand(p, EditCommand.Trim(0, 1_000, 1_050), ids)
        assertSame(p, tooShort)
    }

    @Test
    fun move_reordersAndIgnoresInvalidIndices() {
        val p = project(clip("a", 0, 1_000), clip("b", 0, 1_000), clip("c", 0, 1_000))
        val moved = VideoTimeline.applyCommand(p, EditCommand.Move(0, 2), ids)
        assertEquals(listOf("b", "c", "a"), moved.clips.map { it.id })
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.Move(0, 5), ids))
    }

    @Test
    fun remove_andDuplicate() {
        val p = project(clip("a", 0, 1_000), clip("b", 0, 2_000))
        assertEquals(listOf("b"), VideoTimeline.applyCommand(p, EditCommand.Remove(0), ids).clips.map { it.id })
        val dup = VideoTimeline.applyCommand(p, EditCommand.Duplicate(1), ids)
        assertEquals(3, dup.clips.size)
        assertEquals(dup.clips[1].source, dup.clips[2].source)
        assertEquals(2_000L, dup.clips[2].durationMs)
    }

    @Test
    fun setVolume_isClampedToMax() {
        val p = project(clip("a", 0, 1_000))
        val loud = VideoTimeline.applyCommand(p, EditCommand.SetVolume(0, 9f), ids)
        assertEquals(VideoTimeline.MAX_VOLUME, loud.clips[0].volume)
        val mute = VideoTimeline.applyCommand(p, EditCommand.SetVolume(0, -1f), ids)
        assertEquals(0f, mute.clips[0].volume)
    }

    @Test
    fun append_addsFullSourceAtEnd() {
        val p = project(clip("a", 0, 1_000))
        val result = VideoTimeline.applyCommand(p, EditCommand.Append(source), ids)
        assertEquals(0L, result.clips[1].inMs)
        assertEquals(10_000L, result.clips[1].outMs)
        assertEquals(11_000L, result.durationMs)
    }
}
