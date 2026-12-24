package com.gambit.chess

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.GameState
import com.gambit.chess.game.WHITE
import com.gambit.chess.gl.GlBoardView
import com.gambit.chess.gl.GlSupport
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.BoardSurface
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.ChipRow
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
import com.gambit.chess.ui.topBar

/**
 * Position setup: paste or type a FEN, preview it on the live board, choose the side to move
 * and whom the player controls, then start a game from exactly that position. The opponent,
 * difficulty and time control follow the choices made on the New game screen.
 */
class PositionSetupActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var boardHost: FrameLayout
    private lateinit var board2d: BoardView
    private var board3d: GlBoardView? = null
    private lateinit var board: BoardSurface
    private lateinit var fenField: EditText
    private lateinit var fenMessage: TextView
    private lateinit var sideChips: ChipRow
    private lateinit var playerChips: ChipRow

    private val position = GameState()
    private var currentFen = ""
    private var playerColor = WHITE
    private var glAvailable = false
    private var use3d = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
        store = GameStore(this)
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        glAvailable = GlSupport.available(this)
        use3d = glAvailable && store.board3d
        playerColor = if (store.humanColor == BLACK) BLACK else WHITE
        currentFen = position.toFen()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(14f))
        }
        val top = topBar("Position setup") { finish() }
        column.addView(
            top,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(14f), dpi(6f), dpi(14f), 0)
            }
        )

        val fenRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fenField = EditText(this).apply {
            setSingleLine(true)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("monospace", Typeface.NORMAL)
            setTextColor(Palette.text)
            setHintTextColor(Palette.textDim)
            hint = "Paste or type a FEN"
            setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
            background = panel(12f, Palette.cardHi, Palette.card, Palette.line, 1f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    applyFen(text.toString())
                    true
                } else {
                    false
                }
            }
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus && text.isNotEmpty()) applyFen(text.toString())
            }
            setText(currentFen)
            setSelection(currentFen.length)
        }
        fenRow.addView(fenField, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        val paste = quietPill("PASTE", Palette.accent).apply {
            contentDescription = "Paste a FEN from the clipboard"
            setOnClickListener { pasteFen() }
        }
        fenRow.addView(
            paste,
            LinearLayout.LayoutParams(dpi(76f), dpi(42f)).also { it.leftMargin = dpi(8f) }
        )
        column.addView(
            fenRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(16f), dpi(6f), dpi(16f), 0)
            }
        )

        fenMessage = label("", 10f, Palette.coral, "sans-serif-medium", 0.01f).apply {
            setPadding(dpi(18f), dpi(5f), dpi(18f), 0)
            visibility = View.GONE
        }
        column.addView(
            fenMessage,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        board2d = BoardView(this).apply {
            interactive = false
            showCoordinates = store.coordinates
            state = position
        }
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        column.addView(
            boardHost,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).also {
                it.setMargins(dpi(10f), dpi(4f), dpi(10f), dpi(4f))
            }
        )

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(18f), dpi(4f), dpi(18f), dpi(5f))
        }
        val sideBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sideBox.addView(label("SIDE TO MOVE", 8.5f, Palette.textDim, "sans-serif-medium", 0.18f))
        sideChips = ChipRow(this, listOf("White", "Black")) { i ->
            position.side = if (i == 0) WHITE else BLACK
            currentFen = position.toFen()
            fenField.setText(currentFen)
            fenField.setSelection(fenField.text.length)
            fenMessage.visibility = View.GONE
            showPosition()
        }
        sideChips.textSize = 11.5f
        sideChips.index = if (position.side == WHITE) 0 else 1
        sideBox.addView(
            sideChips,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(38f)).also {
                it.topMargin = dpi(5f)
            }
        )
        controls.addView(
            sideBox,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                it.rightMargin = dpi(10f)
            }
        )

        val playBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        playBox.addView(label("YOU PLAY", 8.5f, Palette.textDim, "sans-serif-medium", 0.18f))
        playerChips = ChipRow(this, listOf("White", "Black")) { i ->
            playerColor = if (i == 0) WHITE else BLACK
        }
        playerChips.textSize = 11.5f
        playerChips.index = if (playerColor == WHITE) 0 else 1
        playBox.addView(
            playerChips,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(38f)).also {
                it.topMargin = dpi(5f)
            }
        )
        controls.addView(playBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        column.addView(
            controls,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val start = pill("START GAME", true).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            letterSpacing = 0.16f
        }
        start.setOnClickListener { startGame() }
        column.addView(
            start,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(54f)).also {
                it.setMargins(dpi(18f), dpi(10f), dpi(18f), 0)
            }
        )

        setContentView(screenRoot(column))
        Motion.enter(this, 20L, 50L, 14f, top, fenRow, boardHost, controls, start)
        applyBoard()
    }

    override fun onResume() {
        super.onResume()
        val want3d = glAvailable && store.board3d
        if (want3d != use3d) {
            use3d = want3d
            applyBoard()
        } else {
            applyBoardStyle()
            board3d?.onResume()
            showPosition()
        }
    }

    override fun onPause() {
        board3d?.onPause()
        super.onPause()
    }

    private fun applyBoard() {
        val show3d = glAvailable && use3d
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
            board2d.visibility = View.GONE
            board = view
        } else {
            board3d?.visibility = View.GONE
            board2d.visibility = View.VISIBLE
            board2d.alpha = 1f
            board = board2d
        }
        applyBoardStyle()
        showPosition()
    }

    private fun applyBoardStyle() {
        board.theme = BoardThemes.byIndex(store.boardTheme)
        board.boardMaterial = Material.byIndex(store.boardMaterial)
        board2d.showCoordinates = store.coordinates
        PieceArt.material = Material.byIndex(store.pieceMaterial)
        board3d?.pieceMaterial = Material.byIndex(store.pieceMaterial)
    }

    private fun showPosition() {
        board.interactive = false
        board.state = position
        board.refresh()
    }

    private fun pasteFen() {
        val manager = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        val text = manager?.primaryClip?.let { clip ->
            if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(this).toString()
        } ?: ""
        if (text.isBlank()) {
            showFenError("The clipboard is empty.")
            return
        }
        fenField.setText(text.trim())
        fenField.setSelection(fenField.text.length)
        applyFen(text)
    }

    private fun applyFen(raw: String): Boolean {
        val text = raw.trim()
        val problem = fenProblem(text)
        if (problem != null) {
            showFenError(problem)
            return false
        }
        val next = GameState()
        if (!next.setFen(text)) {
            showFenError("That FEN is not a valid position.")
            return false
        }
        position.copyFrom(next)
        currentFen = position.toFen()
        fenField.setText(currentFen)
        fenField.setSelection(fenField.text.length)
        sideChips.index = if (position.side == WHITE) 0 else 1
        fenMessage.visibility = View.GONE
        showPosition()
        return true
    }

    private fun fenProblem(text: String): String? {
        if (text.isEmpty()) return "Paste a FEN first."
        val parts = text.split(Regex("\\s+"))
        if (parts.size < 4) return "A FEN needs at least four fields."
        val ranks = parts[0].split('/')
        if (ranks.size != 8) return "The board needs eight ranks."
        for (rank in ranks) {
            var files = 0
            for (ch in rank) {
                when {
                    ch in '1'..'8' -> files += ch - '0'
                    ch.lowercaseChar() in "pnbrqk" -> files++
                    else -> return "Unknown piece letter '$ch'."
                }
            }
            if (files != 8) return "Each rank must add up to eight squares."
        }
        if (parts[1] != "w" && parts[1] != "b") return "Side to move must be w or b."
        val castling = parts[2]
        if (castling != "-" &&
            (castling.isEmpty() || castling.any { it !in "KQkq" } || castling.toSet().size != castling.length)
        ) {
            return "The castling field is not valid."
        }
        val ep = parts[3]
        if (ep != "-" && (ep.length != 2 || ep[0] !in 'a'..'h' || ep[1] !in '1'..'8')) {
            return "The en passant field is not valid."
        }
        val probe = GameState()
        if (!probe.setFen(text)) return "Each side needs exactly one king."
        return null
    }

    private fun showFenError(message: String) {
        fenMessage.text = message
        fenMessage.setTextColor(Palette.coral)
        fenMessage.visibility = View.VISIBLE
    }

    private fun startGame() {
        if (!applyFen(fenField.text.toString())) return
        val intent = Intent(this, GameActivity::class.java).apply {
            putExtra(GameActivity.EXTRA_VS_AI, store.vsComputer)
            putExtra(GameActivity.EXTRA_DIFFICULTY, store.difficultyName)
            putExtra(GameActivity.EXTRA_COLOR, playerColor)
            putExtra(GameActivity.EXTRA_TIME, store.timeControlKey)
            putExtra(GameActivity.EXTRA_START_FEN, currentFen)
        }
        startActivity(intent)
        finish()
    }
}
