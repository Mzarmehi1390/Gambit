package com.gambit.chess.gl

import com.gambit.chess.game.BISHOP
import com.gambit.chess.game.KING
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import java.io.BufferedInputStream
import java.io.DataInputStream
import kotlin.math.cos
import kotlin.math.sin

/**
 * The six Staunton pieces as real volumes. Five of them are surfaces of revolution built
 * from a profile of (radius, height) pairs; the knight uses a prebuilt Staunton mesh from
 * an open-source set (with the swept mesh kept as a fallback). The unit is one board
 * square, the base sits on y = 0 and the piece faces -Z.
 *
 * Every turned profile carries collars, beads and grooves that catch the light, and the
 * crowns carry their own balls and battlements, so every piece is recognisable at a glance
 * from any camera angle. Every profile starts and ends on the axis, so each shape is closed
 * and never shows its inside.
 */
object Pieces {

    private const val SEGMENTS = 40
    private const val SWEEP_SEGMENTS = 32

    private val WHITE = floatArrayOf(1f, 1f, 1f, 1f)
    private val MANE = floatArrayOf(0.70f, 0.70f, 0.70f, 1f)
    private val EYE = floatArrayOf(0.16f, 0.14f, 0.12f, 1f)

    private val PAWN_PROFILE = floatArrayOf(
        0.000f, 0.000f,
        0.300f, 0.000f,
        0.340f, 0.025f,
        0.340f, 0.062f,
        0.332f, 0.086f,
        0.296f, 0.104f,
        0.250f, 0.120f,
        0.220f, 0.145f,
        0.185f, 0.180f,
        0.160f, 0.225f,
        0.145f, 0.270f,
        0.140f, 0.300f,
        0.172f, 0.324f,
        0.205f, 0.348f,
        0.210f, 0.372f,
        0.192f, 0.393f,
        0.156f, 0.405f,
        0.140f, 0.430f,
        0.170f, 0.454f,
        0.205f, 0.478f,
        0.230f, 0.510f,
        0.235f, 0.545f,
        0.220f, 0.590f,
        0.175f, 0.630f,
        0.110f, 0.660f,
        0.045f, 0.675f,
        0.000f, 0.680f
    )

    private val ROOK_PROFILE = floatArrayOf(
        0.000f, 0.000f,
        0.320f, 0.000f,
        0.365f, 0.025f,
        0.365f, 0.070f,
        0.340f, 0.095f,
        0.300f, 0.110f,
        0.260f, 0.130f,
        0.235f, 0.160f,
        0.225f, 0.200f,
        0.225f, 0.300f,
        0.238f, 0.338f,
        0.266f, 0.360f,
        0.270f, 0.388f,
        0.242f, 0.402f,
        0.226f, 0.428f,
        0.250f, 0.458f,
        0.288f, 0.482f,
        0.300f, 0.512f,
        0.286f, 0.534f,
        0.250f, 0.546f,
        0.238f, 0.568f,
        0.260f, 0.598f,
        0.308f, 0.634f,
        0.340f, 0.668f,
        0.340f, 0.716f,
        0.322f, 0.742f,
        0.276f, 0.752f,
        0.000f, 0.755f
    )

    private val BISHOP_PROFILE = floatArrayOf(
        0.000f, 0.000f,
        0.315f, 0.000f,
        0.355f, 0.025f,
        0.355f, 0.075f,
        0.330f, 0.100f,
        0.290f, 0.115f,
        0.245f, 0.135f,
        0.205f, 0.160f,
        0.175f, 0.200f,
        0.150f, 0.250f,
        0.140f, 0.300f,
        0.155f, 0.324f,
        0.195f, 0.344f,
        0.205f, 0.370f,
        0.180f, 0.390f,
        0.150f, 0.405f,
        0.145f, 0.438f,
        0.162f, 0.470f,
        0.190f, 0.500f,
        0.200f, 0.530f,
        0.180f, 0.555f,
        0.150f, 0.575f,
        0.155f, 0.610f,
        0.190f, 0.650f,
        0.220f, 0.700f,
        0.235f, 0.750f,
        0.225f, 0.790f,
        0.190f, 0.820f,
        0.155f, 0.850f,
        0.125f, 0.880f,
        0.090f, 0.905f,
        0.072f, 0.925f,
        0.105f, 0.945f,
        0.100f, 0.970f,
        0.060f, 0.990f,
        0.000f, 1.000f
    )

    private val QUEEN_PROFILE = floatArrayOf(
        0.000f, 0.000f,
        0.335f, 0.000f,
        0.375f, 0.025f,
        0.375f, 0.080f,
        0.350f, 0.105f,
        0.310f, 0.120f,
        0.255f, 0.140f,
        0.210f, 0.170f,
        0.180f, 0.220f,
        0.160f, 0.290f,
        0.150f, 0.350f,
        0.175f, 0.385f,
        0.210f, 0.410f,
        0.225f, 0.440f,
        0.205f, 0.465f,
        0.170f, 0.485f,
        0.160f, 0.520f,
        0.175f, 0.580f,
        0.195f, 0.650f,
        0.215f, 0.720f,
        0.245f, 0.780f,
        0.280f, 0.830f,
        0.310f, 0.875f,
        0.330f, 0.920f,
        0.335f, 0.950f,
        0.320f, 0.972f,
        0.290f, 0.988f,
        0.240f, 0.990f,
        0.200f, 0.970f,
        0.165f, 0.955f,
        0.150f, 0.975f,
        0.150f, 1.005f,
        0.130f, 1.035f,
        0.095f, 1.060f,
        0.050f, 1.075f,
        0.000f, 1.080f
    )

    private val KING_PROFILE = floatArrayOf(
        0.000f, 0.000f,
        0.345f, 0.000f,
        0.385f, 0.025f,
        0.385f, 0.080f,
        0.360f, 0.108f,
        0.315f, 0.125f,
        0.260f, 0.145f,
        0.215f, 0.180f,
        0.185f, 0.230f,
        0.165f, 0.300f,
        0.155f, 0.360f,
        0.175f, 0.400f,
        0.215f, 0.425f,
        0.230f, 0.455f,
        0.205f, 0.480f,
        0.170f, 0.500f,
        0.165f, 0.540f,
        0.180f, 0.600f,
        0.200f, 0.670f,
        0.220f, 0.740f,
        0.250f, 0.800f,
        0.290f, 0.850f,
        0.325f, 0.890f,
        0.335f, 0.925f,
        0.320f, 0.950f,
        0.290f, 0.970f,
        0.270f, 0.985f,
        0.240f, 0.985f,
        0.200f, 0.970f,
        0.160f, 0.955f,
        0.145f, 0.975f,
        0.150f, 1.000f,
        0.130f, 1.015f,
        0.095f, 1.025f,
        0.050f, 1.030f,
        0.000f, 1.032f
    )

    private val KNIGHT_BASE = floatArrayOf(
        0.000f, 0.000f,
        0.315f, 0.000f,
        0.355f, 0.025f,
        0.355f, 0.075f,
        0.330f, 0.100f,
        0.290f, 0.120f,
        0.260f, 0.145f,
        0.285f, 0.170f,
        0.270f, 0.200f,
        0.240f, 0.220f,
        0.160f, 0.235f,
        0.000f, 0.240f
    )

    /** The spine of the knight's neck and head: (z, height) from the base to the muzzle. */
    private val KNIGHT_SPINE = floatArrayOf(
        0.000f, 0.160f,
        0.015f, 0.280f,
        0.005f, 0.400f,
        -0.025f, 0.510f,
        -0.075f, 0.600f,
        -0.140f, 0.675f,
        -0.215f, 0.725f,
        -0.295f, 0.750f,
        -0.365f, 0.735f,
        -0.420f, 0.690f,
        -0.450f, 0.635f,
        -0.455f, 0.585f
    )

    private val KNIGHT_RADII = floatArrayOf(
        0.175f, 0.165f, 0.150f, 0.132f, 0.116f, 0.102f,
        0.090f, 0.080f, 0.070f, 0.056f, 0.042f, 0.024f
    )

    /** The crest running down the back of the knight's neck. */
    private val KNIGHT_MANE_SPINE = floatArrayOf(
        0.150f, 0.200f,
        0.160f, 0.320f,
        0.140f, 0.440f,
        0.090f, 0.540f,
        0.030f, 0.620f,
        -0.030f, 0.680f,
        -0.090f, 0.720f
    )

    private val KNIGHT_MANE_RADII = floatArrayOf(
        0.040f, 0.052f, 0.056f, 0.052f, 0.046f, 0.036f, 0.022f
    )

    private val cache = HashMap<Int, MeshData>()
    private val lock = Any()
    private var preparing = false

    fun build(type: Int): MeshData {
        synchronized(lock) { cache[type]?.let { return it } }
        val mesh = if (type == KNIGHT) loadKnightMesh() ?: buildMesh(type) else buildMesh(type)
        synchronized(lock) {
            val existing = cache[type]
            if (existing != null) return existing
            cache[type] = mesh
            return mesh
        }
    }

    /**
     * Reads the bundled Staunton knight mesh: positions, unit normals and 16 bit indices,
     * all big-endian. The resource lives on the classpath, so it works on the device and in
     * the JVM tests alike; a missing or damaged file falls back to the swept mesh.
     */
    private fun loadKnightMesh(): MeshData? {
        return try {
            val stream = Pieces::class.java.getResourceAsStream("/knight.bin") ?: return null
            DataInputStream(BufferedInputStream(stream)).use { input ->
                val magic = ByteArray(4)
                input.readFully(magic)
                if (magic.toString(Charsets.US_ASCII) != "GKN1") return null
                val vertexCount = input.readInt()
                val indexCount = input.readInt()
                if (vertexCount <= 0 || vertexCount > 65535) return null
                if (indexCount <= 0 || indexCount > 196605 || indexCount % 3 != 0) return null
                val vertices = FloatArray(vertexCount * MeshData.FLOATS)
                for (i in 0 until vertexCount) {
                    val base = i * MeshData.FLOATS
                    vertices[base] = input.readFloat()
                    vertices[base + 1] = input.readFloat()
                    vertices[base + 2] = input.readFloat()
                    vertices[base + 3] = input.readFloat()
                    vertices[base + 4] = input.readFloat()
                    vertices[base + 5] = input.readFloat()
                    vertices[base + 6] = 1f
                    vertices[base + 7] = 1f
                    vertices[base + 8] = 1f
                    vertices[base + 9] = 1f
                }
                val indices = ShortArray(indexCount) { input.readUnsignedShort().toShort() }
                MeshData(vertices, indices)
            }
        } catch (t: Throwable) {
            null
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
            ROOK -> {
                builder.lathe(ROOK_PROFILE, SEGMENTS, WHITE)
                // Six battlements around the rim turn the crown into a real castle tower.
                for (i in 0 until 6) {
                    val angle = Math.PI * 2.0 * i / 6.0
                    val yaw = Math.toDegrees(angle).toFloat()
                    val radius = 0.300
                    builder.box(
                        (sin(angle) * radius).toFloat(),
                        0.775f,
                        (cos(angle) * radius).toFloat(),
                        0.088f,
                        0.025f,
                        0.045f,
                        WHITE,
                        yaw
                    )
                }
            }
            KNIGHT -> {
                builder.lathe(KNIGHT_BASE, SEGMENTS, WHITE)
                builder.sweep(KNIGHT_SPINE, KNIGHT_RADII, SWEEP_SEGMENTS, WHITE)
                builder.sweep(KNIGHT_MANE_SPINE, KNIGHT_MANE_RADII, SWEEP_SEGMENTS, MANE)
                // Pointed ears and two dark eyes complete the horse's head.
                builder.cone(-0.064f, 0.765f, -0.155f, 0.024f, 0.065f, WHITE, 10)
                builder.cone(0.064f, 0.765f, -0.155f, 0.024f, 0.065f, WHITE, 10)
                builder.sphere(-0.060f, 0.742f, -0.205f, 0.014f, 0.018f, 0.018f, EYE, 10, 6)
                builder.sphere(0.060f, 0.742f, -0.205f, 0.014f, 0.018f, 0.018f, EYE, 10, 6)
            }
            BISHOP -> builder.lathe(BISHOP_PROFILE, SEGMENTS, WHITE)
            QUEEN -> {
                builder.lathe(QUEEN_PROFILE, SEGMENTS, WHITE)
                // The coronet of eight balls around the flared crown.
                for (i in 0 until 8) {
                    val angle = Math.PI * 2.0 * (i + 0.5) / 8.0
                    builder.sphere(
                        (sin(angle) * 0.300).toFloat(),
                        0.998f,
                        (cos(angle) * 0.300).toFloat(),
                        0.044f,
                        0.044f,
                        0.044f,
                        WHITE,
                        14,
                        8
                    )
                }
            }
            KING -> {
                builder.lathe(KING_PROFILE, SEGMENTS, WHITE)
                // The crown's pearls and the cross on top.
                for (i in 0 until 8) {
                    val angle = Math.PI * 2.0 * i / 8.0
                    builder.sphere(
                        (sin(angle) * 0.262).toFloat(),
                        0.996f,
                        (cos(angle) * 0.262).toFloat(),
                        0.034f,
                        0.034f,
                        0.034f,
                        WHITE,
                        12,
                        7
                    )
                }
                builder.box(0f, 1.080f, 0f, 0.032f, 0.060f, 0.032f, WHITE)
                builder.box(0f, 1.102f, 0f, 0.076f, 0.024f, 0.032f, WHITE)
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
