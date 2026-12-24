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
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.panel
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.quietPill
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
    private var customMinutes = 5
    private var customIncrement = 0

    private lateinit var aiSection: LinearLayout
    private lateinit var difficultyBlurb: TextView
    private lateinit var colorBlurb: TextView
    private lateinit var timeBlurb: TextView
    private lateinit var opponentBlurb: TextView
    private var themeName: TextView? = null

    private lateinit var customRow: LinearLayout
    private lateinit var customMinutesValue: TextView
    private lateinit var customIncrementValue: TextView
    private lateinit var customMinutesMinus: IconButton
    private lateinit var customMinutesPlus: IconButton
    private lateinit var customIncrementMinus: IconButton
    private lateinit var customIncrementPlus: IconButton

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
        customMinutes = store.customMinutes
        customIncrement = store.customIncrement
        timeControl = TimeControl.byKey(store.timeControlKey)
        if (TimeControl.isCustom(timeControl.key)) {
            customMinutes = (timeControl.baseSeconds / 60)
                .coerceIn(TimeControl.MIN_MINUTES, TimeControl.MAX_MINUTES)
            customIncrement = timeControl.incrementSeconds
                .coerceIn(TimeControl.MIN_INCREMENT, TimeControl.MAX_INCREMENT)
        }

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
        customRow = buildCustomRow()
        val timeOptions = TimeControl.ALL.map { it.label } + "Custom"
        val clock = ChipRow(this, timeOptions) { i ->
            timeControl = if (i < TimeControl.ALL.size) {
                TimeControl.ALL[i]
            } else {
                TimeControl.custom(customMinutes, customIncrement)
            }
            customRow.visibility = if (TimeControl.isCustom(timeControl.key)) View.VISIBLE else View.GONE
            paintCustom()
            timeBlurb.text = timeText()
            persist()
        }
        clock.textSize = 10.5f
        clock.index = if (TimeControl.isCustom(timeControl.key)) {
            TimeControl.ALL.size
        } else {
            TimeControl.ALL.indexOfFirst { it.key == timeControl.key }.coerceAtLeast(0)
        }
        content.addView(clock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(42f)))
        content.addView(
            customRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.topMargin = dpi(10f)
            }
        )
        customRow.visibility = if (TimeControl.isCustom(timeControl.key)) View.VISIBLE else View.GONE
        paintCustom()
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
            background = panel(18f, Palette.cardHi, Palette.card, Palette.lineHi, 1f)
            isClickable = true
            setOnClickListener { startActivity(Intent(this@SetupActivity, SettingsActivity::class.java)) }
        }
        Motion.press(boardRow)
        val themeLabel = label(theme.name, 12.5f, Palette.text, "sans-serif-medium", 0.02f)
        themeName = themeLabel
        boardRow.addView(themeLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        boardRow.addView(label("CHANGE", 9f, Palette.accent, "sans-serif-medium", 0.18f))
        content.addView(boardRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f)))

        val positionEntry = quietPill("SET UP A POSITION", Palette.accent).apply {
            contentDescription = "Set up a position from a FEN"
            setOnClickListener {
                startActivity(Intent(this@SetupActivity, PositionSetupActivity::class.java))
            }
        }
        content.addView(
            positionEntry,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(46f)).also {
                it.topMargin = dpi(4f)
            }
        )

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

    private fun buildCustomRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = panel(16f, Palette.cardHi, Palette.card, Palette.line, 1f)
            setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(10f))
        }
        row.addView(
            buildStepper("MINUTES", true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                it.rightMargin = dpi(10f)
            }
        )
        row.addView(
            buildStepper("INCREMENT", false),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        return row
    }

    private fun buildStepper(caption: String, isMinutes: Boolean): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        box.addView(
            label(caption, 8.5f, Palette.textDim, "sans-serif-medium", 0.18f).apply {
                gravity = Gravity.CENTER
            }
        )
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpi(4f), 0, 0)
        }
        val minus = IconButton(this, R.drawable.ic_minus, Palette.text).apply {
            contentDescription = if (isMinutes) "Fewer minutes" else "Less increment"
            setOnClickListener { adjustCustom(isMinutes, -1) }
        }
        val value = title(
            if (isMinutes) customMinutes.toString() else customIncrement.toString(),
            17f,
            Palette.text,
            0.02f
        ).apply {
            gravity = Gravity.CENTER
            minWidth = dpi(42f)
        }
        val plus = IconButton(this, R.drawable.ic_new, Palette.text).apply {
            contentDescription = if (isMinutes) "More minutes" else "More increment"
            setOnClickListener { adjustCustom(isMinutes, 1) }
        }
        controls.addView(minus, LinearLayout.LayoutParams(dpi(34f), dpi(34f)))
        controls.addView(value, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(plus, LinearLayout.LayoutParams(dpi(34f), dpi(34f)))
        box.addView(
            controls,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        if (isMinutes) {
            customMinutesMinus = minus
            customMinutesPlus = plus
            customMinutesValue = value
        } else {
            customIncrementMinus = minus
            customIncrementPlus = plus
            customIncrementValue = value
        }
        return box
    }

    private fun adjustCustom(isMinutes: Boolean, delta: Int) {
        if (isMinutes) {
            customMinutes = (customMinutes + delta)
                .coerceIn(TimeControl.MIN_MINUTES, TimeControl.MAX_MINUTES)
        } else {
            customIncrement = (customIncrement + delta)
                .coerceIn(TimeControl.MIN_INCREMENT, TimeControl.MAX_INCREMENT)
        }
        if (TimeControl.isCustom(timeControl.key)) {
            timeControl = TimeControl.custom(customMinutes, customIncrement)
        }
        paintCustom()
        if (::timeBlurb.isInitialized) timeBlurb.text = timeText()
        persist()
    }

    private fun paintCustom() {
        if (!::customRow.isInitialized) return
        customMinutesValue.text = customMinutes.toString()
        customIncrementValue.text = customIncrement.toString()
        customMinutesValue.contentDescription = "$customMinutes minutes"
        customIncrementValue.contentDescription = "$customIncrement seconds"
        customMinutesMinus.isEnabled = customMinutes > TimeControl.MIN_MINUTES
        customMinutesPlus.isEnabled = customMinutes < TimeControl.MAX_MINUTES
        customIncrementMinus.isEnabled = customIncrement > TimeControl.MIN_INCREMENT
        customIncrementPlus.isEnabled = customIncrement < TimeControl.MAX_INCREMENT
    }

    private fun timeText(): String {
        val t = timeControl
        if (!t.timed) return "No clock. Take as long as you like."
        val minutes = t.baseSeconds / 60
        val unit = if (minutes == 1) "minute" else "minutes"
        val inc = if (t.incrementSeconds == 0) {
            "no increment"
        } else {
            val sec = if (t.incrementSeconds == 1) "second" else "seconds"
            "${t.incrementSeconds} $sec added after every move"
        }
        return "$minutes $unit each side, $inc."
    }

    private fun persist() {
        store.vsComputer = vsComputer
        store.difficultyName = difficulty.name
        store.humanColor = if (white) WHITE else BLACK
        store.timeControlKey = timeControl.key
        store.customMinutes = customMinutes
        store.customIncrement = customIncrement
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
