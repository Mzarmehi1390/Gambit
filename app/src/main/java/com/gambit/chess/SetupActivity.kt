package com.gambit.chess

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.WHITE
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.ChipRow
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.scrollColumn
import com.gambit.chess.ui.sectionLabel
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar

/**
 * The mode screen: who plays, how strong the engine is, which colour and how much time
 * the game gets. Nothing is started until the big button at the bottom is pressed.
 */
class SetupActivity : Activity() {

    private lateinit var store: GameStore

    private var vsComputer = true
    private var difficulty = Difficulty.MEDIUM
    private var white = true
    private var randomColor = false
    private var timeControl: TimeControl = TimeControl.BLITZ

    private lateinit var aiSection: LinearLayout
    private lateinit var difficultyBlurb: TextView
    private lateinit var colorBlurb: TextView
    private lateinit var timeBlurb: TextView
    private lateinit var opponentBlurb: TextView
    private var themeName: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        vsComputer = store.vsComputer
        difficulty = try {
            Difficulty.valueOf(store.difficultyName)
        } catch (t: Throwable) {
            Difficulty.MEDIUM
        }
        white = store.humanColor == WHITE
        timeControl = TimeControl.byKey(store.timeControlKey)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(14f), dpi(18f), dpi(18f))
        }
        val top = topBar("New game") { finish() }
        column.addView(top)

        val (scroll, content) = scrollColumn(18f)
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        content.addView(sectionLabel("OPPONENT"))
        val opponent = ChipRow(this, listOf("Two players", "Computer")) { i ->
            vsComputer = i == 1
            aiSection.visibility = if (vsComputer) View.VISIBLE else View.GONE
            opponentBlurb.text = opponentText()
            persist()
        }
        opponent.index = if (vsComputer) 1 else 0
        content.addView(opponent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(42f)))
        opponentBlurb = label(opponentText(), 10f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(8f), 0, 0)
            setLineSpacing(dpi(2f).toFloat(), 1f)
        }
        content.addView(opponentBlurb)

        aiSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(aiSection)

        aiSection.addView(sectionLabel("DIFFICULTY"))
        val strength = ChipRow(this, listOf("Easy", "Medium", "Hard")) { i ->
            difficulty = when (i) {
                0 -> Difficulty.EASY
                1 -> Difficulty.MEDIUM
                else -> Difficulty.HARD
            }
            difficultyBlurb.text = difficulty.blurb
            persist()
        }
        strength.index = when (difficulty) {
            Difficulty.EASY -> 0
            Difficulty.MEDIUM -> 1
            Difficulty.HARD -> 2
        }
        aiSection.addView(strength, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(42f)))
        difficultyBlurb = label(difficulty.blurb, 10f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(8f), 0, 0)
        }
        aiSection.addView(difficultyBlurb)

        aiSection.addView(sectionLabel("PLAY AS"))
        val side = ChipRow(this, listOf("White", "Black", "Random")) { i ->
            white = i == 0
            randomColor = i == 2
            colorBlurb.text = colorText()
            persist()
        }
        side.index = if (white) 0 else 1
        aiSection.addView(side, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(42f)))
        colorBlurb = label(colorText(), 10f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(8f), 0, 0)
        }
        aiSection.addView(colorBlurb)

        aiSection.visibility = if (vsComputer) View.VISIBLE else View.GONE

        content.addView(sectionLabel("TIME CONTROL"))
        val clock = ChipRow(this, listOf("Bullet", "Blitz", "Rapid", "No clock")) { i ->
            timeControl = TimeControl.ALL[i]
            timeBlurb.text = timeText()
            persist()
        }
        clock.index = TimeControl.ALL.indexOf(timeControl).coerceAtLeast(0)
        content.addView(clock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(42f)))
        timeBlurb = label(timeText(), 10f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(8f), 0, 0)
            setLineSpacing(dpi(2f).toFloat(), 1f)
        }
        content.addView(timeBlurb)

        content.addView(sectionLabel("BOARD"))
        val theme = BoardThemes.byIndex(store.boardTheme)
        val boardRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(16f), dpi(12f), dpi(16f), dpi(12f))
            background = rounded(Palette.card, 18f, Color.argb(22, 255, 255, 255), 1f)
            isClickable = true
            setOnClickListener { startActivity(Intent(this@SetupActivity, SettingsActivity::class.java)) }
        }
        Motion.press(boardRow)
        val themeLabel = label(theme.name, 12.5f, Palette.text, "sans-serif-medium", 0.02f)
        themeName = themeLabel
        boardRow.addView(themeLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        boardRow.addView(label("CHANGE", 9f, Palette.accent, "sans-serif-medium", 0.18f))
        content.addView(boardRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f)))

        val start = pill("START GAME", true).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            letterSpacing = 0.16f
        }
        start.setOnClickListener { startGame() }
        column.addView(
            start,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(54f)).also { it.topMargin = dpi(12f) }
        )

        val blocks = ArrayList<View>()
        blocks.add(top)
        for (i in 0 until content.childCount) blocks.add(content.getChildAt(i))
        blocks.add(start)

        setContentView(screenRoot(column))
        Motion.enter(this, 20L, 38L, 14f, *blocks.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        // The board theme can be changed from the Settings page and back.
        themeName?.text = BoardThemes.byIndex(store.boardTheme).name
    }

    private fun opponentText(): String = if (vsComputer) {
        "You against the engine, at the strength you pick below."
    } else {
        "Pass and play on this device: both sides are yours."
    }

    private fun colorText(): String = if (randomColor) {
        "The colour is drawn when the game starts."
    } else if (white) {
        "You move first."
    } else {
        "The engine opens the game."
    }

    private fun timeText(): String {
        val t = timeControl
        if (!t.timed) return "No clock. Take as long as you like."
        val unit = if (t.baseSeconds >= 120) "minutes" else "minute"
        val minutes = t.baseSeconds / 60
        val inc = if (t.incrementSeconds == 0) {
            "no increment"
        } else {
            "${t.incrementSeconds} seconds added after every move"
        }
        return "$minutes $unit each side, $inc."
    }

    private fun persist() {
        store.vsComputer = vsComputer
        store.difficultyName = difficulty.name
        store.humanColor = if (white) WHITE else BLACK
        store.timeControlKey = timeControl.key
    }

    private fun startGame() {
        persist()
        val color = when {
            !vsComputer -> WHITE
            randomColor -> if (System.currentTimeMillis() % 2 == 0L) WHITE else BLACK
            white -> WHITE
            else -> BLACK
        }
        val intent = Intent(this, GameActivity::class.java).apply {
            putExtra(GameActivity.EXTRA_VS_AI, vsComputer)
            putExtra(GameActivity.EXTRA_DIFFICULTY, difficulty.name)
            putExtra(GameActivity.EXTRA_COLOR, color)
            putExtra(GameActivity.EXTRA_TIME, timeControl.key)
        }
        startActivity(intent)
        finish()
    }
}
