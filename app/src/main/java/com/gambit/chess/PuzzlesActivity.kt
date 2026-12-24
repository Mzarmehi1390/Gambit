package com.gambit.chess

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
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
import com.gambit.chess.ui.panel
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.quietPill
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
    private lateinit var overline: TextView
    private lateinit var goalText: TextView
    private lateinit var themeText: TextView
    private lateinit var messageText: TextView
    private lateinit var streakText: TextView
    private lateinit var bestText: TextView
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
    private var archiveDay = -1L
    private var flipped = false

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
            setPadding(0, 0, 0, dpi(12f))
        }
        val top = topBar("Puzzles", action = modeButton) { finish() }
        column.addView(
            top,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(6f), dpi(14f), 0)
            }
        )

        // One bold goal on top, with quiet chips under it for the streak and the best.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(4f), dpi(18f), dpi(8f))
        }
        overline = label("", 9f, Palette.accent, "sans-serif-medium", 0.24f)
        val overlineRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        overlineRow.addView(
            overline,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val past = quietPill("PAST PUZZLES", Palette.textDim).apply {
            contentDescription = "Past puzzles"
            setOnClickListener {
                startActivity(Intent(this@PuzzlesActivity, PastPuzzlesActivity::class.java))
            }
        }
        overlineRow.addView(
            past,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpi(34f))
        )
        header.addView(
            overlineRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        goalText = title("", 26f, Palette.text, 0.01f).apply {
            setPadding(0, dpi(4f), 0, 0)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        header.addView(goalText)
        themeText = label("", 11f, Palette.textDim, "sans-serif", 0.01f).apply {
            setPadding(0, dpi(4f), 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        header.addView(themeText)

        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(10f), 0, 0)
        }
        streakText = statChip()
        bestText = statChip()
        stats.addView(
            streakText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.rightMargin = dpi(6f)
            }
        )
        stats.addView(bestText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        header.addView(stats)
        column.addView(header)

        board2d = BoardView(this)
        board2d.onMove = { move -> onMove(move) }
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        column.addView(boardHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(4f), dpi(16f), 0)
        }
        messageText = label("", 11.5f, Palette.textDim, "sans-serif", 0.01f).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dpi(2.5f).toFloat(), 1f)
        }
        bottom.addView(messageText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        solutionText = label("", 11f, Palette.mint, "sans-serif-medium", 0.02f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpi(4f), 0, 0)
        }
        bottom.addView(solutionText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpi(10f), 0, 0)
        }
        hintButton = quietPill("HINT", Palette.textDim)
        hintButton.setOnClickListener { showHint() }
        val flipButton = quietPill("FLIP", Palette.textDim).apply {
            contentDescription = "Flip board"
            setOnClickListener { toggleFlip(it) }
        }
        val retry = quietPill("RETRY", Palette.textDim)
        retry.setOnClickListener { load(index, daily) }
        val next = pill("ANOTHER", true).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            letterSpacing = 0.14f
        }
        next.setOnClickListener {
            daily = false
            archiveDay = -1L
            load((index + 1) % Puzzles.ALL.size, false)
        }
        buttons.addView(
            hintButton,
            LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(4f) }
        )
        buttons.addView(
            flipButton,
            LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(4f) }
        )
        buttons.addView(
            retry,
            LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) }
        )
        buttons.addView(next, LinearLayout.LayoutParams(0, dpi(46f), 1.5f))
        bottom.addView(buttons)
        column.addView(bottom)

        setContentView(screenRoot(column))
        Motion.enter(this, 30L, 55L, 14f, top, header, messageText, solutionText, buttons)
        applyBoard()
        val practiceDay = intent.getLongExtra(EXTRA_PRACTICE_DAY, -1L)
        if (practiceDay >= 0L) {
            archiveDay = practiceDay
            load(Puzzles.dailyIndex(practiceDay), false)
        } else {
            archiveDay = -1L
            load(Puzzles.dailyIndex(localEpochDay()), true)
        }
    }

    private fun statChip(): TextView = label("", 9.5f, Palette.textDim, "sans-serif-medium", 0.10f).apply {
        setPadding(dpi(10f), dpi(5f), dpi(10f), dpi(5f))
        background = panel(10f, Palette.cardHi, Palette.card, Palette.line, 1f)
    }

    /** Flips the board so the puzzle can be read from the other side. */
    private fun toggleFlip(button: View) {
        flipped = !flipped
        board.flipped = flipped
        board.refresh()
        Motion.pulse(button)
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
        board.flipped = flipped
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
        streakText.setTextColor(if (streak > 0) Palette.accent else Palette.textDim)
        bestText.text = "BEST ${s.best}"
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

        overline.text = if (isDaily) "TODAY'S TACTIC" else "PRACTICE"
        goalText.text = p.goal.label
        themeText.text = p.theme + if (isDaily) " · today's puzzle" else " · practice"
        solutionText.text = ""
        messageText.setTextColor(Palette.textDim)
        messageText.text = if (isDaily) {
            "Find the move for ${sideName()}. Tap a piece and its square."
        } else {
            "Practice position. Find the move for ${sideName()}."
        }
        hintButton.isEnabled = true
        hintButton.alpha = 1f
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
        messageText.setTextColor(Palette.mint)
        messageText.text = "Solved. ${p.theme}: ${p.hint}"
        hintButton.isEnabled = false
        hintButton.alpha = 0.35f
        Sounds.play(SoundEvent.PUZZLE_SOLVED)

        val today = localEpochDay()
        val before = store.puzzleState()
        if (daily) {
            val next = PuzzleProgress.afterSolve(before, today)
            store.savePuzzleState(next)
            store.recordPuzzleDaySolved(today)
        } else if (archiveDay >= 0L) {
            store.recordPuzzleDaySolved(archiveDay)
        }
        paintStreak()
    }

    private fun onMiss() {
        misses++
        Sounds.play(SoundEvent.PUZZLE_MISS)
        board.interactive = true
        board.refresh()
        val p = puzzle ?: return
        messageText.setTextColor(Palette.accent)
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
        messageText.setTextColor(Palette.accent)
        messageText.text = "Hint: ${p.hint}"
    }

    companion object {
        const val EXTRA_PRACTICE_DAY = "practice_day"

        fun archiveIntent(context: Context, day: Long): Intent =
            Intent(context, PuzzlesActivity::class.java).putExtra(EXTRA_PRACTICE_DAY, day)
    }
}
