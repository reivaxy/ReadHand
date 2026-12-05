package fr.reivaxy.readhand

import kotlin.math.sqrt

/** Metric 3D landmarks make the count independent of hand rotation and camera mirroring. */
data class HandPoint(val x: Float, val y: Float, val z: Float)

object FingerCounter {
    fun count(points: List<HandPoint>): Int {
        require(points.size == 21) { "A hand must have 21 landmarks" }
        val wrist = points[0]
        val palmWidth = distance(points[5], points[17])
        // The thumb naturally bends at the MCP even when raised. Check its distal
        // reach and separation from the palm instead of requiring a straight CMC.
        val thumbLength = distance(points[2], points[3]) + distance(points[3], points[4])
        val thumb = thumbLength > 1e-6 &&
            distance(points[2], points[4]) / thumbLength > 0.8 &&
            distance(points[4], points[5]) > palmWidth * 0.35 &&
            distance(points[4], points[9]) > distance(points[2], points[9]) * 1.05 &&
            distance(points[4], points[9]) > distance(points[3], points[9]) * 1.05
        val fingers = listOf(5, 9, 13, 17).count { base ->
            val mcp = points[base]
            val pip = points[base + 1]
            val dip = points[base + 2]
            val tip = points[base + 3]
            val length = distance(mcp, pip) + distance(pip, dip) + distance(dip, tip)
            // Reach / bone length tolerates naturally curved fingers and noisy
            // inferred depth. A folded finger has a short reach, even if one joint
            // happens to look straight. The projection also rejects bent-back tips.
            length > 1e-6 && distance(mcp, tip) / length > 0.72 &&
                projection(mcp, pip, tip) > 1.25 &&
                distance(wrist, tip) > distance(wrist, pip) * 1.03
        }
        return fingers + if (thumb) 1 else 0
    }

    private fun distance(a: HandPoint, b: HandPoint): Double = sqrt(
        ((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) +
            (a.z - b.z) * (a.z - b.z)).toDouble()
    )

    private fun projection(base: HandPoint, joint: HandPoint, tip: HandPoint): Double {
        val length = distance(base, joint)
        if (length < 1e-6) return 0.0
        val dot = (joint.x - base.x) * (tip.x - base.x) +
            (joint.y - base.y) * (tip.y - base.y) +
            (joint.z - base.z) * (tip.z - base.z)
        return dot / (length * length)
    }
}

/** A short rolling median rejects outliers without needing identical consecutive frames. */
class StableFingerCount {
    var value: Int? = null
        private set
    private val samples = ArrayDeque<Pair<Long, Int>>()
    private var missingSince: Long? = null

    fun update(count: Int?, timestampMs: Long): Int? {
        if (count == null) {
            val since = missingSince ?: timestampMs.also { missingSince = it }
            if (timestampMs - since >= 250L) {
                value = null
                samples.clear()
            }
            return value
        }
        missingSince = null
        while (samples.isNotEmpty() && timestampMs - samples.first().first > 180L) {
            samples.removeFirst()
        }
        samples.addLast(timestampMs to count)
        while (samples.size > 5) samples.removeFirst()
        val sorted = samples.map { it.second }.sorted()
        value = sorted[(sorted.size - 1) / 2]
        return value
    }
}