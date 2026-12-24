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
    private const val SWEEP_SEGMENTS = 24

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
        0.32f, 0.00f,
        0.36f, 0.028f,
        0.36f, 0.075f,
        0.33f, 0.105f,
        0.27f, 0.135f,
        0.25f, 0.17f,
        0.245f, 0.34f,
        0.30f, 0.375f,
        0.315f, 0.405f,
        0.275f, 0.425f,
        0.26f, 0.45f,
        0.315f, 0.49f,
        0.34f, 0.525f,
        0.34f, 0.68f,
        0.365f, 0.715f,
        0.365f, 0.775f,
        0.31f, 0.79f,
        0.26f, 0.775f,
        0.26f, 0.80f,
        0.00f, 0.80f
    )

    private val BISHOP_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.31f, 0.00f,
        0.35f, 0.028f,
        0.35f, 0.075f,
        0.32f, 0.105f,
        0.22f, 0.145f,
        0.165f, 0.21f,
        0.14f, 0.30f,
        0.19f, 0.335f,
        0.205f, 0.36f,
        0.18f, 0.385f,
        0.145f, 0.41f,
        0.14f, 0.47f,
        0.175f, 0.52f,
        0.205f, 0.62f,
        0.225f, 0.71f,
        0.20f, 0.78f,
        0.245f, 0.81f,
        0.235f, 0.845f,
        0.17f, 0.87f,
        0.115f, 0.90f,
        0.075f, 0.925f,
        0.095f, 0.955f,
        0.06f, 0.98f,
        0.00f, 1.00f
    )

    private val QUEEN_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.33f, 0.00f,
        0.37f, 0.028f,
        0.37f, 0.085f,
        0.33f, 0.12f,
        0.22f, 0.16f,
        0.175f, 0.24f,
        0.15f, 0.36f,
        0.20f, 0.41f,
        0.215f, 0.44f,
        0.19f, 0.465f,
        0.16f, 0.50f,
        0.17f, 0.60f,
        0.195f, 0.70f,
        0.23f, 0.78f,
        0.29f, 0.84f,
        0.315f, 0.89f,
        0.305f, 0.945f,
        0.25f, 0.965f,
        0.18f, 0.905f,
        0.125f, 0.925f,
        0.135f, 0.99f,
        0.105f, 1.04f,
        0.045f, 1.075f,
        0.00f, 1.08f
    )

    private val KING_PROFILE = floatArrayOf(
        0.00f, 0.00f,
        0.34f, 0.00f,
        0.38f, 0.028f,
        0.38f, 0.085f,
        0.34f, 0.12f,
        0.23f, 0.16f,
        0.185f, 0.25f,
        0.16f, 0.38f,
        0.21f, 0.43f,
        0.225f, 0.46f,
        0.20f, 0.485f,
        0.17f, 0.52f,
        0.18f, 0.62f,
        0.205f, 0.72f,
        0.24f, 0.80f,
        0.30f, 0.86f,
        0.325f, 0.91f,
        0.315f, 0.96f,
        0.25f, 0.985f,
        0.18f, 0.935f,
        0.12f, 0.95f,
        0.075f, 0.99f,
        0.00f, 1.01f
    )

    private val KNIGHT_BASE = floatArrayOf(
        0.00f, 0.00f,
        0.31f, 0.00f,
        0.35f, 0.028f,
        0.35f, 0.075f,
        0.32f, 0.105f,
        0.27f, 0.13f,
        0.285f, 0.16f,
        0.275f, 0.195f,
        0.24f, 0.215f,
        0.16f, 0.228f,
        0.00f, 0.232f
    )

    /** The spine of the knight's neck and head: (z, height) from the base to the muzzle. */
    private val KNIGHT_SPINE = floatArrayOf(
        0.00f, 0.14f,
        0.01f, 0.27f,
        0.00f, 0.40f,
        -0.03f, 0.52f,
        -0.09f, 0.62f,
        -0.17f, 0.69f,
        -0.26f, 0.74f,
        -0.34f, 0.74f,
        -0.40f, 0.70f,
        -0.43f, 0.64f,
        -0.42f, 0.58f
    )

    private val KNIGHT_RADII = floatArrayOf(
        0.165f, 0.155f, 0.145f, 0.132f, 0.118f, 0.104f,
        0.090f, 0.078f, 0.064f, 0.048f, 0.030f
    )

    private val cache = HashMap<Int, MeshData>()
    private val lock = Any()
    private var preparing = false

    fun build(type: Int): MeshData {
        synchronized(lock) { cache[type]?.let { return it } }
        val mesh = buildMesh(type)
        synchronized(lock) {
            val existing = cache[type]
            if (existing != null) return existing
            cache[type] = mesh
            return mesh
        }
    }

    /** Builds all six piece meshes off the main thread so the first move never hitches. */
    fun prepareAll() {
        synchronized(lock) {
            if (preparing || cache.size >= 6) return
            preparing = true
        }
        Thread({
            try {
                for (type in PAWN..KING) build(type)
            } finally {
                synchronized(lock) { preparing = false }
            }
        }, "gambit-pieces3d").apply { isDaemon = true }.start()
    }

    private fun buildMesh(type: Int): MeshData {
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
            KING -> {
                builder.lathe(KING_PROFILE, SEGMENTS, WHITE)
                // The cross on top of the crown.
                builder.box(0f, 1.075f, 0f, 0.028f, 0.065f, 0.028f, WHITE)
                builder.box(0f, 1.095f, 0f, 0.064f, 0.023f, 0.028f, WHITE)
            }
            else -> return MeshData(FloatArray(0), ShortArray(0))
        }
        return builder.build()
    }

    /** The height of a piece in board units: used to keep the camera framing sane. */
    fun height(type: Int): Float = when (type) {
        PAWN -> 0.68f
        KNIGHT -> 0.83f
        ROOK -> 0.80f
        BISHOP -> 1.00f
        QUEEN -> 1.08f
        KING -> 1.14f
        else -> 0f
    }
}
