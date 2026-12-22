package com.gambit.chess

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.game.BISHOP
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.Engine
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import com.gambit.chess.game.TYPE_VALUES
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.colorOf
import com.gambit.chess.game.san
import com.gambit.chess.game.typeOf
import com.gambit.chess.ui.AvatarView
import com.gambit.chess.ui.BackdropView
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.CapturedRow
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.label
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.title

private enum class Mode { TWO_PLAYERS, VS_AI }

class MainActivity : Activity() {

    private val game = GameState()
    private val sanHistory = ArrayList<String>()
    private val moveHistory = ArrayList<Int>()
    private val keyHistory = ArrayList<Long>()

    private var mode = Mode.VS_AI
    private var humanColor = WHITE
    private var difficulty = Difficulty.MEDIUM
    private var thinking = false
    private var gameOver = false
    private var generation = 0
    private var flipped = false
    private var resultTag = "*"

    private lateinit var board: BoardView
    private lateinit var statusText: TextView
    private lateinit var modeChip: TextView
    private lateinit var moveScroll: HorizontalScrollView
    private lateinit var moveText: TextView

    private lateinit var topAvatar: AvatarView
    private lateinit var topName: TextView
    private lateinit var topSub: TextView
    private lateinit var topCaptured: CapturedRow

    private lateinit var bottomAvatar: AvatarView
    private lateinit var bottomName: TextView
    private lateinit var bottomSub: TextView
    private lateinit var bottomCaptured: CapturedRow

    private lateinit var undoButton: IconButton
    private lateinit var hintButton: IconButton

    private lateinit var overlay: View
    private lateinit var overlayTitle: TextView
    private lateinit var overlayDetail: TextView
    private lateinit var overlayNote: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PieceArt.attach(this)
        window.setStatusBarColor(Palette.bg)
        window.setNavigationBarColor(Palette.bg)
        setContentView(buildUi())
        startNewGame()
    }

    override fun onDestroy() {
        generation++
        super.onDestroy()
    }

    private fun buildUi(): View {
        val root = FrameLayout(this)
        root.addView(BackdropView(this), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(10f))
        }
        root.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        column.addView(buildHeader())
        column.addView(buildPlayerCard(true), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50f)))
        column.addView(buildStatusLine(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(22f)))

        board = BoardView(this)
        board.onMove = { move -> onBoardMove(move) }
        column.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        column.addView(buildPlayerCard(false), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50f)))
        column.addView(buildActionBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(54f)))
        column.addView(buildMoveStrip(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(30f)))

        overlay = buildOverlay()
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        return root
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpi(10f))
        }

        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(title("GAMBIT", 22f, Palette.text, 0.30f))
        titles.addView(label("CHESS ENGINE", 8.5f, Palette.textDim, "sans-serif-medium", 0.42f))
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        modeChip = label("", 10f, Palette.accent, "sans-serif-medium", 0.12f).apply {
            setPadding(dpi(13f), dpi(8f), dpi(13f), dpi(8f))
            isClickable = true
            setOnClickListener { showNewGameSheet() }
        }
        header.addView(modeChip)

        val newButton = IconButton(this, IconButton.NEW, Palette.bg, true)
        newButton.setOnClickListener { showNewGameSheet() }
        val lp = LinearLayout.LayoutParams(dpi(34f), dpi(34f))
        lp.leftMargin = dpi(8f)
        header.addView(newButton, lp)

        val aboutButton = IconButton(this, IconButton.SETTINGS, Palette.text)
        aboutButton.contentDescription = "About, licences and export"
        aboutButton.setOnClickListener { showAboutSheet() }
        val aboutLp = LinearLayout.LayoutParams(dpi(34f), dpi(34f))
        aboutLp.leftMargin = dpi(8f)
        header.addView(aboutButton, aboutLp)

        return header
    }

    private fun buildPlayerCard(opponent: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Palette.card, 16f, Color.argb(18, 255, 255, 255), 1f)
            setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
        }

        val avatar = AvatarView(this)
        row.addView(avatar, LinearLayout.LayoutParams(dpi(34f), dpi(34f)))

        val names = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(10f), 0, dpi(6f), 0)
        }
        val name = this.label("", 13f, Palette.text, "sans-serif-medium", 0.02f)
        val sub = this.label("", 10f, Palette.textDim, "sans-serif", 0.04f)
        names.addView(name)
        names.addView(sub)
        row.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val captured = CapturedRow(this)
        row.addView(captured, LinearLayout.LayoutParams(0, dpi(20f), 1.15f))

        if (opponent) {
            topAvatar = avatar
            topName = name
            topSub = sub
            topCaptured = captured
            avatar.ringColor = Palette.coral
        } else {
            bottomAvatar = avatar
            bottomName = name
            bottomSub = sub
            bottomCaptured = captured
            avatar.ringColor = Palette.mint
        }

        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(3f), 0, dpi(3f))
        }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return wrap
    }

    private fun buildStatusLine(): View {
        statusText = label("", 10.5f, Palette.textDim, "sans-serif-medium", 0.10f).apply {
            gravity = Gravity.CENTER
        }
        return statusText
    }

    private fun buildActionBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpi(4f), 0, dpi(4f))
        }

        undoButton = IconButton(this, IconButton.UNDO, Palette.text)
        undoButton.setOnClickListener { undoMove() }
        hintButton = IconButton(this, IconButton.HINT, Palette.text)
        hintButton.setOnClickListener { showHint() }
        val flipButton = IconButton(this, IconButton.FLIP, Palette.text)
        flipButton.setOnClickListener {
            flipped = !flipped
            board.flipped = flipped
            refreshUi()
        }
        val resignButton = IconButton(this, IconButton.FLAG, Palette.text)
        resignButton.setOnClickListener { resign() }

        val buttons = listOf(undoButton, hintButton, flipButton, resignButton)
        for (b in buttons) {
            val lp = LinearLayout.LayoutParams(0, dpi(44f), 1f)
            lp.rightMargin = dpi(8f)
            lp.leftMargin = dpi(2f)
            bar.addView(b, lp)
        }
        return bar
    }

    private fun buildMoveStrip(): View {
        moveScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dpi(4f), 0, 0)
            background = rounded(Palette.card, 10f)
        }
        moveText = label("", 10.5f, Palette.textDim, "monospace", 0.02f).apply {
            setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
            maxLines = 1
        }
        moveScroll.addView(moveText, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return moveScroll
    }

    private fun buildOverlay(): View {
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(215, 5, 8, 12))
            visibility = View.GONE
            isClickable = true
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpi(24f), dpi(26f), dpi(24f), dpi(22f))
            background = rounded(Palette.card, 26f, Color.argb(40, 242, 178, 74), 1f)
        }

        overlayTitle = title("", 26f, Palette.text, 0.14f).apply { gravity = Gravity.CENTER }
        overlayDetail = label("", 12f, Palette.accent, "sans-serif-medium", 0.10f).apply { gravity = Gravity.CENTER }
        overlayNote = label("", 10.5f, Palette.textDim, "sans-serif", 0.02f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpi(10f), 0, dpi(18f))
        }

        card.addView(overlayTitle)
        card.addView(overlayDetail, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(26f)))
        card.addView(overlayNote)

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val review = pill("Review", false)
        review.setOnClickListener { overlay.visibility = View.GONE }
        val rematch = pill("Rematch", true)
        rematch.setOnClickListener {
            overlay.visibility = View.GONE
            startNewGame()
        }
        buttons.addView(review, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(rematch, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        card.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpi(28f), 0, dpi(28f), 0)
        }
        holder.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(holder, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    private fun pill(text: String, filled: Boolean): TextView = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.08f
        gravity = Gravity.CENTER
        setTextColor(if (filled) Palette.bg else Palette.text)
        background = rounded(if (filled) Palette.accent else Palette.cardHi, 14f, if (filled) 0 else Palette.line, 1f)
        isClickable = true
    }

    // ---------------------------------------------------------------- game flow

    private fun startNewGame() {
        generation++
        game.setupStart()
        sanHistory.clear()
        moveHistory.clear()
        keyHistory.clear()
        keyHistory.add(game.positionKey())
        thinking = false
        gameOver = false
        resultTag = "*"
        flipped = mode == Mode.VS_AI && humanColor == BLACK
        board.flipped = flipped
        board.cancelAnimation()
        board.clearHint()
        board.clearLastMove()
        board.interactive = true
        overlay.visibility = View.GONE
        refreshUi()
        maybeStartEngine()
    }

    private fun onBoardMove(move: Int) {
        if (thinking || gameOver) return
        if (mode == Mode.VS_AI && game.side != humanColor) return
        if (!game.isLegal(move)) return
        applyMove(move)
    }

    private fun applyMove(move: Int) {
        val notation = san(game, move)
        board.clearHint()

        val capture = game.board[Mv.to(move)] != EMPTY || Mv.flag(move) == Mv.EN_PASSANT
        board.performHapticFeedback(
            if (capture) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP
        )

        game.makeMove(move)
        moveHistory.add(move)
        sanHistory.add(notation)
        keyHistory.add(game.positionKey())

        board.setLastMove(Mv.from(move), Mv.to(move))
        board.animateMove(Mv.from(move), Mv.to(move))
        board.flipped = flipped

        if (!checkEnd()) {
            maybeStartEngine()
        }
        refreshUi()
    }

    private fun maybeStartEngine() {
        if (gameOver) return
        if (mode != Mode.VS_AI) return
        if (game.side == humanColor) return
        if (!game.hasLegalMove()) return

        thinking = true
        refreshUi()

        val snapshot = game.clone()
        val level = difficulty
        val myGeneration = generation
        Thread {
            val move = try {
                Engine(level).findBestMove(snapshot)
            } catch (t: Throwable) {
                0
            }
            runOnUiThread {
                if (myGeneration != generation) return@runOnUiThread
                thinking = false
                if (move != 0 && game.isLegal(move)) {
                    applyMove(move)
                } else {
                    checkEnd()
                    refreshUi()
                }
            }
        }.start()
    }

    private fun checkEnd(): Boolean {
        if (!game.hasLegalMove()) {
            if (game.inCheck(game.side)) {
                val winner = if (game.side == WHITE) "Black" else "White"
                finish("Checkmate", "$winner wins")
            } else {
                finish("Stalemate", "Draw · no legal moves")
            }
            return true
        }
        if (game.halfmove >= 100) {
            finish("Draw", "Fifty-move rule")
            return true
        }
        if (game.insufficientMaterial()) {
            finish("Draw", "Insufficient material")
            return true
        }
        val key = game.positionKey()
        var count = 0
        for (k in keyHistory) if (k == key) count++
        if (count >= 3) {
            finish("Draw", "Threefold repetition")
            return true
        }
        return false
    }

    private fun finish(result: String, detail: String) {
        gameOver = true
        thinking = false
        board.interactive = false
        resultTag = when {
            result == "Draw" || result == "Stalemate" -> "1/2-1/2"
            detail.startsWith("White") -> "1-0"
            detail.startsWith("Black") -> "0-1"
            else -> "*"
        }
        overlayTitle.text = result
        overlayDetail.text = detail.uppercase()
        overlayNote.text = noteFor(result, detail)
        overlay.visibility = View.VISIBLE
    }

    private fun noteFor(result: String, detail: String): String {
        val moves = sanHistory.size
        val plural = if (moves == 1) "move" else "moves"
        return when {
            result == "Checkmate" -> "$moves $plural played · ${difficulty.title} engine"
            result == "Draw" || result == "Stalemate" -> "$moves $plural played · $detail"
            else -> "$moves $plural played"
        }
    }

    private fun resign() {
        if (gameOver) return
        generation++
        thinking = false
        val loser = when {
            mode == Mode.VS_AI -> humanColor
            else -> game.side
        }
        val winner = if (loser == WHITE) "Black" else "White"
        finish("Resigned", "$winner wins")
        refreshUi()
    }

    private fun undoMove() {
        if (thinking || moveHistory.isEmpty()) return
        generation++
        gameOver = false
        overlay.visibility = View.GONE
        board.cancelAnimation()
        board.clearHint()

        game.unmakeMove()
        moveHistory.removeAt(moveHistory.size - 1)
        sanHistory.removeAt(sanHistory.size - 1)
        if (keyHistory.size > 1) keyHistory.removeAt(keyHistory.size - 1)

        if (mode == Mode.VS_AI && game.side != humanColor && moveHistory.isNotEmpty()) {
            game.unmakeMove()
            moveHistory.removeAt(moveHistory.size - 1)
            sanHistory.removeAt(sanHistory.size - 1)
            if (keyHistory.size > 1) keyHistory.removeAt(keyHistory.size - 1)
        }

        if (moveHistory.isEmpty()) {
            board.clearLastMove()
        } else {
            val last = moveHistory[moveHistory.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }
        refreshUi()
    }

    private fun showHint() {
        if (thinking || gameOver) return
        val snapshot = game.clone()
        val myGeneration = generation
        thinking = true
        refreshUi()
        Thread {
            val move = try {
                Engine(Difficulty.MEDIUM).findBestMove(snapshot)
            } catch (t: Throwable) {
                0
            }
            runOnUiThread {
                if (myGeneration != generation) return@runOnUiThread
                thinking = false
                if (move != 0) board.showHint(move)
                refreshUi()
            }
        }.start()
    }

    // ---------------------------------------------------------------- rendering

    private fun isHumanTurn(): Boolean = mode == Mode.TWO_PLAYERS || game.side == humanColor

    private fun refreshUi() {
        board.state = game
        board.flipped = flipped
        board.interactive = !thinking && !gameOver && isHumanTurn()

        modeChip.text = if (mode == Mode.VS_AI) "AI · ${difficulty.title.uppercase()}" else "2 PLAYERS"
        modeChip.setTextColor(Palette.accent)
        modeChip.background = rounded(Color.argb(24, 242, 178, 74), 40f, Color.argb(90, 242, 178, 74), 1f)

        val topColor = if (mode == Mode.VS_AI) (humanColor xor 8) and 8 else BLACK
        val bottomColor = if (mode == Mode.VS_AI) humanColor else WHITE

        bindCard(true, topColor)
        bindCard(false, bottomColor)

        statusText.text = when {
            gameOver -> ""
            thinking -> "ENGINE THINKING"
            game.inCheck(game.side) -> "CHECK · ${sideName(game.side).uppercase()} TO MOVE"
            else -> "${sideName(game.side).uppercase()} TO MOVE"
        }
        statusText.setTextColor(if (!gameOver && game.inCheck(game.side)) Palette.coral else Palette.textDim)

        undoButton.isEnabled = moveHistory.isNotEmpty() && !thinking
        hintButton.isEnabled = !thinking && !gameOver && isHumanTurn()

        moveText.text = movesText()
        moveScroll.post { moveScroll.fullScroll(View.FOCUS_RIGHT) }
    }

    private fun bindCard(opponent: Boolean, color: Int) {
        val avatar = if (opponent) topAvatar else bottomAvatar
        val name = if (opponent) topName else bottomName
        val sub = if (opponent) topSub else bottomSub
        val captured = if (opponent) topCaptured else bottomCaptured

        val isAi = mode == Mode.VS_AI && color != humanColor
        val displayName = if (isAi) aiName() else if (mode == Mode.VS_AI) "You" else sideName(color)
        name.text = displayName
        avatar.initial = displayName.take(1).uppercase()
        avatar.ringColor = if (isAi) Palette.coral else Palette.mint

        sub.text = when {
            isAi -> "${difficulty.title} engine"
            mode == Mode.VS_AI -> "Playing ${sideName(color)}"
            else -> "${sideName(color)} · local"
        }

        val mine = capturedPieces(color)
        captured.pieces = mine
        captured.advantage = advantageFor(color)
        captured.invalidate()
    }

    private fun sideName(color: Int) = if (color == WHITE) "White" else "Black"

    private fun aiName(): String = when (difficulty) {
        Difficulty.EASY -> "Pip"
        Difficulty.MEDIUM -> "Vera"
        Difficulty.HARD -> "Kane"
    }

    private fun capturedPieces(byColor: Int): List<Int> {
        val enemy = (byColor xor 8) and 8
        val counts = IntArray(7)
        for (i in 0..63) {
            val p = game.board[i]
            if (p == EMPTY || colorOf(p) != enemy) continue
            counts[typeOf(p)]++
        }
        val out = ArrayList<Int>()
        val order = intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT, PAWN)
        for (t in order) {
            var missing = START_COUNTS[t] - counts[t]
            while (missing > 0) {
                out.add(t or enemy)
                missing--
            }
        }
        return out
    }

    private fun advantageFor(color: Int): Int {
        val mine = valueOf(capturedPieces(color))
        val theirs = valueOf(capturedPieces((color xor 8) and 8))
        val diff = mine - theirs
        return if (diff > 0) diff / 100 else 0
    }

    private fun valueOf(pieces: List<Int>): Int {
        var s = 0
        for (p in pieces) s += TYPE_VALUES[typeOf(p)]
        return s
    }

    private fun movesText(): String {
        if (sanHistory.isEmpty()) return "No moves yet — white opens"
        val sb = StringBuilder()
        var i = 0
        var number = 1
        while (i < sanHistory.size) {
            sb.append(number).append(".  ").append(sanHistory[i])
            i++
            if (i < sanHistory.size) {
                sb.append("   ").append(sanHistory[i])
                i++
            }
            sb.append("      ")
            number++
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- dialogs

    private fun showNewGameSheet() {
        val sheet = Dialog(this)
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(20f), dpi(20f), dpi(20f), dpi(18f))
            background = rounded(Palette.card, 26f, Color.argb(38, 255, 255, 255), 1f)
        }

        content.addView(this.title("NEW GAME", 16f, Palette.text, 0.20f), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dpi(30f)
        ))

        var localMode = mode
        var localDifficulty = difficulty
        var localColor = humanColor

        content.addView(sectionLabel("OPPONENT"))
        val modeRow = ChipRow(this, listOf("Two players", "Computer")) { index ->
            localMode = if (index == 0) Mode.TWO_PLAYERS else Mode.VS_AI
        }
        modeRow.index = if (mode == Mode.VS_AI) 1 else 0
        content.addView(modeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(40f)))

        content.addView(sectionLabel("DIFFICULTY"))
        val difficultyRow = ChipRow(this, listOf("Easy", "Medium", "Hard")) { index ->
            localDifficulty = when (index) {
                0 -> Difficulty.EASY
                1 -> Difficulty.MEDIUM
                else -> Difficulty.HARD
            }
        }
        difficultyRow.index = when (difficulty) {
            Difficulty.EASY -> 0
            Difficulty.MEDIUM -> 1
            Difficulty.HARD -> 2
        }
        content.addView(difficultyRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(40f)))

        content.addView(sectionLabel("PLAY AS"))
        val colorRow = ChipRow(this, listOf("White", "Black", "Random")) { index ->
            localColor = when (index) {
                0 -> WHITE
                1 -> BLACK
                else -> if (System.currentTimeMillis() % 2 == 0L) WHITE else BLACK
            }
        }
        colorRow.index = if (humanColor == WHITE) 0 else 1
        content.addView(colorRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(40f)))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cancel = pill("Cancel", false)
        cancel.setOnClickListener { sheet.dismiss() }
        val start = pill("Start game", true)
        start.setOnClickListener {
            mode = localMode
            difficulty = localDifficulty
            humanColor = localColor
            sheet.dismiss()
            startNewGame()
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(8f) })
        buttons.addView(start, LinearLayout.LayoutParams(0, dpi(46f), 1.2f))
        content.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val holder = FrameLayout(this).apply {
            setPadding(dpi(12f), dpi(12f), dpi(12f), dpi(12f))
        }
        holder.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sheet.setContentView(holder)
        sheet.show()
        sheet.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setGravity(Gravity.BOTTOM)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.62f)
        }
    }

    private fun sectionLabel(text: String): TextView = label(text, 9f, Palette.textDim, "sans-serif-medium", 0.24f).apply {
        setPadding(0, dpi(12f), 0, dpi(8f))
    }

    private fun showAboutSheet() {
        val sheet = Dialog(this)
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(20f), dpi(20f), dpi(20f), dpi(18f))
            background = rounded(Palette.card, 26f, Color.argb(38, 255, 255, 255), 1f)
        }

        content.addView(
            this.title("GAMBIT", 16f, Palette.text, 0.20f),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(30f))
        )
        content.addView(
            label(
                "A complete chess game. Alpha-beta engine with quiescence search and " +
                    "three strengths, running off the main thread. All rules, FEN in and " +
                    "out, SAN notation.",
                11f,
                Palette.textDim,
                "sans-serif",
                0.01f
            ).apply { setPadding(0, 0, 0, dpi(6f)) }
        )

        content.addView(sectionLabel("CREDITS"))
        content.addView(
            label(
                "Pieces — Cburnett Staunton set, CC BY-SA 3.0.\n" +
                    "Icons — Lucide, ISC.\n" +
                    "Both converted from their official SVG sources.",
                10.5f,
                Palette.textDim,
                "sans-serif",
                0.01f
            )
        )

        content.addView(sectionLabel("EXPORT"))
        val exportRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val copyPgn = pill("Copy PGN", false)
        copyPgn.setOnClickListener {
            copyToClipboard("Gambit PGN", pgnText())
            toast("PGN copied")
        }
        val copyFen = pill("Copy FEN", false)
        copyFen.setOnClickListener {
            copyToClipboard("Gambit FEN", game.toFen())
            toast("FEN copied")
        }
        exportRow.addView(copyPgn, LinearLayout.LayoutParams(0, dpi(44f), 1f).also { it.rightMargin = dpi(8f) })
        exportRow.addView(copyFen, LinearLayout.LayoutParams(0, dpi(44f), 1f))
        content.addView(exportRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val close = pill("Close", true)
        close.setOnClickListener { sheet.dismiss() }
        content.addView(
            close,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(46f)).also { it.topMargin = dpi(14f) }
        )

        val holder = FrameLayout(this).apply {
            setPadding(dpi(12f), dpi(12f), dpi(12f), dpi(12f))
        }
        holder.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sheet.setContentView(holder)
        sheet.show()
        sheet.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setGravity(Gravity.BOTTOM)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.62f)
        }
    }

    private fun pgnText(): String {
        val sb = StringBuilder()
        sb.append("[Event \"Casual game\"]\n")
        sb.append("[Site \"Gambit\"]\n")
        sb.append("[White \"").append(if (mode == Mode.VS_AI) (if (humanColor == WHITE) "Player" else aiName()) else "White").append("\"]\n")
        sb.append("[Black \"").append(if (mode == Mode.VS_AI) (if (humanColor == BLACK) "Player" else aiName()) else "Black").append("\"]\n")
        sb.append("[Result \"").append(resultTag).append("\"]\n\n")

        var i = 0
        var number = 1
        while (i < sanHistory.size) {
            sb.append(number).append(". ").append(sanHistory[i])
            i++
            if (i < sanHistory.size) {
                sb.append(' ').append(sanHistory[i])
                i++
            }
            sb.append(' ')
            number++
        }
        sb.append(resultTag)
        return sb.toString()
    }

    private fun copyToClipboard(label: String, value: String) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        manager.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    companion object {
        private val START_COUNTS = intArrayOf(0, 8, 2, 2, 2, 1, 1)
    }
}

private class ChipRow(
    context: Context,
    labels: List<String>,
    private val onPick: (Int) -> Unit
) : LinearLayout(context) {

    private val views = ArrayList<TextView>()

    var index = 0
        set(value) {
            field = value
            paint()
        }

    init {
        orientation = HORIZONTAL
        for (i in labels.indices) {
            val chip = TextView(context).apply {
                text = labels[i]
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                letterSpacing = 0.04f
                gravity = Gravity.CENTER
                isClickable = true
                setOnClickListener {
                    index = i
                    onPick(i)
                }
            }
            val lp = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            lp.rightMargin = context.dpi(7f)
            addView(chip, lp)
            views.add(chip)
        }
        paint()
    }

    private fun paint() {
        for (i in views.indices) {
            val selected = i == index
            views[i].setTextColor(if (selected) Palette.bg else Palette.textDim)
            views[i].background = rounded(
                if (selected) Palette.accent else Palette.cardHi,
                12f,
                if (selected) 0 else Palette.line,
                1f
            )
        }
    }
}
