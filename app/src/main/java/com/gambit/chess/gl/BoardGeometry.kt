package com.gambit.chess.gl

/**
 * The board itself: sixty-four square faces on y = 0, a bevelled frame around them, and
 * the two flat markers the legal moves and captures use. One unit is one square, so the
 * board spans -4..4 on both axes and a piece always fits its square exactly.
 */
object BoardGeometry {

    const val HALF = 4f

    /** Half width of the frame around the board. */
    const val FRAME = 4.4f

    /** The studio floor the board rests on, just below the bottom of the frame. */
    const val FLOOR_Y = -0.35f

    fun rgba(color: Int): FloatArray = floatArrayOf(
        ((color shr 16) and 0xFF) / 255f,
        ((color shr 8) and 0xFF) / 255f,
        (color and 0xFF) / 255f,
        ((color ushr 24) and 0xFF) / 255f
    )

    /** Mixes two ARGB colours; [t] is how far the mix goes towards [to]. */
    fun blend(from: Int, to: Int, t: Float): Int {
        val fr = (from shr 16) and 0xFF
        val fg = (from shr 8) and 0xFF
        val fb = from and 0xFF
        val tr = (to shr 16) and 0xFF
        val tg = (to shr 8) and 0xFF
        val tb = to and 0xFF
        val r = (fr + (tr - fr) * t).toInt().coerceIn(0, 255)
        val g = (fg + (tg - fg) * t).toInt().coerceIn(0, 255)
        val b = (fb + (tb - fb) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun squareX(square: Int): Float = (square and 7) - 3.5f

    fun squareZ(square: Int): Float = 3.5f - (square shr 3)

    /** The sixty-four square faces, coloured one by one from [colors]. */
    fun board(colors: IntArray): MeshData {
        val builder = MeshBuilder()
        for (rank in 0..7) {
            for (file in 0..7) {
                val square = rank * 8 + file
                val x0 = file - 4f
                val x1 = x0 + 1f
                val z0 = 3f - rank
                val z1 = z0 + 1f
                val c = rgba(colors.getOrElse(square) { 0xFF808080.toInt() })
                builder.quad(
                    floatArrayOf(x0, 0f, z0),
                    floatArrayOf(x0, 0f, z1),
                    floatArrayOf(x1, 0f, z1),
                    floatArrayOf(x1, 0f, z0),
                    c
                )
            }
        }
        return builder.build()
    }

    /** The frame: a top bevel sloping away from the board, its outer wall and the lip. */
    fun frame(color: Int): MeshData {
        val builder = MeshBuilder()
        val c = rgba(color)
        band(builder, HALF, 0.045f, FRAME, -0.05f, c)
        band(builder, FRAME, -0.05f, FRAME, -0.34f, c)
        band(builder, HALF, 0.005f, HALF, 0.045f, c)
        return builder.build()
    }

    /** A wide flat quad at [FLOOR_Y]; the shader turns it into the dark reflective floor. */
    fun floor(color: Int): MeshData {
        val builder = MeshBuilder()
        val c = rgba(color)
        val s = 8f
        builder.quad(
            floatArrayOf(-s, FLOOR_Y, -s),
            floatArrayOf(-s, FLOOR_Y, s),
            floatArrayOf(s, FLOOR_Y, s),
            floatArrayOf(s, FLOOR_Y, -s),
            c
        )
        return builder.build()
    }

    fun disc(radius: Float, color: Int): MeshData {
        val builder = MeshBuilder()
        builder.disc(radius, 0f, rgba(color))
        return builder.build()
    }

    fun ring(inner: Float, outer: Float, color: Int): MeshData {
        val builder = MeshBuilder()
        builder.ring(inner, outer, 0f, rgba(color))
        return builder.build()
    }

    /** A unit square facing up: the shader turns it into the check square's pulse. */
    fun glowSquare(color: Int): MeshData {
        val builder = MeshBuilder()
        val c = rgba(color)
        builder.quad(
            floatArrayOf(-0.5f, 0f, -0.5f),
            floatArrayOf(-0.5f, 0f, 0.5f),
            floatArrayOf(0.5f, 0f, 0.5f),
            floatArrayOf(0.5f, 0f, -0.5f),
            c
        )
        return builder.build()
    }

    /** A flat unit square on the board plane, centred on the origin and facing up. */
    fun square(color: Int): MeshData {
        val builder = MeshBuilder()
        val c = rgba(color)
        builder.quad(
            floatArrayOf(-0.5f, 0f, -0.5f),
            floatArrayOf(-0.5f, 0f, 0.5f),
            floatArrayOf(0.5f, 0f, 0.5f),
            floatArrayOf(0.5f, 0f, -0.5f),
            c
        )
        return builder.build()
    }

    /** A flat arrow shaft: one unit wide and one unit long, from the origin towards +Z. */
    fun shaft(color: Int): MeshData {
        val builder = MeshBuilder()
        val c = rgba(color)
        builder.quad(
            floatArrayOf(-0.5f, 0f, 0f),
            floatArrayOf(-0.5f, 0f, 1f),
            floatArrayOf(0.5f, 0f, 1f),
            floatArrayOf(0.5f, 0f, 0f),
            c
        )
        return builder.build()
    }

    /** The flat head of a mark arrow: base at the origin, tip half a square along +Z. */
    fun arrowHead(color: Int): MeshData {
        val builder = MeshBuilder()
        val c = rgba(color)
        val a = builder.vertex(-0.26f, 0f, 0f, 0f, 1f, 0f, c)
        val b = builder.vertex(0.26f, 0f, 0f, 0f, 1f, 0f, c)
        val tip = builder.vertex(0f, 0f, 0.5f, 0f, 1f, 0f, c)
        builder.triangle(a, b, tip)
        return builder.build()
    }

    private fun band(
        builder: MeshBuilder,
        innerHalf: Float,
        innerY: Float,
        outerHalf: Float,
        outerY: Float,
        c: FloatArray
    ) {
        val inner = arrayOf(
            floatArrayOf(innerHalf, innerY, -innerHalf),
            floatArrayOf(innerHalf, innerY, innerHalf),
            floatArrayOf(-innerHalf, innerY, innerHalf),
            floatArrayOf(-innerHalf, innerY, -innerHalf)
        )
        val outer = arrayOf(
            floatArrayOf(outerHalf, outerY, -outerHalf),
            floatArrayOf(outerHalf, outerY, outerHalf),
            floatArrayOf(-outerHalf, outerY, outerHalf),
            floatArrayOf(-outerHalf, outerY, -outerHalf)
        )
        for (i in 0..3) {
            val j = (i + 1) % 4
            builder.quad(inner[i], inner[j], outer[j], outer[i], c)
        }
    }
}
