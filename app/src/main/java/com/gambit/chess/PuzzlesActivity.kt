package com.gambit.chess

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.Puzzle
import com.gambit.chess.data.PuzzleProgress
import com.gambit.chess.data.PuzzleRules
import com.gambit.chess.data.Puzzles
import com.gambit.chess.data.localEpochDay
import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar

/**
 * The daily puzzle: one tactic per local day, a streak that resets when a day is missed,
 * a hint after the first miss and the solution after the second.
 */
class PuzzlesActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var board: BoardView
    private lateinit var goalText: TextView
    private lateinit var messageText: TextView
    private lateinit var streakText: TextView
    private lateinit var hintButton: TextView
    private lateinit var solutionText: TextView

    private val state = GameState()
    private var puzzle: Puzzle? = null
    private var index = 0
    private var daily = true
    private var solved = false
    private var checking = false
    private var misses = 0
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        column.addView(topBar("Puzzles") { finish() })

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpi(4f), 0, dpi(6f))
        }
        val goalBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        goalText = title("", 16f, Palette.text, 0.02f)
        goalText.setPadding(0, 0, 0, dpi(4f))
        goalBox.addView(goalText)
        goalBox.addView(label("", 10f, Palette.textDim, "sans-serif", 0.01f).also { themeText = it })
        head.addView(goalBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        streakText = label("", 10f, Palette.accent, "sans-serif-medium", 0.12f).apply {
            setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
            background = rounded(Color.argb(26, 242, 178, 74), 10f, Color.argb(74, 242, 178, 74), 1f)
        }
        head.addView(streakText)
        column.addView(head)

        board = BoardView(this)
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board.onMove = { move -> onMove(move) }
        column.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        messageText = label("", 11f, Palette.textDim, "sans-serif", 0.01f)
        messageText.setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        messageText.background = rounded(Palette.card, 16f, Color.argb(22, 255, 255, 255), 1f)
        messageText.setLineSpacing(dpi(3f).toFloat(), 1f)
        column.addView(messageText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(10f)
        })

        solutionText = label("", 11f, Palette.mint, "sans-serif-medium", 0.02f)
        solutionText.setPadding(dpi(4f), dpi(8f), dpi(4f), 0)
        column.addView(solutionText)

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(8f), 0, 0)
        }
        hintButton = pill("Hint", false)
        hintButton.setOnClickListener { showHint() }
        val retry = pill("Retry", false)
        retry.setOnClickListener { load(index, daily) }
        val next = pill("Another", true)
        next.setOnClickListener {
            daily = false
            load((index + 1) % Puzzles.ALL.size, false)
        }
        buttons.addView(hintButton, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(retry, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(next, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        column.addView(buttons)

        setContentView(screenRoot(column))
        load(Puzzles.dailyIndex(localEpochDay()), true)
    }

    private var themeText: TextView? = null

    override fun onResume() {
        super.onResume()
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board.invalidate()
        paintStreak()
    }

    private fun paintStreak() {
        val today = localEpochDay()
        val s = store.puzzleState()
        val streak = s.activeStreak(today)
        streakText.text = if (streak > 0) "STREAK $streak" else "NO STREAK"
    }

    private fun load(puzzleIndex: Int, isDaily: Boolean) {
        generation++
        val p = Puzzles.ALL[puzzleIndex]
        index = puzzleIndex
        daily = isDaily
        puzzle = p
        solved = false
        checking = false
        misses = 0

        state.setFen(p.fen)
        board.state = state
        board.clearLastMove()
        board.clearHint()
        board.cancelAnimation()
        board.interactive = true
        board.invalidate()

        goalText.text = p.goal.label
        themeText?.text = p.theme + if (isDaily) " · today's puzzle" else " · practice"
        solutionText.text = ""
        messageText.text = if (isDaily) {
            "Find the move for ${sideName()}. Tap a piece and its square."
        } else {
            "Practice position. Find the move for ${sideName()}."
        }
        hintButton.isEnabled = true
        paintStreak()
    }

    private fun sideName(): String = if (state.side == com.gambit.chess.game.WHITE) "White" else "Black"

    private fun onMove(move: Int) {
        val p = puzzle ?: return
        if (solved || checking) return
        if (!state.isLegal(move)) return

        checking = true
        board.interactive = false
        val myGeneration = generation

        Thread {
            val ok = try {
                PuzzleRules.solved(p.fen, move, p.goal)
            } catch (t: Throwable) {
                false
            }
            runOnUiThread {
                if (myGeneration != generation) return@runOnUiThread
                checking = false
                if (ok) {
                    onSolved(move, p)
                } else {
                    onMiss()
                }
            }
        }.start()
    }

    private fun onSolved(move: Int, p: Puzzle) {
        solved = true
        state.makeMove(move)
        board.setLastMove(Mv.from(move), Mv.to(move))
        board.interactive = false
        board.invalidate()
        solutionText.text = "Solution: ${p.solution}"
        messageText.text = "Solved. ${p.theme}: ${p.hint}"
        hintButton.isEnabled = false

        val today = localEpochDay()
        val before = store.puzzleState()
        if (daily) {
            val next = PuzzleProgress.afterSolve(before, today)
            store.savePuzzleState(next)
        }
        paintStreak()
    }

    private fun onMiss() {
        misses++
        board.interactive = true
        board.invalidate()
        val p = puzzle ?: return
        when {
            misses >= 2 -> {
                messageText.text = "Not that one. Two misses: the solution is below."
                solutionText.text = "Solution: ${p.solution}"
            }
            misses == 1 -> {
                messageText.text = "Not that one. Hint: ${p.hint}"
            }
            else -> messageText.text = "Not that one."
        }
        board.clearHint()
    }

    private fun showHint() {
        val p = puzzle ?: return
        if (solved) return
        messageText.text = "Hint: ${p.hint}"
    }
}
