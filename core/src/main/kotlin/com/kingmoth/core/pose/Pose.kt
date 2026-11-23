package com.kingmoth.core.pose

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

/** One pose landmark. Image landmarks are normalized to 0..1, world landmarks are in meters with y pointing down. */
public data class Landmark(
    val x: Double,
    val y: Double,
    val z: Double,
    val visibility: Double,
)

/** One detected person: 33 image landmarks for screen placement and 33 world landmarks for geometry. */
public data class Pose(
    val image: List<Landmark>,
    val world: List<Landmark>,
) {
    init {
        require(image.size == LANDMARK_COUNT && world.size == LANDMARK_COUNT) {
            "a pose has $LANDMARK_COUNT image and world landmarks"
        }
    }

    /** The area of the shoulder and hip bounding box in image space, used to pick the closest person. */
    public val torsoArea: Double
        get() {
            val box = torsoBox()
            return (box.maxX - box.minX) * (box.maxY - box.minY)
        }

    /** The shoulder and hip bounding box in image space. */
    public fun torsoBox(): Box {
        val points = TORSO.map { image[it] }
        return Box(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }

    public companion object {
        /** MediaPipe Pose Landmarker reports 33 landmarks. */
        public const val LANDMARK_COUNT: Int = 33

        /** Left shoulder, right shoulder, left hip, right hip. */
        public val TORSO: List<Int> = listOf(11, 12, 23, 24)
    }
}

/** An axis-aligned box in normalized image coordinates. */
public data class Box(
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double,
)

/** One processed camera frame: zero or more detected poses and a monotonic timestamp. */
public data class PoseFrame(
    val timestampMs: Long,
    val poses: List<Pose>,
)

/** Geometry on world landmarks. Results are in degrees or unitless ratios. */
public object PoseGeometry {
    private const val DEGREES_PER_RADIAN = 180.0 / Math.PI
    private const val RIGHT_ANGLE = 90.0

    /** The angle at [b] between the segments to [a] and [c], from 0 to 180 degrees. */
    public fun angle(
        a: Landmark,
        b: Landmark,
        c: Landmark,
    ): Double {
        val ux = a.x - b.x
        val uy = a.y - b.y
        val uz = a.z - b.z
        val vx = c.x - b.x
        val vy = c.y - b.y
        val vz = c.z - b.z
        val lengths = sqrt(ux * ux + uy * uy + uz * uz) * sqrt(vx * vx + vy * vy + vz * vz)
        if (lengths == 0.0) return 0.0
        val cosine = ((ux * vx + uy * vy + uz * vz) / lengths).coerceIn(-1.0, 1.0)
        return acos(cosine) * DEGREES_PER_RADIAN
    }

    /** The angle between the segment from [from] to [to] and the vertical axis, from 0 to 90 degrees. */
    public fun angleToVertical(
        from: Landmark,
        to: Landmark,
    ): Double {
        val dx = to.x - from.x
        val dz = to.z - from.z
        val horizontal = sqrt(dx * dx + dz * dz)
        val vertical = abs(to.y - from.y)
        val degenerate = horizontal == 0.0 && vertical == 0.0
        return if (degenerate) RIGHT_ANGLE else atan2(horizontal, vertical) * DEGREES_PER_RADIAN
    }

    /** The distance between two landmarks. */
    public fun distance(
        a: Landmark,
        b: Landmark,
    ): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
