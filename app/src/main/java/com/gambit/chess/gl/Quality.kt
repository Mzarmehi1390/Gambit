package com.gambit.chess.gl

/**
 * The three quality profiles the 3D board can run at. A profile sets how many pixels the
 * scene is rendered at, whether those pixels are supersampled (anti-aliased) and how much
 * shadow the pieces cast on the board.
 */
enum class Quality(
    val key: String,
    val title: String,
    val note: String,
    val resolutionScale: Float,
    val antialias: Boolean,
    val shadows: Int
) {
    HIGH(
        key = "high",
        title = "High",
        note = "Full resolution, anti-aliasing, soft shadows",
        resolutionScale = 1.0f,
        antialias = true,
        shadows = 2
    ),
    BALANCED(
        key = "balanced",
        title = "Balanced",
        note = "Native resolution, simple shadows",
        resolutionScale = 1.0f,
        antialias = false,
        shadows = 1
    ),
    PERFORMANCE(
        key = "performance",
        title = "Performance",
        note = "Lower resolution, no shadows, no anti-aliasing",
        resolutionScale = 0.72f,
        antialias = false,
        shadows = 0
    );

    /** How many pixels are rendered for one pixel of the screen. */
    val renderScale: Float
        get() = resolutionScale * (if (antialias) SUPERSAMPLE else 1f)

    companion object {
        /** Anti-aliasing is done by rendering a little larger and scaling down. */
        const val SUPERSAMPLE = 1.3f

        val ALL: List<Quality> = entries.toList()

        fun byKey(key: String?): Quality? = ALL.firstOrNull { it.key == key }
    }
}

object QualityRules {

    /** The setting holds either a profile key or this word. */
    const val AUTO = "auto"

    /** How long a frame may take before the profile steps down: about 45 frames a second. */
    const val BUDGET_MS = 22f

    /** Picks a profile from the GL version, the CPU cores and the screen pixel count. */
    fun pick(esVersion: Float, cores: Int, pixels: Int): Quality {
        val hugeScreen = pixels > 4_000_000
        return when {
            esVersion < 3.0f || cores <= 4 -> Quality.PERFORMANCE
            esVersion >= 3.2f && cores >= 6 && !hugeScreen -> Quality.HIGH
            else -> Quality.BALANCED
        }
    }

    /** The stored setting wins when it names a profile; otherwise the device decides. */
    fun resolve(setting: String?, esVersion: Float, cores: Int, pixels: Int): Quality {
        Quality.byKey(setting)?.let { return it }
        return pick(esVersion, cores, pixels)
    }

    /** One profile lower, or null when the lowest one is already in use. */
    fun stepDown(current: Quality): Quality? = when (current) {
        Quality.HIGH -> Quality.BALANCED
        Quality.BALANCED -> Quality.PERFORMANCE
        Quality.PERFORMANCE -> null
    }

    /** "3.2" becomes 3.2f; anything unreadable becomes 2.0f, the floor of the renderer. */
    fun parseVersion(text: String?): Float {
        val parts = text?.trim()?.split('.') ?: return 2f
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return 2f
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return major + minor / 10f
    }

    /**
     * True for the GPU families that cannot hold the top profile. The name is only known
     * once the GL context exists, so the board asks again after its first frame.
     */
    fun gpuIsSlow(renderer: String?): Boolean {
        val name = renderer?.lowercase() ?: return false
        if (name.contains("mali-4")) return true
        if (name.contains("mali-t6") || name.contains("mali-t7")) return true
        if (name.contains("adreno (tm) 2") || name.contains("adreno (tm) 3")) return true
        if (name.contains("adreno 2") || name.contains("adreno 3")) return true
        if (name.contains("powervr sgx")) return true
        if (name.contains("tegra")) return true
        return name.contains("vivante")
    }
}

/** Watches the time between frames and reports when the average leaves the budget. */
class FrameBudget(private val budgetMs: Float, private val window: Int = 12) {

    private var total = 0f
    private var count = 0

    /** True once a whole window of frames averaged slower than the budget. */
    fun add(frameMs: Float): Boolean {
        total += frameMs
        count++
        if (count < window) return false
        val average = total / count
        total = 0f
        count = 0
        return average > budgetMs
    }

    fun reset() {
        total = 0f
        count = 0
    }
}
