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
import com.gambit.chess.data.Achievement
import com.gambit.chess.data.GameStore
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The achievements earned on this device, and the ones still locked. */
class AchievementsActivity : Activity() {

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
        column.addView(topBar("Achievements") { finish() })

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
        val earned = store.achievements()
        summary.text = "${earned.size} of ${Achievement.ALL.size} earned · kept on this device only"

        list.removeAllViews()
        for (a in Achievement.ALL) {
            list.addView(
                card(a, earned[a.id]),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                    it.topMargin = dpi(6f)
                    it.bottomMargin = dpi(6f)
                }
            )
        }
    }

    private fun card(a: Achievement, at: Long?): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(16f), dpi(18f), dpi(16f))
            background = rounded(
                Palette.card,
                20f,
                if (at != null) Color.argb(70, 90, 210, 168) else Color.argb(22, 255, 255, 255),
                1f
            )
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            title(a.title, 15f, if (at != null) Palette.text else Palette.textDim, 0.01f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        top.addView(
            label(
                if (at != null) dateText(at) else "LOCKED",
                9f,
                if (at != null) Palette.mint else Palette.textDim,
                "sans-serif-medium",
                0.12f
            )
        )
        c.addView(top)
        c.addView(
            label(a.condition, 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
                setPadding(0, dpi(6f), 0, 0)
                setLineSpacing(dpi(2f).toFloat(), 1f)
            }
        )
        return c
    }

    private fun dateText(time: Long): String =
        SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(time))
}
