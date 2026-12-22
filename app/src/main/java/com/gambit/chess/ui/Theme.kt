package com.gambit.chess.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView

object Palette {
    val bg = Color.parseColor("#080B11")
    val bg2 = Color.parseColor("#111A24")
    val card = Color.parseColor("#141D28")
    val cardHi = Color.parseColor("#1D2937")
    val line = Color.parseColor("#28343F")
    val text = Color.parseColor("#F4F7FA")
    val textDim = Color.parseColor("#8496A8")
    val accent = Color.parseColor("#F2B24A")
    val coral = Color.parseColor("#EE6B4D")
    val mint = Color.parseColor("#5AD2A8")
    val sqLight = Color.parseColor("#EFE3CB")
    val sqDark = Color.parseColor("#47655F")
    val ivory = Color.parseColor("#FBF6EA")
    val ebony = Color.parseColor("#1B2431")
}

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density

fun Context.dpi(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(fill: Int, radiusDp: Float, stroke: Int = 0, strokeDp: Float = 0f): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = radiusDp * android.content.res.Resources.getSystem().displayMetrics.density
    d.setColor(fill)
    if (stroke != 0 && strokeDp > 0f) {
        val w = (strokeDp * android.content.res.Resources.getSystem().displayMetrics.density + 0.5f).toInt()
        d.setStroke(if (w < 1) 1 else w, stroke)
    }
    return d
}

fun Context.label(
    s: String,
    sizeSp: Float,
    color: Int,
    family: String = "sans-serif",
    tracking: Float = 0f
): TextView = TextView(this).apply {
    text = s
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    typeface = Typeface.create(family, Typeface.NORMAL)
    letterSpacing = tracking
    includeFontPadding = false
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.title(s: String, sizeSp: Float, color: Int, tracking: Float = 0.02f): TextView =
    label(s, sizeSp, color, "sans-serif-black", tracking)
