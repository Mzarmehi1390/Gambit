package com.gambit.chess.gl

import android.app.ActivityManager
import android.content.Context

/** Whether the device can run the 3D board: OpenGL ES 2.0 or newer. */
object GlSupport {

    fun available(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val info = manager.deviceConfigurationInfo ?: return false
        val version = info.glEsVersion ?: return false
        val major = version.trim().substringBefore('.').toIntOrNull() ?: return false
        return major >= 2
    }
}
