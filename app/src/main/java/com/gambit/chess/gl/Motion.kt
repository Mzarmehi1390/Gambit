package com.gambit.chess.gl

import kotlin.math.PI
import kotlin.math.sin

/**
 * The curve a moving piece follows: it leaves the square it came from, rises, crosses the
 * board and comes down on the square it lands on. Pure maths, so the path can be tested
 * without a GPU.
 */
object Motion {

    /** How high a piece rises at the top of an animated move, in board units. */
    const val LIFT = 0.55f

    /** How high a dragged piece floats above the board under the finger. */
    const val DRAG_LIFT = 0.42f

    /** How much of its size a captured piece loses while it leaves. */
    const val CAPTURE_DROP = 0.45f

    /** How far a travelling piece leans into its direction of travel, in degrees. */
    const val TRAVEL_TILT = 8f

    /** How high a selected piece rises above its square. */
    const val SELECT_LIFT = 0.06f

    /** The scale of a selected piece while it is raised. */
    const val SELECT_SCALE = 1.03f

    /** Smooth start and stop: 0 at the start, 1 at the end, never outside. */
    fun ease(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** The height of the arc at [t]: zero at both ends, [LIFT] half way. */
    fun lift(t: Float): Float = (LIFT * sin(PI * t.coerceIn(0f, 1f))).toFloat()

    /** The lean of a moving piece at [t]: upright at take-off and landing, most mid-flight. */
    fun travelTilt(t: Float): Float = (TRAVEL_TILT * sin(PI * t.coerceIn(0f, 1f))).toFloat()

    /**
     * The squash of a piece settling after it lands: zero when it touches down, a small
     * compression just after, and back to rest at the end.
     */
    fun settleSquash(s: Float): Float {
        val x = s.coerceIn(0f, 1f)
        return (1f - x) * sin(PI * x).toFloat()
    }

    /** The point on the arc at [t]: x, y, z, where y is the height above the board. */
    fun position(fromX: Float, fromZ: Float, toX: Float, toZ: Float, t: Float): FloatArray {
        val e = ease(t)
        return floatArrayOf(
            fromX + (toX - fromX) * e,
            lift(t),
            fromZ + (toZ - fromZ) * e
        )
    }

    /** The scale of a captured piece as it leaves: 1 when it is still whole. */
    fun captureScale(fade: Float): Float = 1f - CAPTURE_DROP * fade.coerceIn(0f, 1f)
}
