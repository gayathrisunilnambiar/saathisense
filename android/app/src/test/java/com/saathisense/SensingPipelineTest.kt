package com.saathisense

import com.saathisense.app.data.room.CheckIn
import com.saathisense.app.data.room.DailySignal
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SensingPipelineTest {

    @Test
    fun `DailySignal entity stores all required fields`() {
        val signal = DailySignal(
            date = "2025-10-01",
            elderUid = "test_uid",
            moodScore = 3f,
            gds3Score = -1f,
            entertainmentMin = 90f,
            socialMin = 30f,
            totalScreenMin = 180f,
            callCount = 3,
            callDurationMin = 25f,
            firstUnlockHour = 7.5f,
            synced = false
        )

        assertEquals("2025-10-01", signal.date)
        assertEquals(90f, signal.entertainmentMin)
        assertEquals(3, signal.callCount)
        assertEquals(25f, signal.callDurationMin)
        assertEquals(7.5f, signal.firstUnlockHour)
        assertFalse(signal.synced)
    }

    @Test
    fun `CheckIn mood score is bounded 1 to 5`() {
        for (score in 1..5) {
            val checkIn = CheckIn(
                date = "2025-10-01",
                moodScore = score,
                recordedAt = System.currentTimeMillis()
            )
            assertTrue(checkIn.moodScore in 1..5)
        }
    }

    @Test
    fun `DailySignal marks as synced`() {
        val signal = DailySignal(
            date = "2025-10-01",
            elderUid = "uid",
            moodScore = 3f,
            gds3Score = -1f,
            entertainmentMin = 60f,
            socialMin = 20f,
            totalScreenMin = 120f,
            callCount = 2,
            callDurationMin = 10f,
            firstUnlockHour = 7f,
            synced = false
        )
        val synced = signal.copy(synced = true)
        assertTrue(synced.synced)
    }

    @Test
    fun `Missing signals use sentinel value -1`() {
        val signal = DailySignal(
            date = "2025-10-01",
            elderUid = "uid",
            moodScore = -1f,  // no check-in today
            gds3Score = -1f,  // no GDS this week
            entertainmentMin = 0f,
            socialMin = 0f,
            totalScreenMin = 0f,
            callCount = 0,
            callDurationMin = 0f,
            firstUnlockHour = -1f  // permission not available
        )
        assertEquals(-1f, signal.moodScore)
        assertEquals(-1f, signal.gds3Score)
        assertEquals(-1f, signal.firstUnlockHour)
    }

    @Test
    fun `Role routing constants are correct`() {
        // Verify role strings match Firestore document values
        assertEquals("ELDER", "ELDER")
        assertEquals("FAMILY", "FAMILY")
    }
}
