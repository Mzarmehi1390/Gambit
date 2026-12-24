package com.gambit.chess.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView

/**
 * The app's one palette: a walnut-and-brass tournament club. Deep warm browns hold the
 * surfaces, parchment ivory carries the text and a single brass gold marks every action.
 */
object Palette {
    val bg = Color.parseColor("#0E0A07")
    val bg2 = Color.parseColor("#22170F")
    val card = Color.parseColor("#1A130E")
    val cardHi = Color.parseColor("#2A1E15")
    val line = Color.parseColor("#3F2D20")
    val lineHi = Color.parseColor("#6B4D35")
    val text = Color.parseColor("#F5EAD8")
    val textDim = Color.parseColor("#BAA88F")
    val accent = Color.parseColor("#F2B24A")
    val accentLight = Color.parseColor("#FFD88A")
    val accentDeep = Color.parseColor("#D89A38")
    val brass = Color.parseColor("#C9A35F")
    val coral = Color.parseColor("#EE6B4D")
    val mint = Color.parseColor("#5AD2A8")
    val sqLight = Color.parseColor("#EAD7BD")
    val sqDark = Color.parseColor("#7A4B33")
    val ivory = Color.parseColor("#FBF6EA")
    val ebony = Color.parseColor("#1A130E")
    val hairline = Color.argb(56, 201, 163, 95)
}

/** A board palette: the two square colours plus the ink used for the coordinates. */
class BoardTheme(
    val index: Int,
    val name: String,
    val note: String,
    val light: Int,
    val dark: Int
) {
    val inkOnLight: Int = ink(light)
    val inkOnDark: Int = ink(dark)

    /** Highlight and last-move tint that stays readable on both square colours. */
    val mark: Int = Color.argb(64, 242, 178, 74)

    private fun ink(square: Int): Int {
        val lum = (0.299 * Color.red(square) + 0.587 * Color.green(square) + 0.114 * Color.blue(square)).toInt()
        return if (lum > 128) Color.argb(120, 36, 40, 30) else Color.argb(110, 245, 240, 226)
    }
}

object BoardThemes {
    val ALL: List<BoardTheme> = listOf(
        BoardTheme(
            index = 0,
            name = "Cream & teal",
            note = "The original: warm cream against deep teal.",
            light = Color.parseColor("#EFE3CB"),
            dark = Color.parseColor("#47655F")
        ),
        BoardTheme(
            index = 1,
            name = "Walnut & sand",
            note = "A wooden club board, sand against walnut.",
            light = Color.parseColor("#EAD7BD"),
            dark = Color.parseColor("#7A4B33")
        ),
        BoardTheme(
            index = 2,
            name = "Charcoal & gold",
            note = "A dark stage with gold squares under the pieces.",
            light = Color.parseColor("#D9C08A"),
            dark = Color.parseColor("#2C3340")
        )
    )

    fun byIndex(index: Int): BoardTheme = ALL.getOrElse(index) { ALL[1] }
}

/** Two renderings of the licensed Cburnett piece shapes. */
object PieceStyles {
    const val CLASSIC = 0
    const val SOFT = 1
    val names: List<String> = listOf("Classic", "Soft")
    val notes: List<String> = listOf(
        "The full contrast Staunton set.",
        "The same shapes, lifted to a softer, lighter tone."
    )
}

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density

fun Context.dpi(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(fill: Int, radiusDp: Float, stroke: Int = 0, strokeDp: Float = 0f): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = radiusDp * Resources.getSystem().displayMetrics.density
    d.setColor(fill)
    if (stroke != 0 && strokeDp > 0f) {
        val w = (strokeDp * Resources.getSystem().displayMetrics.density + 0.5f).toInt()
        d.setStroke(if (w < 1) 1 else w, stroke)
    }
    return d
}

/** A warm walnut panel with a top-to-bottom sheen and a fine border. */
fun panel(
    radiusDp: Float,
    fillTop: Int = Palette.cardHi,
    fillBottom: Int = Palette.card,
    stroke: Int = Palette.line,
    strokeDp: Float = 1f
): GradientDrawable {
    val d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(fillTop, fillBottom))
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = radiusDp * Resources.getSystem().displayMetrics.density
    if (stroke != 0 && strokeDp > 0f) {
        val w = (strokeDp * Resources.getSystem().displayMetrics.density + 0.5f).toInt()
        d.setStroke(if (w < 1) 1 else w, stroke)
    }
    return d
}

/** The brass metal fill used by primary actions, selected chips and the board crest. */
fun brassFill(
    radiusDp: Float,
    stroke: Int = Color.argb(140, 255, 240, 200),
    strokeDp: Float = 1f
): GradientDrawable {
    val d = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Palette.accentLight, Palette.accent, Palette.accentDeep)
    )
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = radiusDp * Resources.getSystem().displayMetrics.density
    if (stroke != 0 && strokeDp > 0f) {
        val w = (strokeDp * Resources.getSystem().displayMetrics.density + 0.5f).toInt()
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

/** Display type: a classic serif face for the chess-club headings and readings. */
fun Context.title(s: String, sizeSp: Float, color: Int, tracking: Float = 0.02f): TextView =
    label(s, sizeSp, color, "serif", tracking).apply {
        typeface = Typeface.create("serif", Typeface.BOLD)
    }
