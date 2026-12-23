package com.gambit.chess

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gambit.chess.data.ArchiveDay
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.PuzzleArchive
import com.gambit.chess.data.PuzzleLog
import com.gambit.chess.data.localEpochDay
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.iconView
import com.gambit.chess.ui.label
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The past-puzzle archive: the last thirty days, newest first, each with its date, the
 * puzzle's theme and goal in one line, and a tick on the days that were solved. Tapping
 * a card opens that day's puzzle on the board in practice mode.
 */
class PastPuzzlesActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var list: LinearLayout
    private lateinit var summary: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        column.addView(topBar("Past puzzles") { finish() })

        summary = label("", 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(4f), 0, dpi(10f))
        }
        column.addView(summary)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(24f))
        }
        scroll.addView(
            list,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(screenRoot(column))
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val days = PuzzleArchive.recent(localEpochDay(), store.puzzleDays())
        val solved = days.count { it.solved }
        summary.text = "$solved of the last ${PuzzleLog.DAYS} days solved · kept on this device only"

        list.removeAllViews()
        for (day in days) {
            list.addView(
                card(day),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                    it.topMargin = dpi(6f)
                    it.bottomMargin = dpi(6f)
                }
            )
        }
    }

    private fun card(day: ArchiveDay): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(14f), dpi(18f), dpi(14f))
            background = rounded(
                Palette.card,
                20f,
                if (day.solved) Color.argb(70, 90, 210, 168) else Color.argb(22, 255, 255, 255),
                1f
            )
            isClickable = true
            contentDescription = "Open the puzzle of ${dateText(day)}"
            setOnClickListener { startActivity(PuzzlesActivity.intent(this@PastPuzzlesActivity, day.day)) }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(title(dateText(day), 14.5f, Palette.text, 0.01f))
        if (day.solved) {
            val tick = iconView(R.drawable.ic_check, Palette.mint, 16f)
            tick.contentDescription = "Solved"
            top.addView(tick, LinearLayout.LayoutParams(dpi(16f), dpi(16f)).also { it.leftMargin = dpi(8f) })
        }
        c.addView(top)
        c.addView(
            label("${day.puzzle.theme} · ${day.puzzle.goal.label}", 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
                setPadding(0, dpi(6f), 0, 0)
            }
        )
        return c
    }

    private fun dateText(day: ArchiveDay): String {
        val format = SimpleDateFormat("EEE, d MMM yyyy", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(day.day * 86_400_000L))
    }
}
