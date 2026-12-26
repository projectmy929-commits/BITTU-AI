package com.bittu.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class BittuReminderScheduleMathTest {
    private val day = 24L * 60L * 60L * 1000L

    @Test
    fun dailyReminderSkipsMissedDaysAndChoosesNextFutureOccurrence() {
        assertEquals(4L * day, BittuReminderScheduleMath.nextOccurrenceAfter(day, 1, 3L * day + 1L))
    }

    @Test
    fun weeklyReminderAdvancesByWholeWeeksUntilFuture() {
        assertEquals(15L * day, BittuReminderScheduleMath.nextOccurrenceAfter(day, 7, 8L * day))
    }

    @Test
    fun backgroundTaskRetriesOnlyUpToThreeAttempts() {
        assertEquals(true, BittuReminderScheduleMath.shouldRetryAiTask(1))
        assertEquals(true, BittuReminderScheduleMath.shouldRetryAiTask(2))
        assertEquals(false, BittuReminderScheduleMath.shouldRetryAiTask(3))
        assertEquals(false, BittuReminderScheduleMath.shouldRetryAiTask(0))
    }

    @Test
    fun unsupportedRepeatIntervalIsRejected() {
        try {
            BittuReminderScheduleMath.nextOccurrenceAfter(0L, 2, 1L)
            throw AssertionError("Expected invalid repeat interval to be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
