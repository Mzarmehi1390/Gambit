package com.gambit.chess

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.audio.SoundEvent
import com.gambit.chess.audio.Sounds
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.Puzzle
import com.gambit.chess.data.PuzzleProgress
import com.gambit.chess.data.PuzzleRules
import com.gambit.chess.data.Puzzles
import com.gambit.chess.data.localEpochDay
import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv
import com.gambit.chess.gl.GlBoardView
import com.gambit.chess.gl.GlSupport
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.BoardSurface
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Motion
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
    private lateinit var boardHost: FrameLayout
    private lateinit var board2d: BoardView
    private var board3d: GlBoardView? = null
    private lateinit var board: BoardSurface
    private lateinit var modeButton: IconButton
    private var glAvailable = false
    private var use3d = false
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
    private var lastMove = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        Sounds.enabled = store.sound

        glAvailable = GlSupport.available(this)
        use3d = glAvailable && store.board3d
        modeButton = IconButton(this, R.drawable.ic_cube, Palette.text)
        modeButton.contentDescription = "Switch between the 2D and the 3D board"
        modeButton.visibility = if (glAvailable) View.VISIBLE else View.GONE
        modeButton.setOnClickListener { toggleBoard() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        val top = topBar("Puzzles", action = modeButton) { finish() }
        column.addView(top)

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

        board2d = BoardView(this)
        board2d.onMove = { move -> onMove(move) }
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        column.addView(boardHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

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
        Motion.enter(this, 30L, 55L, 14f, top, head, messageText, solutionText, buttons)
        applyBoard()
        load(Puzzles.dailyIndex(localEpochDay()), true)
    }

    /** The cube button: the same 2D/3D choice the game screen uses, kept in the store. */
    private fun toggleBoard() {
        if (!glAvailable) return
        use3d = !use3d
        store.board3d = use3d
        applyBoard()
        Motion.pulse(modeButton)
    }

    /**
     * Shows the 2D or the 3D board and hands it the puzzle position. The puzzle, its
     * misses and its state stay in this activity, so switching never restarts it.
     */
    private fun applyBoard() {
        val show3d = use3d && glAvailable
        if (show3d) {
            val quality = GlSupport.quality(this, store.quality)
            val view = board3d ?: GlBoardView(this, quality, store.quality == QualityRules.AUTO).also { created ->
                created.onMove = { move -> onMove(move) }
                boardHost.addView(
                    created,
                    0,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
                board3d = created
            }
            view.visibility = View.VISIBLE
            board = view
            modeButton.setTint(Palette.accent)
            applyBoardStyle()
            rebindBoard()
            if (board2d.visibility == View.VISIBLE) {
                board2d.interactive = false
                if (board2d.alpha <= 0f) {
                    board2d.visibility = View.GONE
                    board2d.alpha = 1f
                } else {
                    Motion.fade(board2d, 0f) {
                        if (board === view) {
                            board2d.visibility = View.GONE
                            board2d.alpha = 1f
                        }
                    }
                }
            } else {
                board2d.alpha = 1f
            }
        } else {
            val previous = board3d
            val crossFade = previous != null && previous.visibility == View.VISIBLE
            board = board2d
            modeButton.setTint(Palette.text)
            if (board2d.visibility != View.VISIBLE) {
                board2d.alpha = 0f
                board2d.visibility = View.VISIBLE
            }
            applyBoardStyle()
            rebindBoard()
            if (crossFade) {
                Motion.fade(board2d, 1f) {
                    if (board === board2d) previous?.visibility = View.GONE
                }
            } else {
                board2d.alpha = 1f
                previous?.visibility = View.GONE
            }
        }
    }

    /** Hands the palette, the finishes and the piece rendering to the board and the pieces. */
    private fun applyBoardStyle() {
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        board2d.showCoordinates = store.coordinates
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board3d?.pieceMaterial = Material.byIndex(store.pieceMaterial)
    }

    /** Replays the puzzle position onto whichever board is showing. */
    private fun rebindBoard() {
        board.state = state
        board.interactive = !solved && !checking
        if (lastMove >= 0) {
            board.setLastMove(Mv.from(lastMove), Mv.to(lastMove))
        } else {
            board.clearLastMove()
        }
        board.refresh()
    }

    override fun onPause() {
        board3d?.onPause()
        super.onPause()
    }

    private var themeText: TextView? = null

    override fun onResume() {
        super.onResume()
        Sounds.enabled = store.sound
        if (glAvailable && use3d != store.board3d) {
            use3d = store.board3d
            applyBoard()
        } else {
            applyBoardStyle()
            board3d?.onResume()
            board.refresh()
        }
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
        lastMove = -1
        board.state = state
        board.clearLastMove()
        board.clearHint()
        board.cancelAnimation()
        board.interactive = true
        board.refresh()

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
        lastMove = move
        board.setLastMove(Mv.from(move), Mv.to(move))
        board.interactive = false
        board.refresh()
        solutionText.text = "Solution: ${p.solution}"
        messageText.text = "Solved. ${p.theme}: ${p.hint}"
        hintButton.isEnabled = false
        Sounds.play(SoundEvent.PUZZLE_SOLVED)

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
        Sounds.play(SoundEvent.PUZZLE_MISS)
        board.interactive = true
        board.refresh()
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
