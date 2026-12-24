package com.gambit.chess

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.Analysis
import com.gambit.chess.game.GameReview
import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv
import com.gambit.chess.game.ReviewedMove
import com.gambit.chess.game.Verdict
import com.gambit.chess.gl.GlBoardView
import com.gambit.chess.gl.GlSupport
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.BoardMarks
import com.gambit.chess.ui.BoardSurface
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.EvalBarView
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.brassFill
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.emptyState
import com.gambit.chess.ui.label
import com.gambit.chess.ui.panel
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.quietPill
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar
import java.util.Locale

/**
 * Game review: every position of a finished game, with the evaluation, the engine's best
 * move and a verdict for the move that was played. Runs on a worker thread with a cancel
 * button, so the screen never blocks while the positions are analysed.
 */
class ReviewActivity : Activity() {

    private lateinit var store: GameStore

    private lateinit var boardHost: FrameLayout
    private lateinit var board2d: BoardView
    private var board3d: GlBoardView? = null
    private lateinit var board: BoardSurface
    private lateinit var modeButton: IconButton
    private var glAvailable = false
    private var use3d = false

    private lateinit var evalBar: EvalBarView
    private lateinit var verdictBadge: TextView
    private lateinit var moveTitle: TextView
    private lateinit var detailText: TextView
    private lateinit var accuracyText: TextView
    private lateinit var plyText: TextView
    private lateinit var markButton: TextView
    private lateinit var bestButton: TextView
    private lateinit var chips: LinearLayout
    private lateinit var chipScroll: HorizontalScrollView
    private lateinit var progressBox: LinearLayout
    private lateinit var progressText: TextView
    private lateinit var contentBox: LinearLayout
    private lateinit var infoBox: View
    private lateinit var navRow: View

    private var moves: IntArray = intArrayOf()
    private var startFen: String = ""
    private var review: GameReview? = null
    private var states: List<GameState> = emptyList()
    private var ply = 0
    private var running = false
    private var cancelled = false
    private var markMode = false
    private var bestMode = false
    private var flipped = false
    private val marksByPly = HashMap<Int, BoardMarks>()
    private val bestComputed = HashMap<Int, Int>()
    private val bestPending = HashSet<Int>()
    private val chipViews = ArrayList<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        moves = intent.getIntArrayExtra(EXTRA_MOVES) ?: intArrayOf()
        startFen = cleanFen(intent.getStringExtra(EXTRA_START_FEN))

        glAvailable = GlSupport.available(this)
        use3d = glAvailable && store.board3d
        modeButton = IconButton(this, R.drawable.ic_cube, Palette.text)
        modeButton.contentDescription = "Switch between the 2D and the 3D board"
        modeButton.visibility = if (glAvailable) View.VISIBLE else View.GONE
        modeButton.setOnClickListener { toggleBoard() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(4f))
        }
        val top = topBar("Review", action = modeButton) { finish() }
        column.addView(
            top,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(6f), dpi(14f), 0)
            }
        )

        progressBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpi(26f), 0, dpi(26f), 0)
        }
        progressBox.addView(title("ANALYSING", 24f, Palette.text, 0.16f))
        progressText = label("", 11.5f, Palette.textDim, "sans-serif", 0.02f).apply { gravity = Gravity.CENTER }
        progressBox.addView(
            progressText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.topMargin = dpi(10f)
                it.bottomMargin = dpi(18f)
            }
        )
        val cancel = quietPill("CANCEL", Palette.textDim)
        cancel.setOnClickListener {
            cancelled = true
            finish()
        }
        progressBox.addView(cancel, LinearLayout.LayoutParams(dpi(140f), dpi(44f)))
        column.addView(progressBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        contentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        column.addView(contentBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // The story runs down the screen: score, verdict, position, moves, controls.
        evalBar = EvalBarView(this)
        contentBox.addView(
            evalBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(32f)).also {
                it.setMargins(dpi(16f), dpi(4f), dpi(16f), 0)
            }
        )

        accuracyText = label("", 9.5f, Palette.textDim, "sans-serif-medium", 0.16f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpi(6f), 0, dpi(2f))
        }
        contentBox.addView(accuracyText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
            background = panel(18f, Palette.cardHi, Palette.card, Palette.line, 1f)
        }
        val verdictRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        verdictBadge = label("", 9.5f, Palette.accent, "sans-serif-black", 0.16f).apply {
            gravity = Gravity.CENTER
            setPadding(dpi(9f), dpi(5f), dpi(9f), dpi(5f))
        }
        verdictRow.addView(verdictBadge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        moveTitle = title("", 20f, Palette.text, 0.01f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        verdictRow.addView(
            moveTitle,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.leftMargin = dpi(10f) }
        )
        info.addView(verdictRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        detailText = label("", 11f, Palette.textDim, "sans-serif", 0.01f).apply {
            setLineSpacing(dpi(2.5f).toFloat(), 1f)
            setPadding(0, dpi(8f), 0, 0)
        }
        info.addView(detailText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        contentBox.addView(
            info,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(4f), dpi(14f), dpi(4f))
            }
        )
        infoBox = info

        board2d = BoardView(this)
        board2d.interactive = false
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        contentBox.addView(boardHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dpi(10f), 0, dpi(10f), 0)
        }
        chipScroll.addView(
            chips,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        contentBox.addView(chipScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(58f)))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(16f), dpi(2f), dpi(16f), dpi(4f))
        }
        val prev = IconButton(this, R.drawable.ic_prev, Palette.text)
        prev.contentDescription = "Previous move"
        prev.setOnClickListener { showPly(ply - 1) }
        val next = IconButton(this, R.drawable.ic_next, Palette.text)
        next.contentDescription = "Next move"
        next.setOnClickListener { showPly(ply + 1) }
        markButton = pill("Mark", false).apply {
            contentDescription = "Mark squares and arrows"
            setOnClickListener { toggleMark() }
        }
        bestButton = pill("Best", false).apply {
            contentDescription = "Show the engine's best move"
            setOnClickListener { toggleBest() }
        }
        val flipButton = IconButton(this, R.drawable.ic_flip, Palette.text)
        flipButton.contentDescription = "Flip board"
        flipButton.setOnClickListener { toggleFlip(flipButton) }
        plyText = label("", 11f, Palette.textDim, "monospace", 0.06f).apply { gravity = Gravity.CENTER }
        nav.addView(prev, LinearLayout.LayoutParams(dpi(44f), dpi(44f)))
        nav.addView(plyText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(
            markButton,
            LinearLayout.LayoutParams(dpi(64f), dpi(38f)).also {
                it.rightMargin = dpi(6f)
            }
        )
        nav.addView(
            bestButton,
            LinearLayout.LayoutParams(dpi(64f), dpi(38f)).also {
                it.rightMargin = dpi(6f)
            }
        )
        nav.addView(flipButton, LinearLayout.LayoutParams(dpi(44f), dpi(44f)))
        nav.addView(next, LinearLayout.LayoutParams(dpi(44f), dpi(44f)))
        contentBox.addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        navRow = nav

        setContentView(screenRoot(column))
        Motion.enter(this, 30L, 60L, 14f, top, progressBox)
        applyBoard()
        startReview()
    }

    /** Flips the board so the position can be read from the other side. */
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
     * Shows the 2D or the 3D board. Whichever is showing gets the position of the current
     * ply, so switching in the middle of a review never moves it.
     */
    private fun applyBoard() {
        val show3d = use3d && glAvailable
        if (show3d) {
            val quality = GlSupport.quality(this, store.quality)
            val view = board3d ?: GlBoardView(this, quality, store.quality == QualityRules.AUTO).also { created ->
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
            applyMarkMode()
            pushMarks()
            board.interactive = false
            board.flipped = flipped
            if (review != null) showPly(ply) else board.refresh()
            if (board2d.visibility == View.VISIBLE) {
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
            applyMarkMode()
            pushMarks()
            board.interactive = false
            board.flipped = flipped
            if (review != null) showPly(ply) else board.refresh()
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

    // ---------------------------------------------------------------- marks

    /** Turns the board from stepping through the game to drawing notes on this position. */
    private fun toggleMark() {
        markMode = !markMode
        styleMarkButton()
        applyMarkMode()
        Motion.pulse(markButton)
    }

    private fun styleMarkButton() {
        styleToggleButton(
            markButton,
            markMode,
            "Stop marking",
            "Mark squares and arrows"
        )
    }

    private fun styleToggleButton(button: TextView, active: Boolean, onDesc: String, offDesc: String) {
        button.setTextColor(if (active) Palette.bg else Palette.text)
        button.background = if (active) {
            brassFill(14f)
        } else {
            panel(14f, Palette.cardHi, Palette.card, Palette.lineHi, 1f)
        }
        button.contentDescription = if (active) onDesc else offDesc
    }

    private fun toggleBest() {
        bestMode = !bestMode
        styleBestButton()
        updateBest()
        Motion.pulse(bestButton)
    }

    private fun styleBestButton() {
        styleToggleButton(
            bestButton,
            bestMode,
            "Hide the engine's best move",
            "Show the engine's best move"
        )
    }

    /**
     * Shows the engine's best move for the position on the board. The review already has
     * the best move for every position before a played move, so those come straight from
     * it; the final position is asked to the engine off the main thread. The overlay is
     * always separate from the player's marks and never changes the review.
     */
    private fun updateBest() {
        if (!bestMode) {
            board.setBestMove(-1, -1)
            return
        }
        val r = review
        val state = states.getOrNull(ply + 1)
        if (r == null || state == null) {
            board.setBestMove(-1, -1)
            return
        }
        val atPly = ply
        val best = if (atPly + 1 < r.moves.size) r.moves[atPly + 1].bestMove else bestComputed[atPly]
        if (best != null) {
            applyBestMove(best, state)
            return
        }
        board.setBestMove(-1, -1)
        if (!bestPending.add(atPly)) return
        val snapshot = state.clone()
        Thread {
            val found = Analysis.bestMove(snapshot)
            runOnUiThread {
                bestPending.remove(atPly)
                if (cancelled || isFinishing || isDestroyed) return@runOnUiThread
                bestComputed[atPly] = found
                if (!bestMode || ply != atPly || review == null) return@runOnUiThread
                val current = states.getOrNull(ply + 1) ?: return@runOnUiThread
                applyBestMove(found, current)
            }
        }.start()
    }

    private fun applyBestMove(move: Int, state: GameState) {
        val from = Mv.from(move)
        val to = Mv.to(move)
        if (move == 0 || from !in 0..63 || to !in 0..63 || from == to || !state.isLegal(move)) {
            board.setBestMove(-1, -1)
        } else {
            board.setBestMove(from, to)
        }
    }

    private fun applyMarkMode() {
        board.setMarkMode(markMode, { sq -> onMarkSquare(sq) }, { a, b -> onMarkArrow(a, b) })
    }

    private fun onMarkSquare(sq: Int) {
        marksAt(ply).toggleSquare(sq)
        pushMarks()
    }

    private fun onMarkArrow(from: Int, to: Int) {
        marksAt(ply).toggleArrow(from, to)
        pushMarks()
    }

    private fun marksAt(position: Int): BoardMarks = marksByPly.getOrPut(position) { BoardMarks() }

    /** Hands the notes of the current position to whichever board is showing. */
    private fun pushMarks() {
        val marks = marksByPly[ply]
        if (marks == null) {
            board.setMarks(NO_CELLS, NO_ARROWS)
        } else {
            board.setMarks(marks.cellsCopy(), marks.arrowsCopy())
        }
    }

    override fun onPause() {
        board3d?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (glAvailable && use3d != store.board3d) {
            use3d = store.board3d
            applyBoard()
            return
        }
        applyBoardStyle()
        board3d?.onResume()
        board.refresh()
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    // ---------------------------------------------------------------- review

    private fun startReview() {
        if (moves.isEmpty()) {
            progressBox.removeAllViews()
            val empty = emptyState(R.drawable.ic_cube, "Nothing to review", "This game has no moves yet.")
            progressBox.addView(
                empty,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            Motion.enter(this, 40L, 0L, 14f, empty)
            return
        }
        running = true
        cancelled = false
        progressText.text = "Analysing move 0 of ${moves.size}"

        val list = moves.toList()
        Thread {
            val result = Analysis.review(
                moves = list,
                progress = { done ->
                    runOnUiThread {
                        if (running) progressText.text = "Analysing move $done of ${moves.size}"
                    }
                },
                cancelled = { cancelled },
                startFen = startFen
            )
            runOnUiThread {
                if (cancelled || isFinishing) return@runOnUiThread
                running = false
                if (result == null) {
                    progressText.text = "Review cancelled."
                    return@runOnUiThread
                }
                show(result)
            }
        }.start()
    }

    private fun show(result: GameReview) {
        review = result
        states = buildStates()

        progressBox.visibility = View.GONE
        contentBox.visibility = View.VISIBLE
        Motion.enter(this, 0L, 50L, 14f, evalBar, accuracyText, infoBox, chipScroll, navRow)

        accuracyText.text = "WHITE ${result.accuracy(true)}%   ·   BLACK ${result.accuracy(false)}%"
        chips.removeAllViews()
        chipViews.clear()
        for (m in result.moves) {
            val chip = moveChip(m)
            chips.addView(chip)
            chipViews.add(chip)
        }
        showPly(result.moves.size - 1)
    }

    private fun buildStates(): List<GameState> {
        val list = ArrayList<GameState>(moves.size + 1)
        val state = GameState()
        if (startFen.isNotEmpty()) state.setFen(startFen)
        list.add(state.clone())
        for (m in moves) {
            if (!state.isLegal(m)) break
            state.makeMove(m)
            list.add(state.clone())
        }
        return list
    }

    private fun cleanFen(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        val probe = GameState()
        return if (probe.setFen(text)) probe.toFen() else ""
    }

    private fun moveChip(m: ReviewedMove): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpi(10f), dpi(8f), dpi(10f), dpi(8f))
            isClickable = true
            setOnClickListener { showPly(m.ply) }
        }
        Motion.press(c)
        c.addView(label(if (m.isWhiteMove) "${m.moveNumber}." else "…", 8.5f, Palette.textDim, "sans-serif-medium", 0.04f))
        c.addView(title(m.san, 13.5f, Palette.text, 0.01f))
        c.addView(
            View(this).apply { background = rounded(verdictColor(m.verdict), 4f) },
            LinearLayout.LayoutParams(dpi(24f), dpi(3f)).also { it.topMargin = dpi(5f) }
        )
        return c
    }

    private fun showPly(index: Int) {
        val r = review ?: return
        if (r.moves.isEmpty()) return
        val target = index.coerceIn(0, r.moves.size - 1)
        val changed = target != ply
        ply = target
        val m = r.moves[target]
        val state = states.getOrNull(target + 1) ?: states.lastOrNull() ?: return

        board.state = state
        val last = moves.getOrNull(target) ?: 0
        if (last != 0) board.setLastMove(Mv.from(last), Mv.to(last))
        pushMarks()
        updateBest()
        board.refresh()

        evalBar.percent = Analysis.winPercent(m.evalAfter)
        evalBar.caption = formatEval(m.evalAfter)

        val color = verdictColor(m.verdict)
        verdictBadge.text = m.verdict.label.uppercase(Locale.US)
        verdictBadge.setTextColor(color)
        verdictBadge.background = rounded(
            Color.argb(34, Color.red(color), Color.green(color), Color.blue(color)),
            9f,
            Color.argb(130, Color.red(color), Color.green(color), Color.blue(color)),
            1f
        )
        moveTitle.text = moveLabel(m)
        detailText.text = if (m.verdict == Verdict.BEST) {
            "The engine's choice. Evaluation ${formatEval(m.evalBefore)} → ${formatEval(m.evalAfter)}"
        } else {
            "Best was ${m.bestSan}. Evaluation ${formatEval(m.evalBefore)} → ${formatEval(m.evalAfter)}"
        }

        plyText.text = "${target + 1} / ${r.moves.size}"
        for (i in chipViews.indices) {
            val selected = i == target
            chipViews[i].background = if (selected) {
                panel(12f, Palette.cardHi, Palette.card, Palette.accent, 1f)
            } else {
                rounded(0, 12f)
            }
        }
        if (changed) {
            Motion.pulse(verdictBadge)
            chipViews.getOrNull(target)?.let { Motion.pulse(it) }
        }
        chipScroll.post {
            val view = chipViews.getOrNull(target) ?: return@post
            chipScroll.smoothScrollTo((view.left - chipScroll.width / 2 + view.width / 2).coerceAtLeast(0), 0)
        }
    }

    private fun moveLabel(m: ReviewedMove): String =
        if (m.isWhiteMove) "${m.moveNumber}. ${m.san}" else "… ${m.san}"

    private fun verdictColor(v: Verdict): Int = when (v) {
        Verdict.BEST -> Palette.mint
        Verdict.GOOD -> Color.parseColor("#C8B79A")
        Verdict.INACCURACY -> Palette.accent
        Verdict.MISTAKE -> Color.parseColor("#E39A4F")
        Verdict.BLUNDER -> Palette.coral
    }

    private fun formatEval(cp: Int): String {
        if (cp >= 50_000) return "#"
        if (cp <= -50_000) return "#"
        return String.format(Locale.US, "%+.1f", cp / 100.0)
    }

    companion object {
        const val EXTRA_MOVES = "moves"
        const val EXTRA_START_FEN = "start_fen"

        private val NO_CELLS = IntArray(64)
        private val NO_ARROWS = IntArray(0)

        fun intent(context: android.content.Context, moves: IntArray, startFen: String = ""): Intent =
            Intent(context, ReviewActivity::class.java)
                .putExtra(EXTRA_MOVES, moves)
                .putExtra(EXTRA_START_FEN, startFen)
    }
}
