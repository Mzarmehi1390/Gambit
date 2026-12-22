package com.gambit.chess.gl

import com.gambit.chess.game.BISHOP
import com.gambit.chess.game.KING
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK

/**
 * The six Staunton pieces as real volumes. Five of them are surfaces of revolution built
 * from a profile of (radius, height) pairs; the knight is a tube swept along a curved
 * spine. The unit is one board square, the base sits on y = 0 and the piece faces -Z.
 *
 * Every profile starts and ends on the axis, so each shape is closed and never shows its
 * inside from any camera angle.
 */
object Pieces {

    private const val SEGMENTS = 28
    private const val SWEEP_SEGMENTS = 20

    private val WHITE = floatArrayOf(1f, 1f, 1f, 1f)

    private val PAWN_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.30f, 0.00f,
        0.34f, 0.03f,
        0.34f, 0.07f,
        0.29f, 0.10f,
        0.20f, 0.13f,
        0.15f, 0.19f,
        0.13f, 0.26f,
        0.17f, 0.30f,
        0.21f, 0.33f,
        0.20f, 0.38f,
        0.14f, 0.42f,
        0.19f, 0.47f,
        0.23f, 0.53f,
        0.22f, 0.60f,
        0.16f, 0.65f,
        0.07f, 0.67f,
        0.00f, 0.68f
    )

    private val ROOK_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.33f, 0.00f,
        0.37f, 0.03f,
        0.37f, 0.08f,
        0.33f, 0.11f,
        0.27f, 0.14f,
        0.26f, 0.44f,
        0.30f, 0.48f,
        0.34f, 0.52f,
        0.35f, 0.62f,
        0.35f, 0.72f,
        0.30f, 0.74f,
        0.26f, 0.74f,
        0.26f, 0.80f,
        0.00f, 0.80f
    )

    private val BISHOP_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.32f, 0.00f,
        0.36f, 0.03f,
        0.36f, 0.08f,
        0.32f, 0.12f,
        0.21f, 0.16f,
        0.16f, 0.24f,
        0.14f, 0.34f,
        0.18f, 0.39f,
        0.23f, 0.42f,
        0.19f, 0.45f,
        0.15f, 0.50f,
        0.17f, 0.58f,
        0.21f, 0.67f,
        0.19f, 0.76f,
        0.12f, 0.84f,
        0.05f, 0.88f,
        0.07f, 0.94f,
        0.05f, 0.98f,
        0.00f, 1.00f
    )

    private val QUEEN_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.34f, 0.00f,
        0.38f, 0.03f,
        0.38f, 0.09f,
        0.33f, 0.13f,
        0.22f, 0.17f,
        0.17f, 0.26f,
        0.15f, 0.38f,
        0.19f, 0.44f,
        0.25f, 0.47f,
        0.20f, 0.51f,
        0.16f, 0.58f,
        0.18f, 0.68f,
        0.23f, 0.78f,
        0.29f, 0.84f,
        0.27f, 0.90f,
        0.19f, 0.93f,
        0.11f, 0.95f,
        0.13f, 0.99f,
        0.10f, 1.03f,
        0.05f, 1.05f,
        0.00f, 1.06f
    )

    private val KING_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.35f, 0.00f,
        0.39f, 0.03f,
        0.39f, 0.09f,
        0.34f, 0.13f,
        0.23f, 0.17f,
        0.18f, 0.27f,
        0.16f, 0.40f,
        0.20f, 0.46f,
        0.26f, 0.49f,
        0.21f, 0.53f,
        0.17f, 0.60f,
        0.19f, 0.70f,
        0.24f, 0.80f,
        0.30f, 0.86f,
        0.28f, 0.92f,
        0.20f, 0.95f,
        0.10f, 0.97f,
        0.09f, 1.02f,
        0.07f, 1.06f,
        0.00f, 1.08f
    )

    private val KNIGHT_BASE = floatArrayOf(
        0.00f, 0.00f,
        0.33f, 0.00f,
        0.37f, 0.03f,
        0.37f, 0.08f,
        0.33f, 0.11f,
        0.27f, 0.14f,
        0.25f, 0.18f,
        0.23f, 0.21f
    )

    /** The spine of the knight's neck and head: (z, height) from the base to the muzzle. */
    private val KNIGHT_SPINE = floatArrayOf(
        0.00f, 0.14f,
        0.00f, 0.34f,
        -0.02f, 0.50f,
        -0.09f, 0.62f,
        -0.19f, 0.70f,
        -0.29f, 0.72f,
        -0.36f, 0.67f,
        -0.39f, 0.61f
    )

    private val KNIGHT_RADII = floatArrayOf(0.17f, 0.16f, 0.15f, 0.14f, 0.12f, 0.10f, 0.07f, 0.035f)

    fun build(type: Int): MeshData {
        val builder = MeshBuilder()
        when (type) {
            PAWN -> builder.lathe(PAWN_PROFILE, SEGMENTS, WHITE)
            ROOK -> builder.lathe(ROOK_PROFILE, SEGMENTS, WHITE)
            KNIGHT -> {
                builder.lathe(KNIGHT_BASE, SEGMENTS, WHITE)
                builder.sweep(KNIGHT_SPINE, KNIGHT_RADII, SWEEP_SEGMENTS, WHITE)
            }
            BISHOP -> builder.lathe(BISHOP_PROFILE, SEGMENTS, WHITE)
            QUEEN -> builder.lathe(QUEEN_PROFILE, SEGMENTS, WHITE)
            KING -> builder.lathe(KING_PROFILE, SEGMENTS, WHITE)
            else -> return MeshData(FloatArray(0), ShortArray(0))
        }
        return builder.build()
    }

    /** The height of a piece in board units: used to keep the camera framing sane. */
    fun height(type: Int): Float = when (type) {
        PAWN -> 0.68f
        KNIGHT -> 0.82f
        ROOK -> 0.80f
        BISHOP -> 1.00f
        QUEEN -> 1.06f
        KING -> 1.08f
        else -> 0f
    }
}
