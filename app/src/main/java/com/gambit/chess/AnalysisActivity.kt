package com.gambit.chess

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.Analysis
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.Engine
import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.san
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
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.pill
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.screenRoot
import com.gambit.chess.ui.topBar
import java.util.Locale

/**
 * The analysis board: a free board where both sides can be moved, with the engine's
 * evaluation and its best move for the position in front of the board. Nothing played here
 * is saved as a game.
 */
class AnalysisActivity : Activity() {

    private lateinit var store: GameStore

    private val game = GameState()
    private val moves = ArrayList<Int>()
    private var baseFen = START_FEN

    private var thinking = false
    private var generation = 0
    private var flipped = false

    private lateinit var boardHost: FrameLayout
    private lateinit var board2d: BoardView
    private var board3d: GlBoardView? = null
    private lateinit var board: BoardSurface
    private lateinit var modeButton: IconButton
    private var glAvailable = false
    private var use3d = false

    private lateinit var evalBar: EvalBarView
    private lateinit var bestText: TextView
    private lateinit var evalText: TextView
    private lateinit var cancelButton: TextView
    private lateinit var clearButton: TextView
    private lateinit var markButton: TextView
    private lateinit var actionRow: LinearLayout

    private val marks = BoardMarks()
    private var markMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        glAvailable = GlSupport.available(this)
        use3d = glAvailable && store.board3d
        modeButton = IconButton(this, R.drawable.ic_cube, Palette.text)
        modeButton.contentDescription = "Switch between the 2D and the 3D board"
        modeButton.visibility = if (glAvailable) View.VISIBLE else View.GONE
        modeButton.setOnClickListener { toggleBoard() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(10f))
        }
        column.addView(topBar("Analysis", action = modeButton) { finish() })

        evalBar = EvalBarView(this)
        column.addView(evalBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(30f)))

        board2d = BoardView(this)
        board2d.onMove = { move -> onBoardMove(move) }
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        column.addView(boardHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(10f))
            background = rounded(Palette.card, 18f, Color.argb(22, 255, 255, 255), 1f)
        }
        bestText = label("", 13f, Palette.text, "sans-serif-medium", 0.02f)
        evalText = label("", 10f, Palette.textDim, "sans-serif", 0.01f)
        info.addView(bestText)
        info.addView(evalText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(4f)
        })

        val infoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val fenButton = pill("Paste FEN", false)
        fenButton.setOnClickListener { pasteFen() }
        val copyButton = pill("Copy FEN", false)
        copyButton.setOnClickListener { copyFen() }
        infoRow.addView(fenButton, LinearLayout.LayoutParams(0, dpi(38f), 1f).also { it.rightMargin = dpi(8f) })
        infoRow.addView(copyButton, LinearLayout.LayoutParams(0, dpi(38f), 1f))
        info.addView(infoRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(10f)
        })

        actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        cancelButton = pill("Cancel", false)
        cancelButton.visibility = View.GONE
        cancelButton.setOnClickListener { cancelAnalysis() }
        clearButton = pill("Clear", false)
        clearButton.visibility = View.GONE
        clearButton.setOnClickListener { clearMarks() }
        actionRow.addView(cancelButton, LinearLayout.LayoutParams(0, dpi(38f), 1f))
        actionRow.addView(clearButton, LinearLayout.LayoutParams(0, dpi(38f), 1f))
        info.addView(actionRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(8f)
        })
        column.addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(8f)
        })

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(8f), 0, 0)
        }
        val undo = pill("Undo", false)
        undo.setOnClickListener { undoMove() }
        val flip = pill("Flip", false)
        flip.setOnClickListener { flipBoard() }
        val reset = pill("Reset", true)
        reset.setOnClickListener { resetBoard() }
        markButton = pill("Mark", false)
        markButton.setOnClickListener { toggleMark() }
        buttons.addView(undo, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(flip, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(reset, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(markButton, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        column.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setContentView(screenRoot(column))
        applyBoard()
        val history = intent.getIntArrayExtra(EXTRA_MOVES)
        if (history != null && history.isNotEmpty()) {
            loadMoves(history)
        } else {
            startPosition()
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
        generation++
        super.onDestroy()
    }

    // ---------------------------------------------------------------- board

    /** The cube button: the same 2D/3D choice the game screen uses, kept in the store. */
    private fun toggleBoard() {
        if (!glAvailable) return
        use3d = !use3d
        store.board3d = use3d
        applyBoard()
    }

    /** Shows the 2D or the 3D board with the position on it, without touching the game. */
    private fun applyBoard() {
        if (use3d && glAvailable) {
            val quality = GlSupport.quality(this, store.quality)
            val view = board3d ?: GlBoardView(this, quality, store.quality == QualityRules.AUTO).also { created ->
                created.onMove = { move -> onBoardMove(move) }
                boardHost.addView(
                    created,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
                board3d = created
            }
            view.visibility = View.VISIBLE
            board2d.visibility = View.GONE
            board = view
        } else {
            board3d?.visibility = View.GONE
            board2d.visibility = View.VISIBLE
            board = board2d
        }
        modeButton.setTint(if (use3d && glAvailable) Palette.accent else Palette.text)
        applyBoardStyle()
        board.flipped = flipped
        board.state = game
        board.interactive = true
        if (moves.isEmpty()) {
            board.clearLastMove()
        } else {
            val last = moves[moves.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }
        pushMarks()
        applyMarkMode()
        board.refresh()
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

    /** Turns the board from moving pieces to drawing the player's own notes on it. */
    private fun toggleMark() {
        markMode = !markMode
        styleMarkButton()
        applyMarkMode()
    }

    private fun styleMarkButton() {
        markButton.setTextColor(if (markMode) Palette.bg else Palette.text)
        markButton.background = rounded(
            if (markMode) Palette.accent else Palette.cardHi,
            14f,
            if (markMode) 0 else Palette.line,
            1f
        )
    }

    private fun applyMarkMode() {
        board.setMarkMode(markMode, { sq -> onMarkSquare(sq) }, { a, b -> onMarkArrow(a, b) })
    }

    private fun onMarkSquare(sq: Int) {
        marks.toggleSquare(sq)
        pushMarks()
    }

    private fun onMarkArrow(from: Int, to: Int) {
        marks.toggleArrow(from, to)
        pushMarks()
    }

    /** Hands the marks to whichever board is showing; Clear only shows when there are any. */
    private fun pushMarks() {
        board.setMarks(marks.cellsCopy(), marks.arrowsCopy())
        clearButton.visibility = if (marks.isEmpty()) View.GONE else View.VISIBLE
        syncInfoRow()
    }

    /** Cancel is offered only while the engine is thinking. */
    private fun setCancelVisible(show: Boolean) {
        cancelButton.visibility = if (show) View.VISIBLE else View.GONE
        syncInfoRow()
    }

    /** The Cancel and Clear row shows only when one of them does, with the gap kept tidy. */
    private fun syncInfoRow() {
        val showCancel = cancelButton.visibility == View.VISIBLE
        val showClear = clearButton.visibility == View.VISIBLE
        actionRow.visibility = if (showCancel || showClear) View.VISIBLE else View.GONE
        (cancelButton.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            val margin = if (showClear) dpi(8f) else 0
            if (lp.rightMargin != margin) {
                lp.rightMargin = margin
                cancelButton.layoutParams = lp
            }
        }
    }

    private fun clearMarks() {
        marks.clear()
        pushMarks()
    }

    // ---------------------------------------------------------------- moves

    /**
     * Plays a saved game's moves from the start position, so the board opens on the game's
     * final position and Undo steps back through it. The saved game is only read.
     */
    private fun loadMoves(history: IntArray) {
        game.setupStart()
        baseFen = game.toFen()
        moves.clear()
        for (m in history) {
            if (!game.isLegal(m)) break
            game.makeMove(m)
            moves.add(m)
        }
        board.cancelAnimation()
        board.clearHint()
        if (moves.isEmpty()) {
            board.clearLastMove()
        } else {
            val last = moves[moves.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }
        board.state = game
        board.interactive = true
        board.refresh()
        analyze()
    }

    private fun startPosition() {
        game.setupStart()
        baseFen = game.toFen()
        moves.clear()
        showPosition()
    }

    private fun resetBoard() {
        game.setFen(baseFen)
        moves.clear()
        showPosition()
    }

    private fun flipBoard() {
        flipped = !flipped
        board.flipped = flipped
        board.refresh()
    }

    private fun onBoardMove(move: Int) {
        if (!game.isLegal(move)) return
        generation++
        thinking = false
        setCancelVisible(false)

        game.makeMove(move)
        moves.add(move)
        board.setLastMove(Mv.from(move), Mv.to(move))
        board.animateMove(Mv.from(move), Mv.to(move))
        board.state = game
        board.interactive = true
        board.refresh()
        analyze()
    }

    private fun undoMove() {
        if (moves.isEmpty()) return
        generation++
        thinking = false
        setCancelVisible(false)

        game.unmakeMove()
        moves.removeAt(moves.size - 1)
        if (moves.isEmpty()) {
            board.clearLastMove()
        } else {
            val last = moves[moves.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }
        board.cancelAnimation()
        board.state = game
        board.interactive = true
        board.refresh()
        analyze()
    }

    private fun showPosition() {
        board.cancelAnimation()
        board.clearHint()
        board.clearLastMove()
        board.state = game
        board.interactive = true
        board.refresh()
        analyze()
    }

    /** A pasted FEN becomes the position the analysis starts from and the Reset returns to. */
    private fun pasteFen() {
        val manager = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = manager?.primaryClip?.let { clip ->
            if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(this).toString()
        }?.trim() ?: ""

        if (text.isEmpty()) {
            message("Paste FEN", "The clipboard is empty. Copy a FEN position first, then tap Paste FEN again.")
            return
        }
        val probe = GameState()
        if (!probe.setFen(text)) {
            message("Paste FEN", "That is not a FEN position the board can set up.")
            return
        }
        game.setFen(text)
        baseFen = text
        moves.clear()
        showPosition()
    }

    /**
     * Puts the FEN of the position on the board on the clipboard and says so. The position,
     * the move history and the marks stay exactly as they are.
     */
    private fun copyFen() {
        val manager = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        if (manager == null) {
            message("Copy FEN", "The clipboard is not available on this device.")
            return
        }
        manager.setPrimaryClip(android.content.ClipData.newPlainText("FEN", game.toFen()))
        android.widget.Toast.makeText(this, "FEN copied to the clipboard", android.widget.Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- analysis

    /**
     * Asks the engine for the best move and the evaluation of the position on the board.
     * The search runs on a worker thread; its result is dropped when the position has
     * changed or the analysis was cancelled in the meantime.
     */
    private fun analyze() {
        generation++
        val myGeneration = generation
        val snapshot = game.clone()

        if (!snapshot.hasLegalMove()) {
            thinking = false
            setCancelVisible(false)
            val white = Analysis.staticEval(snapshot)
            showEval(white)
            bestText.text = if (snapshot.inCheck(snapshot.side)) "Checkmate" else "Stalemate"
            return
        }

        thinking = true
        setCancelVisible(true)
        bestText.text = "Thinking…"

        Thread {
            val scored = try {
                Engine(Difficulty.MEDIUM).search(snapshot, SEARCH_DEPTH, SEARCH_BUDGET_MS)
            } catch (t: Throwable) {
                null
            }
            runOnUiThread {
                if (myGeneration != generation) return@runOnUiThread
                thinking = false
                setCancelVisible(false)
                if (scored == null || scored.move == 0) {
                    bestText.text = "No move from the engine"
                    return@runOnUiThread
                }
                val white = if (snapshot.side == WHITE) scored.score else -scored.score
                showEval(white)
                val notation = try {
                    san(snapshot, scored.move)
                } catch (t: Throwable) {
                    ""
                }
                bestText.text = if (notation.isEmpty()) "Best move found" else "Best move: $notation"
            }
        }.start()
    }

    /** Drops the search that is running: its answer is no longer wanted. */
    private fun cancelAnalysis() {
        if (!thinking) return
        generation++
        thinking = false
        setCancelVisible(false)
        bestText.text = "Analysis cancelled"
    }

    private fun showEval(whiteCp: Int) {
        evalBar.percent = Analysis.winPercent(whiteCp)
        evalBar.caption = formatEval(whiteCp)
        evalText.text = "Evaluation ${formatEval(whiteCp)}"
    }

    private fun formatEval(cp: Int): String {
        if (cp >= 50_000) return "#"
        if (cp <= -50_000) return "#"
        return String.format(Locale.US, "%+.1f", cp / 100.0)
    }

    private fun message(heading: String, text: String) {
        AlertDialog.Builder(this)
            .setTitle(heading)
            .setMessage(text)
            .setPositiveButton("Close", null)
            .show()
    }

    companion object {
        const val EXTRA_MOVES = "moves"

        /** Opens the analysis board on a saved game with its moves already played. */
        fun intent(context: android.content.Context, moves: IntArray): Intent =
            Intent(context, AnalysisActivity::class.java).putExtra(EXTRA_MOVES, moves)

        private const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        private const val SEARCH_DEPTH = 3
        private const val SEARCH_BUDGET_MS = 900L
    }
}
