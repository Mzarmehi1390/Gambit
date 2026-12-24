package com.gambit.chess

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.Puzzle
import com.gambit.chess.data.Puzzles
import com.gambit.chess.data.localEpochDay
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dp
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.panel
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.scrollColumn
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.min

/**
 * The past puzzles archive: the daily tactics of the last thirty days, newest first, with
 * a tick on the days that were solved. Tapping a row opens that day's puzzle on the puzzle
 * board in practice mode. Everything here is read from the local log on the device.
 */
class PastPuzzlesActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var list: LinearLayout
    private lateinit var streakNote: TextView
    private var entered = false
    private var resumedOnce = false
    private val rows = ArrayList<View>()
    private val dateFormat = SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        val top = topBar("Past puzzles") { finish() }
        column.addView(
            top,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(6f), dpi(14f), 0)
            }
        )
        streakNote = label("", 10.5f, Palette.textDim, "sans-serif-medium", 0.04f).apply {
            setPadding(dpi(18f), dpi(4f), dpi(18f), dpi(10f))
        }
        column.addView(streakNote, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val (scroll, content) = scrollColumn(16f)
        list = content
        content.setPadding(dpi(16f), dpi(6f), dpi(16f), dpi(28f))
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(screenRoot(column))
        Motion.enter(this, 20L, 50L, 14f, top, streakNote)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (resumedOnce) refresh() else resumedOnce = true
    }

    private fun refresh() {
        val today = localEpochDay()
        val streak = store.puzzleState().activeStreak(today)
        streakNote.text = "Current streak: $streak ${if (streak == 1) "day" else "days"}"
        streakNote.setTextColor(if (streak > 0) Palette.accent else Palette.textDim)

        list.removeAllViews()
        rows.clear()
        val solvedDays = store.solvedPuzzleDays()
        for (offset in 0 until 30) {
            val day = today - offset
            val puzzle = Puzzles.daily(day)
            val row = archiveRow(day, today, puzzle, solvedDays.contains(day))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (offset < 29) lp.bottomMargin = dpi(10f)
            list.addView(row, lp)
            rows.add(row)
        }
        if (!entered) {
            entered = true
            Motion.enter(this, 80L, 32L, 12f, *rows.toTypedArray())
        }
    }

    private fun archiveRow(day: Long, today: Long, puzzle: Puzzle, solved: Boolean): View {
        val date = dateLabel(day, today)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(14f), dpi(12f), dpi(12f), dpi(12f))
            background = panel(18f, Palette.cardHi, Palette.card, Palette.line, 1f)
            isClickable = true
            isFocusable = true
            contentDescription = "$date, ${puzzle.theme}, ${puzzle.goal.label}${if (solved) ", solved" else ""}"
            setOnClickListener {
                startActivity(PuzzlesActivity.archiveIntent(this@PastPuzzlesActivity, day))
            }
        }
        Motion.press(row)

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(title(date, 14.5f, Palette.text, 0.02f))
        texts.addView(
            label("${puzzle.theme} · ${puzzle.goal.label}", 11f, Palette.textDim, "sans-serif", 0.01f).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dpi(4f), 0, 0)
            }
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                it.rightMargin = dpi(10f)
            }
        )
        row.addView(TickBadgeView(this, solved), LinearLayout.LayoutParams(dpi(34f), dpi(34f)))
        return row
    }

    private fun dateLabel(day: Long, today: Long): String {
        val date = dateFormat.format(Date(day * 86_400_000L))
        return when (day) {
            today -> "Today · $date"
            today - 1 -> "Yesterday · $date"
            else -> date
        }
    }
}

/** The archive tick badge: mint with a tick when solved, a quiet ring otherwise. */
private class TickBadgeView(context: Context, private val solved: Boolean) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Path()

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val radius = size / 2f
        if (solved) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(34, 90, 210, 168)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = context.dp(1.2f)
            paint.color = Color.argb(200, 90, 210, 168)
            canvas.drawCircle(cx, cy, radius - paint.strokeWidth / 2f, paint)
            paint.color = Palette.mint
            paint.strokeWidth = context.dp(2f)
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            tick.reset()
            tick.moveTo(cx - radius * 0.36f, cy + radius * 0.02f)
            tick.lineTo(cx - radius * 0.08f, cy + radius * 0.30f)
            tick.lineTo(cx + radius * 0.40f, cy - radius * 0.26f)
            canvas.drawPath(tick, paint)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = context.dp(1.2f)
            paint.color = Color.argb(150, 107, 77, 53)
            canvas.drawCircle(cx, cy, radius - paint.strokeWidth / 2f, paint)
        }
    }
}
