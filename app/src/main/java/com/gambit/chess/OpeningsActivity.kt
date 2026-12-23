package com.gambit.chess

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gambit.chess.data.Achievements
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.Opening
import com.gambit.chess.data.OpeningProgress
import com.gambit.chess.data.OpeningTrainer
import com.gambit.chess.data.Openings
import com.gambit.chess.game.Mv
import com.gambit.chess.game.san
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
import com.gambit.chess.ui.sectionLabel
import com.gambit.chess.ui.title
import com.gambit.chess.ui.topBar

/**
 * The opening trainer: the app plays the opponent's side from the book and the player has
 * to find their own moves. Leaving the book is reported with the move that was expected.
 */
class OpeningsActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var listBox: ScrollView
    private lateinit var trainBox: LinearLayout
    private lateinit var board: BoardView
    private lateinit var heading: TextView
    private lateinit var noteText: TextView
    private lateinit var movesText: TextView
    private lateinit var banner: TextView

    private var trainer: OpeningTrainer? = null
    private val played = ArrayList<String>()
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(12f))
        }
        column.addView(topBar("Openings") { onBack() })

        listBox = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        column.addView(listBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        trainBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        column.addView(trainBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        heading = title("", 15f, Palette.text, 0.02f)
        heading.setPadding(0, dpi(4f), 0, dpi(2f))
        noteText = label("", 10.5f, Palette.textDim, "sans-serif", 0.01f)
        noteText.setLineSpacing(dpi(2f).toFloat(), 1f)
        banner = label("", 11f, Palette.accent, "sans-serif-medium", 0.02f)
        banner.setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
        banner.setLineSpacing(dpi(2f).toFloat(), 1f)

        trainBox.addView(heading)
        trainBox.addView(noteText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.bottomMargin = dpi(8f)
        })

        board = BoardView(this)
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        board.showCoordinates = store.coordinates
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board.onMove = { move -> onPlayerMove(move) }
        trainBox.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        movesText = label("", 10.5f, Palette.textDim, "monospace", 0.02f)
        movesText.setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(8f))
        movesText.background = rounded(Palette.card, 12f)
        movesText.setLineSpacing(dpi(3f).toFloat(), 1f)
        trainBox.addView(movesText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(8f)
        })

        trainBox.addView(banner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(6f)
        })

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(8f), 0, 0)
        }
        val retry = pill("Restart line", false)
        retry.setOnClickListener {
            val current = trainer
            if (current != null) start(current.opening)
        }
        val back = pill("All openings", true)
        back.setOnClickListener { showList() }
        buttons.addView(retry, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(back, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        trainBox.addView(buttons)

        setContentView(screenRoot(column))
        showList()
    }

    override fun onResume() {
        super.onResume()
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        board.showCoordinates = store.coordinates
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board.invalidate()
    }

    override fun onDestroy() {
        generation++
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun onBack() {
        if (trainBox.visibility == View.VISIBLE) showList() else finish()
    }

    // ---------------------------------------------------------------- list

    private fun showList() {
        generation++
        handler.removeCallbacksAndMessages(null)
        trainer = null
        trainBox.visibility = View.GONE
        listBox.visibility = View.VISIBLE

        val progress = store.openingProgress()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(24f))
        }
        listBox.removeAllViews()
        listBox.addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        column.addView(
            label("Pick a line. The app plays the other side; you find your own moves, and the line is marked out of theory the moment you leave it.", 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
                setLineSpacing(dpi(3f).toFloat(), 1f)
                setPadding(0, 0, 0, dpi(8f))
            }
        )

        for (opening in Openings.ALL) {
            column.addView(card(opening, progress), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.topMargin = dpi(6f)
                it.bottomMargin = dpi(6f)
            })
        }
    }

    private fun card(opening: Opening, progress: Map<String, Int>): View {
        val playerMoves = opening.moves.indices.count { (it % 2 == 0) == opening.trainWhite }
        val known = (progress[opening.id] ?: 0).coerceAtMost(playerMoves)
        val done = OpeningProgress.learned(progress, opening)

        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(18f), dpi(16f), dpi(18f), dpi(16f))
            background = rounded(Palette.card, 20f, if (done) Color.argb(70, 90, 210, 168) else Color.argb(22, 255, 255, 255), 1f)
            isClickable = true
            setOnClickListener { start(opening) }
        }

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(title(opening.name, 15f, Palette.text, 0.01f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(
            label(if (done) "LEARNED" else "$known / $playerMoves", 9f, if (done) Palette.mint else Palette.accent, "sans-serif-medium", 0.14f)
        )
        c.addView(top)
        c.addView(
            label(opening.idea, 10.5f, Palette.textDim, "sans-serif", 0.01f).apply {
                setLineSpacing(dpi(2f).toFloat(), 1f)
                setPadding(0, dpi(6f), 0, 0)
            }
        )
        c.addView(
            label(
                (if (opening.trainWhite) "You play White" else "You play Black") + " · " + opening.moves.size + " moves",
                9.5f,
                Palette.textDim,
                "sans-serif-medium",
                0.08f
            ).also { it.setPadding(0, dpi(8f), 0, 0) }
        )
        return c
    }

    // ---------------------------------------------------------------- training

    private fun start(opening: Opening) {
        generation++
        handler.removeCallbacksAndMessages(null)
        trainer = OpeningTrainer(opening)
        played.clear()
        board.state = trainer!!.state
        board.flipped = !opening.trainWhite
        board.clearLastMove()
        board.clearHint()
        board.cancelAnimation()
        board.invalidate()

        listBox.visibility = View.GONE
        trainBox.visibility = View.VISIBLE
        banner.text = ""
        banner.visibility = View.GONE
        refresh()
        advance()
    }

    private fun refresh() {
        val t = trainer ?: return
        heading.text = t.opening.name
        board.state = t.state
        val inBook = t.inBook
        board.interactive = !t.finished && t.playerTurn
        movesText.text = if (played.isEmpty()) "No moves yet" else numberedMoves()
        if (!t.lastCorrect && t.outOfTheory && t.missed != null) {
            banner.visibility = View.VISIBLE
            banner.text = "Out of theory — the book plays ${t.missed}."
            banner.setTextColor(Palette.coral)
        } else if (t.finished && !t.outOfTheory && inBook.not()) {
            banner.visibility = View.VISIBLE
            banner.text = "Line complete: ${t.correct} of ${playerMoves(t.opening)} moves from the book."
            banner.setTextColor(Palette.mint)
        } else {
            banner.visibility = View.GONE
        }

        if (inBook) {
            val note = t.opening.notes.getOrNull((t.ply - 1).coerceAtLeast(0))
            noteText.text = when {
                played.isEmpty() -> t.opening.idea
                note != null && t.ply > 0 -> note
                else -> t.opening.idea
            }
        }
        board.invalidate()
    }

    private fun playerMoves(opening: Opening): Int =
        opening.moves.indices.count { (it % 2 == 0) == opening.trainWhite }

    private fun numberedMoves(): String {
        val sb = StringBuilder()
        var i = 0
        var n = 1
        while (i < played.size) {
            sb.append(n).append(". ").append(played[i])
            i++
            if (i < played.size) {
                sb.append(' ').append(played[i])
                i++
            }
            sb.append("   ")
            n++
        }
        return sb.toString().trim()
    }

    private fun onPlayerMove(move: Int) {
        val t = trainer ?: return
        if (!t.playerTurn || t.finished) return
        if (!t.state.isLegal(move)) return

        val notation = san(t.state, move)
        val wasBook = t.playerMove(move)
        played.add(notation)

        board.setLastMove(Mv.from(move), Mv.to(move))
        board.animateMove(Mv.from(move), Mv.to(move))
        board.clearHint()

        val progress = store.openingProgress()
        val updated = OpeningProgress.record(progress, t.opening.id, t.correct)
        store.saveOpeningProgress(updated)
        store.awardAchievements(Achievements.fromOpenings(updated))

        refresh()
        if (wasBook) advance()
    }

    private fun advance() {
        val t = trainer ?: return
        if (t.finished || t.playerTurn) return
        val myGeneration = generation
        handler.postDelayed({
            val tr = trainer ?: return@postDelayed
            if (myGeneration != generation) return@postDelayed
            if (tr.finished || tr.playerTurn) return@postDelayed
            val expected = tr.expectedMove() ?: return@postDelayed
            val notation = san(tr.state, expected)
            val m = tr.opponentMove()
            if (m == 0) return@postDelayed
            played.add(notation)
            board.setLastMove(Mv.from(m), Mv.to(m))
            board.animateMove(Mv.from(m), Mv.to(m))
            refresh()
            advance()
        }, OPPONENT_DELAY_MS)
    }

    companion object {
        private const val OPPONENT_DELAY_MS = 420L
    }
}
