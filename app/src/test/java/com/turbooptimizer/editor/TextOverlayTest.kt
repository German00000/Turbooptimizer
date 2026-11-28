package com.turbooptimizer.editor

import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.MediaSource
import com.turbooptimizer.editor.model.TextFont
import com.turbooptimizer.editor.model.TextOverlay
import com.turbooptimizer.editor.model.VideoProject
import com.turbooptimizer.editor.timeline.EditCommand
import com.turbooptimizer.editor.timeline.VideoTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TextOverlayTest {

    private val source = MediaSource("content://v/1", "a.mp4", 10_000, 1920, 1080, hasAudio = true)
    private val project = VideoProject(clips = listOf(Clip("c1", source, 0, 10_000)))
    private var counter = 0
    private val ids: () -> String = { "t${++counter}" }

    private fun text(id: String, start: Long, end: Long, value: String = "Hola") =
        TextOverlay(id = id, text = value, startMs = start, endMs = end)

    @Test
    fun addText_assignsIdAndKeepsTheProjectClips() {
        val r = VideoTimeline.applyCommand(project, EditCommand.AddText(text("", 1_000, 4_000)), ids)
        assertEquals(1, r.textOverlays.size)
        assertEquals("t1", r.textOverlays[0].id)
        assertEquals(project.clips, r.clips)
    }

    @Test
    fun addText_normalizesOutOfRangeValues() {
        val wild = text("", -500, -100).copy(sizeFraction = 5f, opacity = 3f, centerX = -1f, centerY = 9f)
        val t = VideoTimeline.applyCommand(project, EditCommand.AddText(wild), ids).textOverlays.single()
        assertEquals(0L, t.startMs)
        assertEquals(TextOverlay.MIN_DURATION_MS, t.endMs)
        assertEquals(TextOverlay.MAX_SIZE, t.sizeFraction, 0f)
        assertEquals(1f, t.opacity, 0f)
        assertEquals(0f, t.centerX, 0f)
        assertEquals(1f, t.centerY, 0f)
    }

    @Test
    fun addText_limitsTextLength() {
        val long = "x".repeat(TextOverlay.MAX_TEXT_LENGTH + 50)
        val t = VideoTimeline.applyCommand(project, EditCommand.AddText(text("", 0, 1_000, long)), ids).textOverlays.single()
        assertEquals(TextOverlay.MAX_TEXT_LENGTH, t.text.length)
    }

    @Test
    fun updateText_replacesOnlyTheMatchingOverlay() {
        val p = project.copy(textOverlays = listOf(text("a", 0, 1_000), text("b", 2_000, 3_000)))
        val r = VideoTimeline.applyCommand(p, EditCommand.UpdateText(text("b", 2_000, 5_000, "Nuevo")), ids)
        assertEquals(listOf("a", "b"), r.textOverlays.map { it.id })
        assertEquals(p.textOverlays[0], r.textOverlays[0])
        assertEquals("Nuevo", r.textOverlays[1].text)
        assertEquals(5_000L, r.textOverlays[1].endMs)
    }

    @Test
    fun updateText_withSameValues_returnsSameProjectInstance() {
        val p = project.copy(textOverlays = listOf(text("a", 0, 1_000)))
        val r = VideoTimeline.applyCommand(p, EditCommand.UpdateText(text("a", 0, 1_000)), ids)
        assertSame(p, r)
    }

    @Test
    fun updateText_unknownId_changesNothing() {
        val p = project.copy(textOverlays = listOf(text("a", 0, 1_000)))
        assertSame(p, VideoTimeline.applyCommand(p, EditCommand.UpdateText(text("zzz", 0, 1_000)), ids))
    }

    @Test
    fun removeText_deletesOnlyThatOverlay() {
        val p = project.copy(textOverlays = listOf(text("a", 0, 1_000), text("b", 0, 1_000)))
        val r = VideoTimeline.applyCommand(p, EditCommand.RemoveText("a"), ids)
        assertEquals(listOf("b"), r.textOverlays.map { it.id })
    }

    @Test
    fun clipEdits_doNotTouchTextOverlays() {
        val p = project.copy(textOverlays = listOf(text("a", 4_000, 6_000)))
        val r = VideoTimeline.applyCommand(p, EditCommand.CutRange(0, 0, 1_000), ids)
        assertEquals(p.textOverlays, r.textOverlays)
    }

    @Test
    fun rebasedTo_keepsOverlapAndShiftsToWindowStart() {
        val t = text("a", 1_000, 5_000)
        val inside = t.rebasedTo(2_000, 6_000)!!
        assertEquals(0L, inside.startMs)
        assertEquals(3_000L, inside.endMs)
        val partial = t.rebasedTo(0, 2_000)!!
        assertEquals(1_000L, partial.startMs)
        assertEquals(2_000L, partial.endMs)
        val cutAtStart = t.rebasedTo(3_000, 9_000)!!
        assertEquals(0L, cutAtStart.startMs)
        assertEquals(2_000L, cutAtStart.endMs)
    }

    @Test
    fun rebasedTo_outsideWindow_isNull() {
        assertNull(text("a", 1_000, 2_000).rebasedTo(3_000, 4_000))
        assertNull(text("a", 1_000, 2_000).rebasedTo(2_000, 4_000))
    }

    @Test
    fun isActiveAt_isStartInclusiveEndExclusive() {
        val t = text("a", 1_000, 2_000)
        assertFalse(t.isActiveAt(999))
        assertTrue(t.isActiveAt(1_000))
        assertTrue(t.isActiveAt(1_999))
        assertFalse(t.isActiveAt(2_000))
    }

    @Test
    fun defaults_areWhiteSansWithoutBackground() {
        val t = text("a", 0, 1_000)
        assertEquals(TextFont.SANS, t.font)
        assertEquals(TextOverlay.WHITE, t.colorArgb)
        assertNull(t.backgroundArgb)
        assertEquals(1f, t.opacity, 0f)
    }
}
