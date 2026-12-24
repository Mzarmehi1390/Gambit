package com.gambit.chess.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.R
import com.gambit.chess.data.GameStore

/** A filled brass button or a quiet walnut pill. */
fun Context.pill(caption: String, filled: Boolean, accent: Int = Palette.accent): TextView = TextView(this).apply {
    text = caption
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    letterSpacing = 0.10f
    gravity = Gravity.CENTER
    setTextColor(if (filled) Palette.bg else Palette.text)
    background = if (filled) {
        if (accent == Palette.accent) brassFill(16f) else rounded(accent, 16f, Color.argb(110, 255, 240, 200), 1f)
    } else {
        panel(16f, Palette.cardHi, Palette.card, Palette.lineHi, 1f)
    }
    isClickable = true
    Motion.press(this)
}

/** A borderless text action for quiet secondary controls. */
fun Context.quietPill(caption: String, color: Int = Palette.textDim): TextView = TextView(this).apply {
    text = caption
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    letterSpacing = 0.12f
    gravity = Gravity.CENTER
    setTextColor(color)
    includeFontPadding = false
    isClickable = true
    Motion.press(this)
}

/** A one pixel hairline that keeps a calm list readable without boxes. */
fun Context.hairline(): View = View(this).apply {
    setBackgroundColor(Palette.hairline)
}

/**
 * The quiet centered message a screen shows when there is nothing in it yet: the same
 * type, spacing and tone everywhere.
 */
fun Context.emptyState(iconRes: Int?, heading: String, body: String): LinearLayout {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dpi(26f), dpi(44f), dpi(26f), dpi(32f))
    }
    if (iconRes != null) {
        val icon = FrameLayout(this).apply {
            background = panel(16f, Palette.cardHi, Palette.card, Palette.line, 1f)
        }
        val glyph = iconView(iconRes, Palette.accent, 24f)
        icon.addView(glyph, FrameLayout.LayoutParams(dpi(24f), dpi(24f), Gravity.CENTER))
        box.addView(
            icon,
            LinearLayout.LayoutParams(dpi(52f), dpi(52f)).also { it.gravity = Gravity.CENTER_HORIZONTAL }
        )
    }
    box.addView(
        title(heading, 21f, Palette.text, 0.03f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpi(16f), 0, 0)
        },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    )
    box.addView(
        label(body, 11.5f, Palette.textDim, "sans-serif", 0.01f).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dpi(3f).toFloat(), 1f)
            setPadding(0, dpi(8f), 0, 0)
        },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    )
    return box
}

/** A small, wide-tracked label that introduces a group of controls. */
fun Context.sectionLabel(text: String): TextView = label(text, 8.8f, Palette.brass, "sans-serif-medium", 0.24f).apply {
    setPadding(0, dpi(16f), 0, dpi(8f))
}

/** A rounded card container. */
fun Context.card(radius: Float = 22f, fill: Int = Palette.card): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = if (fill == Palette.card) panel(radius) else rounded(fill, radius, Palette.line, 1f)
    clipToOutline = true
}

/** An icon from the Lucide set, tinted and sized in dp. */
fun Context.iconView(res: Int, tint: Int, sizeDp: Float): ImageView = ImageView(this).apply {
    setImageResource(res)
    setColorFilter(tint)
    scaleType = ImageView.ScaleType.FIT_CENTER
    layoutParams = LinearLayout.LayoutParams(dpi(sizeDp), dpi(sizeDp))
}

/** The standard top bar of every screen but the home: back button, title and action. */
fun Context.topBar(
    heading: String,
    tint: Int = Palette.text,
    action: View? = null,
    onBack: () -> Unit
): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dpi(6f), 0, dpi(6f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    val back = IconButton(this, R.drawable.ic_back, tint)
    back.contentDescription = "Back"
    back.setOnClickListener { onBack() }
    row.addView(back, LinearLayout.LayoutParams(dpi(40f), dpi(40f)))
    row.addView(
        View(this).apply { background = rounded(Palette.accent, 2f) },
        LinearLayout.LayoutParams(dpi(3f), dpi(16f)).also {
            it.leftMargin = dpi(8f)
            it.rightMargin = dpi(9f)
        }
    )
    val headingView = title(heading.uppercase(), 13.5f, tint, 0.16f)
    row.addView(headingView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    if (action != null) row.addView(action, LinearLayout.LayoutParams(dpi(40f), dpi(40f)))
    return row
}

/** Sets up the window colours, the piece art and the vibration switch. */
fun Activity.prepareWindow() {
    PieceArt.attach(this)
    com.gambit.chess.gl.Pieces.prepareAll()
    Haptics.enabled = GameStore(this).haptics
    window.statusBarColor = Palette.bg
    window.navigationBarColor = Palette.bg
}

/** Wraps a screen's content in the shared warm backdrop. */
fun Activity.screenRoot(content: View): View {
    val root = FrameLayout(this)
    root.addView(
        BackdropView(this),
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )
    root.addView(
        content,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )
    return root
}

/** A themed confirmation or message dialog that matches the app's walnut and brass. */
fun Context.chessDialog(title: String, message: String): AlertDialog.Builder =
    AlertDialog.Builder(this, R.style.ChessDialog).setTitle(title).setMessage(message)

/** A row of selectable chips; exactly one is selected. */
class ChipRow(
    context: Context,
    labels: List<String>,
    private val onPick: (Int) -> Unit
) : LinearLayout(context) {

    private val views = ArrayList<TextView>()

    var index = 0
        set(value) {
            field = value
            paint()
        }

    /** Text size of the chips: a row of five is set smaller than a row of two. */
    var textSize: Float = 12f
        set(value) {
            field = value
            for (v in views) v.setTextSize(TypedValue.COMPLEX_UNIT_SP, value)
        }

    init {
        orientation = HORIZONTAL
        // Read the size before the loop: inside TextView.apply { } the name textSize
        // would refer to that TextView's own size in pixels, not to this row's setting.
        val size = textSize
        for (i in labels.indices) {
            val chip = TextView(context).apply {
                text = labels[i]
                setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                letterSpacing = 0.04f
                gravity = Gravity.CENTER
                isClickable = true
                setOnClickListener {
                    val changed = index != i
                    index = i
                    if (changed) Motion.pulse(this)
                    onPick(i)
                }
                Motion.press(this)
            }
            val lp = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            lp.rightMargin = context.dpi(7f)
            addView(chip, lp)
            views.add(chip)
        }
        paint()
    }

    private fun paint() {
        for (i in views.indices) {
            val selected = i == index
            views[i].setTextColor(if (selected) Palette.bg else Palette.textDim)
            views[i].background = if (selected) {
                brassFill(12f, stroke = 0, strokeDp = 0f)
            } else {
                panel(12f, Palette.card, Palette.card, Palette.line, 1f)
            }
        }
    }
}

/** Vertically scrolling column used by the secondary screens. */
fun Context.scrollColumn(padH: Float = 16f): Pair<android.widget.ScrollView, LinearLayout> {
    val scroll = android.widget.ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpi(padH), 0, dpi(padH), dpi(28f))
    }
    scroll.addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    return scroll to column
}
