package com.gambit.chess.ui

/**
 * The five finishes the board and the pieces can be made of.
 *
 * The pattern itself lives in the fragment shader (wood grain, marble veins, ceramic
 * speckle, obsidian glass, ivory softness) and is selected by [pattern]; this table holds
 * the numbers the CPU side needs: how glossy the finish is, how strong the pattern is, and
 * the colour of the light and the dark side of a piece made of it.
 */
enum class Material(
    val key: String,
    val title: String,
    val note: String,
    val pattern: Int,
    val light: Int,
    val dark: Int,
    val specular: Float,
    val shininess: Float,
    val grain: Float
) {
    WOOD(
        key = "wood",
        title = "Wood",
        note = "Natural boxwood and ebony, softly polished",
        pattern = 0,
        light = 0xFFE4CBA0.toInt(),
        dark = 0xFF2F2620.toInt(),
        specular = 0.26f,
        shininess = 34f,
        grain = 0.85f
    ),
    MARBLE(
        key = "marble",
        title = "Marble",
        note = "Veined stone, soft polish",
        pattern = 1,
        light = 0xFFEFEDE8.toInt(),
        dark = 0xFF2C313B.toInt(),
        specular = 0.42f,
        shininess = 70f,
        grain = 0.85f
    ),
    CERAMIC(
        key = "ceramic",
        title = "Ceramic",
        note = "Matte, chalky, no glare",
        pattern = 2,
        light = 0xFFE9E5DC.toInt(),
        dark = 0xFF33373F.toInt(),
        specular = 0.06f,
        shininess = 12f,
        grain = 0.6f
    ),
    OBSIDIAN(
        key = "obsidian",
        title = "Obsidian",
        note = "Black glass, sharp highlights",
        pattern = 3,
        light = 0xFFCFCBC2.toInt(),
        dark = 0xFF15171E.toInt(),
        specular = 0.95f,
        shininess = 120f,
        grain = 0.8f
    ),
    IVORY(
        key = "ivory",
        title = "Ivory",
        note = "Warm, smooth, gently lit",
        pattern = 4,
        light = 0xFFF4EBD8.toInt(),
        dark = 0xFF2B2019.toInt(),
        specular = 0.32f,
        shininess = 46f,
        grain = 0.4f
    );

    /** The three channels of the light side, each 0..1. */
    fun lightChannels(): FloatArray = channels(light)

    /** The three channels of the dark side, each 0..1. */
    fun darkChannels(): FloatArray = channels(dark)

    companion object {
        val ALL: List<Material> = entries.toList()

        fun byIndex(index: Int): Material = ALL.getOrElse(index) { WOOD }

        fun byKey(key: String?): Material = ALL.firstOrNull { it.key == key } ?: WOOD

        private fun channels(color: Int): FloatArray = floatArrayOf(
            ((color shr 16) and 0xFF) / 255f,
            ((color shr 8) and 0xFF) / 255f,
            (color and 0xFF) / 255f
        )
    }
}
