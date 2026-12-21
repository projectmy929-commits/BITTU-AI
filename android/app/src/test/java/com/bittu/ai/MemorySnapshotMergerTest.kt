package com.bittu.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemorySnapshotMergerTest {

    @Test
    fun emptyCloudSnapshotDoesNotDeleteLocalMemory() {
        val result = MemorySnapshotMerger.merge(
            localNotes = listOf("College starts at 9", "Prefer Hindi replies"),
            cloudContent = ""
        )

        assertEquals(
            listOf("College starts at 9", "Prefer Hindi replies"),
            result
        )
    }

    @Test
    fun mergesCloudNotesAndDeduplicatesWithoutCaseSensitivity() {
        val result = MemorySnapshotMerger.merge(
            localNotes = listOf("Remember my timetable"),
            cloudContent = "remember my TIMETABLE\nUse simple Hindi"
        )

        assertEquals(
            listOf("Remember my timetable", "Use simple Hindi"),
            result
        )
    }

    @Test
    fun keepsMostRecentEightyNotes() {
        val local = (1..75).map { "Local $it" }
        val cloud = (76..85).joinToString("\n") { "Cloud $it" }

        val result = MemorySnapshotMerger.merge(local, cloud)

        assertEquals(80, result.size)
        assertEquals("Local 6", result.first())
        assertEquals("Cloud 85", result.last())
    }

    @Test
    fun trimsAndLimitsEachNote() {
        val result = MemorySnapshotMerger.merge(
            localNotes = listOf("   " + "x".repeat(300) + "   "),
            cloudContent = "\n  Second note  \n"
        )

        assertEquals(2, result.size)
        assertEquals(240, result.first().length)
        assertEquals("Second note", result.last())
        assertTrue(result.none { it.isBlank() })
    }
}
