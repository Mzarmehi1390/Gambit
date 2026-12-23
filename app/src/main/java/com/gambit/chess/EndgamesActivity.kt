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
import com.gambit.chess.data.EndgameDrill
import com.gambit.chess.data.EndgameProgress
import com.gambit.chess.data.EndgameRules
import com.gambit.chess.data.Endgames
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.Engine
import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv
import com.gambit.chess.game.WHITE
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
 * Endgame drills: king and queen, king and rook or king and pawn against the bare king.
 * The player takes the winning side and the drill counts as done when the mate or the
 * promotion arrives within the move limit on the card. Best results stay on the device.
 */
class EndgamesActivity : Activity() {

    private lateinit var store: GameStore

    private lateinit var listBox: ScrollView
    private lateinit var listColumn: LinearLayout
    private lateinit var drillBox: LinearLayout
    private lateinit var board: BoardView
    private lateinit var statusText: TextView
    private lateinit var hintButton: TextView

    private val state = GameState()
    private var drill: EndgameDrill? = null
    private var playerColor = WHITE
    private var playerMoves = 0
    private var thinking = false
    private var done = false
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        column.addView(topBar("Endgames") { onBack() })

        listBox = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        listColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(24f))
        }
        listBox.addView(
            listColumn,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        column.addView(listBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        drillBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        column.addView(drillBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        board = BoardView(this)
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        board.showCoordinates = store.coordinates
        board.onMove = { move -> onMove(move) }
        drillBox.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        statusText = label("", 11f, Palette.textDim, "sans-serif", 0.01f)
        statusText.setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        statusText.background = rounded(Palette.card, 16f, Color.argb(22, 255, 255, 255), 1f)
        statusText.setLineSpacing(dpi(3f).toFloat(), 1f)
        drillBox.addView(statusText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(10f)
        })

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(8f), 0, 0)
        }
        hintButton = pill("Hint", false)
        hintButton.setOnClickListener { showHint() }
        val restart = pill("Restart", false)
        restart.setOnClickListener {
            val d = drill
            if (d != null) start(d)
        }
        val all = pill("All drills", true)
        all.setOnClickListener { showList() }
        buttons.addView(hintButton, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(restart, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(all, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        drillBox.addView(buttons)

        setContentView(screenRoot(column))
        showList()
    }

    override fun onResume() {
        super.onResume()
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        board.showCoordinates = store.coordinates
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board.refresh()
    }

    override fun onDestroy() {
        generation++
        super.onDestroy()
    }

    private fun onBack() {
        if (drill != null) showList() else finish()
    }

    // ---------------------------------------------------------------- list

    private fun showList() {
        generation++
        thinking = false
        drill = null
        drillBox.visibility = View.GONE
        listBox.visibility = View.VISIBLE

        val best = store.endgameBest()
        listColumn.removeAllViews()
        listColumn.addView(
            label(
                "Play the winning side against the engine. A drill is done when the mate or " +
                    "the promotion arrives within its move limit.",
                10.5f,
                Palette.textDim,
                "sans-serif",
                0.01f
            ).apply {
                setLineSpacing(dpi(3f).toFloat(), 1f)
                setPadding(0, 0, 0, dpi(8f))
            }
        )

        for (d in Endgames.ALL) {
            listColumn.addView(
                card(d, best[d.id]),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                    it.topMargin = dpi(6f)
                    it.bottomMargin = dpi(6f)
                }
            )
        }
    }

    private fun card(d: EndgameDrill, best: Int?): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(16f), dpi(18f), dpi(16f))
            background = rounded(
                Palette.card,
                20f,
                if (best != null) Color.argb(70, 90, 210, 168) else Color.argb(22, 255, 255, 255),
                1f
            )
            isClickable = true
            setOnClickListener { start(d) }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(title(d.name, 15f, Palette.text, 0.01f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(
            label(
                if (best != null) "Best: $best" else "Not solved",
                9f,
                if (best != null) Palette.mint else Palette.accent,
                "sans-serif-medium",
                0.14f
            )
        )
        c.addView(top)
        c.addView(
            label(d.goal, 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
                setLineSpacing(dpi(2f).toFloat(), 1f)
                setPadding(0, dpi(6f), 0, 0)
            }
        )
        return c
    }

    // ---------------------------------------------------------------- drill

    private fun start(d: EndgameDrill) {
        generation++
        thinking = false
        done = false
        playerMoves = 0
        drill = d
        state.setFen(d.fen)
        playerColor = state.side

        board.flipped = playerColor != WHITE
        board.state = state
        board.clearLastMove()
        board.clearHint()
        board.cancelAnimation()
        board.interactive = true
        board.refresh()

        listBox.visibility = View.GONE
        drillBox.visibility = View.VISIBLE
        hintButton.isEnabled = true
        updateStatus("Your move. ${d.goal}.")
    }

    private fun onMove(move: Int) {
        val d = drill ?: return
        if (thinking || done) return
        if (state.side != playerColor) return
        if (!state.isLegal(move)) return

        state.makeMove(move)
        playerMoves++
        board.clearHint()
        board.setLastMove(Mv.from(move), Mv.to(move))
        board.animateMove(Mv.from(move), Mv.to(move))
        board.state = state
        board.refresh()

        if (EndgameRules.finished(state, move)) {
            finishDrill(d)
            return
        }
        if (!state.hasLegalMove()) {
            done = true
            board.interactive = false
            hintButton.isEnabled = false
            updateStatus("Stalemate — the king has no move. Restart to try again.")
            return
        }
        if (playerMoves >= d.limitMoves) {
            done = true
            board.interactive = false
            hintButton.isEnabled = false
            updateStatus("Out of moves after $playerMoves. Restart to try again.")
            return
        }
        engineReply(d)
    }

    private fun finishDrill(d: EndgameDrill) {
        done = true
        board.interactive = false
        hintButton.isEnabled = false
        val updated = EndgameProgress.record(store.endgameBest(), d.id, playerMoves)
        store.saveEndgameBest(updated)
        val best = updated[d.id] ?: playerMoves
        val plural = if (playerMoves == 1) "move" else "moves"
        updateStatus("Done in $playerMoves $plural. Best: $best.")
    }

    private fun engineReply(d: EndgameDrill) {
        if (!state.hasLegalMove()) return
        thinking = true
        board.interactive = false
        hintButton.isEnabled = false
        updateStatus("Engine thinking…")

        val myGeneration = generation
        val snapshot = state.clone()
        Thread {
            val reply = try {
                Engine(Difficulty.MEDIUM).findBestMove(snapshot)
            } catch (t: Throwable) {
                0
            }
            runOnUiThread {
                if (myGeneration != generation) return@runOnUiThread
                thinking = false

                if (reply != 0 && state.isLegal(reply)) {
                    state.makeMove(reply)
                    board.setLastMove(Mv.from(reply), Mv.to(reply))
                    board.animateMove(Mv.from(reply), Mv.to(reply))
                    board.state = state
                    board.refresh()
                }

                if (!state.hasLegalMove()) {
                    done = true
                    board.interactive = false
                    hintButton.isEnabled = false
                    updateStatus(
                        if (state.inCheck(state.side)) {
                            "The engine mated you. Restart to try again."
                        } else {
                            "Stalemate. Restart to try again."
                        }
                    )
                    return@runOnUiThread
                }

                board.interactive = true
                hintButton.isEnabled = true
                board.refresh()
                updateStatus("Move ${playerMoves + 1} of ${d.limitMoves}. ${d.goal}.")
            }
        }.start()
    }

    /**
     * Asks the engine for the best move of the drill position on a worker thread and
     * draws it as the hint arrow on the board. Nothing is played: the drill's moves, its
     * move limit and the best result stay exactly where they were.
     */
    private fun showHint() {
        val d = drill ?: return
        if (thinking || done) return
        if (state.side != playerColor) return
        if (!state.hasLegalMove()) return

        val myGeneration = generation
        val snapshot = state.clone()
        val restore = statusText.text.toString()
        thinking = true
        board.interactive = false
        hintButton.isEnabled = false
        updateStatus("Looking for a hint…")

        Thread {
            val move = try {
                Engine(Difficulty.MEDIUM).findBestMove(snapshot)
            } catch (t: Throwable) {
                0
            }
            runOnUiThread {
                if (myGeneration != generation) return@runOnUiThread
                thinking = false
                board.interactive = true
                hintButton.isEnabled = true
                if (move != 0 && state.isLegal(move)) board.showHint(move)
                updateStatus(restore)
            }
        }.start()
    }

    private fun updateStatus(text: String) {
        statusText.text = text
    }
}
