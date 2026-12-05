package fr.reivaxy.readhand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FingerCounterTest {
    @Test
    fun countsZeroThroughFive() {
        for (count in 0..5) {
            assertEquals("Raised fingers: $count", count, FingerCounter.count(hand(count)))
        }
    }

    @Test
    fun countsRotatedMirroredAndScaledHands() {
        for (count in 0..5) {
            // Rotate into the X/Z plane, mirror, scale, and translate.
            val transformed = hand(count).map {
                HandPoint(2f - it.y * 3f, -1f - it.z * 3f, 4f - it.x * 3f)
            }
            assertEquals(count, FingerCounter.count(transformed))
        }
    }

    @Test
    fun countsThumbAlone() {
        val points = hand(0).toMutableList()
        val open = hand(5)
        for (index in 1..4) points[index] = open[index]
        assertEquals(1, FingerCounter.count(points))
    }

    @Test
    fun collapsedLandmarksDoNotCountAsExtended() {
        assertEquals(0, FingerCounter.count(List(21) { HandPoint(0f, 0f, 0f) }))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsIncompleteHand() {
        FingerCounter.count(emptyList())
    }

    @Test
    fun stabilizesChangesAndIgnoresSingleFrameNoise() {
        val filter = StableFingerCount()
        assertEquals(2, filter.update(2, 0))
        assertEquals(2, filter.update(2, 30))
        assertEquals(2, filter.update(2, 60))
        assertEquals(2, filter.update(5, 90))
        assertEquals(2, filter.update(2, 120))
        assertEquals(2, filter.update(3, 150))
        assertEquals(3, filter.update(3, 180))
        assertEquals(3, filter.update(3, 210))
    }

    @Test
    fun naturallyCurvedFingersStillCount() {
        val points = hand(5).toMutableList()
        for (base in listOf(5, 9, 13, 17)) {
            val x = points[base].x
            // About 132 degrees at the PIP: raised, but not perfectly straight.
            points[base + 2] = HandPoint(x, 1.42f, 0.24f)
            points[base + 3] = HandPoint(x, 1.62f, 0.48f)
        }
        assertEquals(5, FingerCounter.count(points))
    }

    @Test
    fun thumbWithBentBaseStillCounts() {
        val points = hand(0).toMutableList()
        points[3] = HandPoint(-0.75f, 0.5f, 0f)
        points[4] = HandPoint(-1f, 0.5f, 0f)
        assertEquals(1, FingerCounter.count(points))
    }

    @Test
    fun noisyCountsDoNotKeepDisplayStuckLow() {
        val filter = StableFingerCount()
        filter.update(2, 0)
        // Never five identical frames in a row: most observations are still 5.
        for ((index, count) in listOf(5, 4, 5, 5, 4, 5, 5, 4).withIndex()) {
            filter.update(count, (index + 1) * 30L)
        }
        assertEquals(5, filter.value)
    }

    @Test
    fun oldSamplesExpireAfterPause() {
        val filter = StableFingerCount()
        repeat(5) { filter.update(1, it * 30L) }
        assertEquals(5, filter.update(5, 1000))
    }

    @Test
    fun distinguishesFistFromMissingHand() {
        val filter = StableFingerCount()
        filter.update(0, 0)
        assertEquals(0, filter.update(0, 120))
        assertEquals(0, filter.update(null, 150))
        assertEquals(0, filter.update(null, 399))
        assertNull(filter.update(null, 400))
    }

    private fun hand(count: Int): List<HandPoint> {
        val points = MutableList(21) { HandPoint(0f, 0f, 0f) }
        points[1] = HandPoint(-0.3f, 0.3f, 0f)
        points[2] = HandPoint(-0.5f, 0.5f, 0f)
        if (count == 5) {
            points[3] = HandPoint(-0.7f, 0.7f, 0f)
            points[4] = HandPoint(-0.9f, 0.9f, 0f)
        } else {
            points[3] = HandPoint(-0.2f, 0.55f, 0.15f)
            points[4] = HandPoint(0.1f, 0.5f, 0.2f)
        }
        listOf(5, 9, 13, 17).forEachIndexed { finger, base ->
            val x = -0.3f + finger * 0.2f
            points[base] = HandPoint(x, 0.8f, 0f)
            points[base + 1] = HandPoint(x, 1.2f, 0f)
            if (finger < count) {
                points[base + 2] = HandPoint(x, 1.5f, 0f)
                points[base + 3] = HandPoint(x, 1.8f, 0f)
            } else {
                points[base + 2] = HandPoint(x, 1.05f, 0.25f)
                points[base + 3] = HandPoint(x, 0.8f, 0.2f)
            }
        }
        return points
    }
}