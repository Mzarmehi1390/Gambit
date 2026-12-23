package com.gambit.chess.gl

import android.app.ActivityManager
import android.content.Context

/** What the device can do: OpenGL ES support, and the quality profile that fits it. */
object GlSupport {

    fun available(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val info = manager.deviceConfigurationInfo ?: return false
        val version = info.glEsVersion ?: return false
        val major = version.trim().substringBefore('.').toIntOrNull() ?: return false
        return major >= 2
    }

    /** The OpenGL ES version the device reports, e.g. 3.2f; 2.0f when it cannot be read. */
    fun esVersion(context: Context): Float {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 2f
        val info = manager.deviceConfigurationInfo ?: return 2f
        return QualityRules.parseVersion(info.glEsVersion)
    }

    /** The pixels of the whole screen, which is what the GPU has to fill every frame. */
    fun screenPixels(context: Context): Int {
        val metrics = context.resources.displayMetrics
        return metrics.widthPixels * metrics.heightPixels
    }

    fun cores(): Int = Runtime.getRuntime().availableProcessors()

    /**
     * The profile the board runs at: the one the user chose in the settings, or the one
     * that fits this device's GPU, cores and screen when the setting says "auto".
     */
    fun quality(context: Context, setting: String?): Quality =
        QualityRules.resolve(setting, esVersion(context), cores(), screenPixels(context))
}
