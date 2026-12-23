package com.gambit.chess

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.audio.SoundEvent
import com.gambit.chess.audio.Sounds
import com.gambit.chess.data.Achievements
import com.gambit.chess.data.ArchivedGame
import com.gambit.chess.data.GameFacts
import com.gambit.chess.data.GameStore
import com.gambit.chess.gl.GlBoardView
import com.gambit.chess.gl.GlSupport
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.game.BISHOP
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.Difficulty
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.Engine
import com.gambit.chess.game.GameClock
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.TYPE_VALUES
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.colorOf
import com.gambit.chess.game.san
import com.gambit.chess.game.typeOf
import com.gambit.chess.ui.AvatarView
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.BoardSurface
import com.gambit.chess.ui.CapturedRow
import com.gambit.chess.ui.Haptics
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
import com.gambit.chess.ui.title
import java.util.Locale

private enum class Mode { TWO_PLAYERS, VS_AI }

/**
 * The game screen: board, clocks, move strip, engine and the result card. Started by the
 * setup screen — or by the library, to resume a game that was left unfinished.
 */
class GameActivity : Activity() {

    private val game = GameState()
    private val sanHistory = ArrayList<String>()
    private val moveHistory = ArrayList<Int>()
    private val keyHistory = ArrayList<Long>()

    private var mode = Mode.VS_AI
    private var humanColor = WHITE
    private var difficulty = Difficulty.MEDIUM
    private var control: TimeControl = TimeControl.CASUAL

    private var thinking = false
    private var gameOver = false
    private var paused = false
    private var generation = 0
    private var flipped = false
    private var resultTag = "*"
    private var resultTitle = ""
    private var resultDetail = ""
    private var gameId = 0L

    private var clock: GameClock? = null
    private var topColor = BLACK
    private var bottomColor = WHITE

    private lateinit var store: GameStore

    private lateinit var boardHost: FrameLayout
    private lateinit var board2d: BoardView
    private var board3d: GlBoardView? = null
    private lateinit var board: BoardSurface
    private var glAvailable = false
    private var use3d = false
    private var qualitySetting = ""
    private lateinit var modeButton: IconButton

    private lateinit var statusText: TextView
    private lateinit var modeChip: TextView
    private lateinit var moveScroll: HorizontalScrollView
    private lateinit var moveText: TextView

    private lateinit var topAvatar: AvatarView
    private lateinit var topName: TextView
    private lateinit var topSub: TextView
    private lateinit var topCaptured: CapturedRow
    private lateinit var topClock: TextView

    private lateinit var bottomAvatar: AvatarView
    private lateinit var bottomName: TextView
    private lateinit var bottomSub: TextView
    private lateinit var bottomCaptured: CapturedRow
    private lateinit var bottomClock: TextView

    private lateinit var undoButton: IconButton
    private lateinit var hintButton: IconButton
    private lateinit var pauseButton: TextView

    private lateinit var overlay: View
    private lateinit var overlayTitle: TextView
    private lateinit var overlayDetail: TextView
    private lateinit var overlayNote: TextView
    private lateinit var overlayReview: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            clock?.tick(now)
            paintClocks()
            // A paused game cannot be flagged: the clocks are stopped until Resume.
            val flagged = if (paused) -1 else clock?.flagged() ?: -1
            if (flagged >= 0 && !gameOver) {
                val winner = if (flagged == WHITE) "Black" else "White"
                finishGame("Time out", "$winner wins on time")
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        Sounds.enabled = store.sound
        Haptics.enabled = store.haptics
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        setContentView(buildUi())
        applyBoard()

        val resumeId = intent.getLongExtra(EXTRA_RESUME_ID, 0L)
        if (resumeId != 0L) {
            val archived = store.find(resumeId)
            if (archived != null) {
                restore(archived)
                refreshUi()
                maybeStartEngine()
                return
            }
        }

        mode = if (intent.getBooleanExtra(EXTRA_VS_AI, true)) Mode.VS_AI else Mode.TWO_PLAYERS
        difficulty = try {
            Difficulty.valueOf(intent.getStringExtra(EXTRA_DIFFICULTY) ?: Difficulty.MEDIUM.name)
        } catch (t: Throwable) {
            Difficulty.MEDIUM
        }
        humanColor = intent.getIntExtra(EXTRA_COLOR, WHITE)
        control = TimeControl.byKey(intent.getStringExtra(EXTRA_TIME))
        startNewGame()
    }

    override fun onResume() {
        super.onResume()
        Sounds.enabled = store.sound
        Haptics.enabled = store.haptics
        rebuildBoardForQuality()
        applyBoardStyle()
        board.refresh()
        board3d?.onResume()
        if (!paused && !thinking && !gameOver) clock?.resume(SystemClock.uptimeMillis())
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        refreshUi()
    }

    override fun onPause() {
        board3d?.onPause()
        super.onPause()
        handler.removeCallbacks(ticker)
        clock?.pause(SystemClock.uptimeMillis())
        if (!gameOver) persist(false)
    }

    override fun onDestroy() {
        generation++
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    // ---------------------------------------------------------------- layout

    private fun buildUi(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(10f))
        }

        column.addView(buildHeader())
        column.addView(buildPlayerCard(true), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f)))
        column.addView(buildStatusLine(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(22f)))

        board2d = BoardView(this)
        board2d.onMove = { move -> onBoardMove(move) }
        board2d.theme = BoardThemes.byIndex(store.boardTheme)
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        column.addView(boardHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        column.addView(buildPlayerCard(false), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f)))
        column.addView(buildActionBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(54f)))
        column.addView(buildMoveStrip(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(30f)))

        val root = FrameLayout(this)
        root.addView(
            screenRoot(column),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        overlay = buildOverlay()
        root.addView(
            overlay,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        return root
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpi(8f))
        }

        val back = IconButton(this, R.drawable.ic_back, Palette.text)
        back.contentDescription = "Back to home"
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dpi(36f), dpi(36f)))

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(10f), 0, 0, 0)
        }
        modeChip = label("", 8.5f, Palette.accent, "sans-serif-medium", 0.22f)
        titles.addView(modeChip)
        titles.addView(title("GAMBIT", 16f, Palette.text, 0.22f))
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        glAvailable = GlSupport.available(this)
        use3d = glAvailable && store.board3d
        modeButton = IconButton(this, R.drawable.ic_cube, Palette.text)
        modeButton.contentDescription = "Switch between the 2D and the 3D board"
        modeButton.visibility = if (glAvailable) View.VISIBLE else View.GONE
        modeButton.setOnClickListener { toggleBoardMode() }
        header.addView(modeButton, LinearLayout.LayoutParams(dpi(36f), dpi(36f)).also { it.rightMargin = dpi(8f) })

        val newButton = IconButton(this, R.drawable.ic_new, Palette.text)
        newButton.contentDescription = "New game"
        newButton.setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
        }
        header.addView(newButton, LinearLayout.LayoutParams(dpi(36f), dpi(36f)))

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
            setPadding(dpi(10f), 0, dpi(4f), 0)
        }
        val name = this.label("", 13f, Palette.text, "sans-serif-medium", 0.02f)
        val sub = this.label("", 9.5f, Palette.textDim, "sans-serif", 0.04f)
        names.addView(name)
        names.addView(sub)
        row.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val captured = CapturedRow(this)
        row.addView(captured, LinearLayout.LayoutParams(0, dpi(20f), 0.85f))

        val clockView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("monospace", Typeface.BOLD)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(Palette.textDim)
            includeFontPadding = false
        }
        row.addView(clockView, LinearLayout.LayoutParams(dpi(50f), ViewGroup.LayoutParams.WRAP_CONTENT))

        if (opponent) {
            topAvatar = avatar
            topName = name
            topSub = sub
            topCaptured = captured
            topClock = clockView
            avatar.ringColor = Palette.coral
        } else {
            bottomAvatar = avatar
            bottomName = name
            bottomSub = sub
            bottomCaptured = captured
            bottomClock = clockView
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

        undoButton = IconButton(this, R.drawable.ic_undo, Palette.text)
        undoButton.contentDescription = "Undo move"
        undoButton.setOnClickListener { undoMove() }
        hintButton = IconButton(this, R.drawable.ic_hint, Palette.text)
        hintButton.contentDescription = "Hint"
        hintButton.setOnClickListener { showHint() }
        val flipButton = IconButton(this, R.drawable.ic_flip, Palette.text)
        flipButton.contentDescription = "Flip board"
        flipButton.setOnClickListener {
            flipped = !flipped
            board.flipped = flipped
            refreshUi()
        }
        val resignButton = IconButton(this, R.drawable.ic_flag, Palette.text)
        resignButton.contentDescription = "Resign"
        resignButton.setOnClickListener { resign() }

        val buttons = listOf(undoButton, hintButton, flipButton)
        for (b in buttons) {
            val lp = LinearLayout.LayoutParams(0, dpi(44f), 1f)
            lp.rightMargin = dpi(8f)
            lp.leftMargin = dpi(2f)
            bar.addView(b, lp)
        }

        pauseButton = pill("Pause", false)
        pauseButton.setOnClickListener { togglePause() }
        bar.addView(
            pauseButton,
            LinearLayout.LayoutParams(0, dpi(40f), 1.35f).also {
                it.rightMargin = dpi(8f)
                it.leftMargin = dpi(2f)
            }
        )

        val resignLp = LinearLayout.LayoutParams(0, dpi(44f), 1f)
        resignLp.rightMargin = dpi(8f)
        resignLp.leftMargin = dpi(2f)
        bar.addView(resignButton, resignLp)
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
        moveScroll.addView(
            moveText,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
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
            setPadding(dpi(22f), dpi(24f), dpi(22f), dpi(20f))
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

        val rematchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rematch = pill("Rematch", true)
        rematch.setOnClickListener {
            overlay.visibility = View.GONE
            startNewGame()
        }
        val swap = pill("Swap sides", false)
        swap.setOnClickListener {
            overlay.visibility = View.GONE
            startNewGame(swapSides = true)
        }
        rematchRow.addView(rematch, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(6f) })
        rematchRow.addView(swap, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        card.addView(rematchRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpi(6f), 0, 0)
        }
        overlayReview = pill("Review", false)
        overlayReview.setOnClickListener { openReview() }
        val newGame = pill("New game", false)
        newGame.setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
        }
        buttons.addView(overlayReview, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(6f) })
        buttons.addView(newGame, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        card.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpi(26f), 0, dpi(26f), 0)
        }
        holder.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(holder, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    // ---------------------------------------------------------------- 2D / 3D

    private fun toggleBoardMode() {
        if (!glAvailable) return
        use3d = !use3d
        store.board3d = use3d
        applyBoard()
    }

    /**
     * Shows the 2D or the 3D board and hands it the current position. The game, the
     * clocks and the engine are never touched: both views read the same GameState.
     */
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
                qualitySetting = store.quality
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
        rebindBoard()
        refreshUi()
    }

    /**
     * The quality setting can be changed in the Themes screen. When it differs from the
     * one the 3D view was built with, the view is rebuilt: the game, the clocks and the
     * engine are not touched, they only live in the activity.
     */
    private fun rebuildBoardForQuality() {
        if (!use3d || !glAvailable) return
        val view = board3d ?: return
        if (qualitySetting == store.quality) return
        view.onPause()
        boardHost.removeView(view)
        board3d = null
        applyBoard()
    }

    /** Replays the current state onto whichever board is showing. */
    private fun rebindBoard() {
        applyBoardStyle()
        board.flipped = flipped
        board.state = game
        board.interactive = !thinking && !gameOver && !paused && isHumanTurn()
        if (moveHistory.isEmpty()) {
            board.clearLastMove()
        } else {
            val last = moveHistory[moveHistory.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }
        board.refresh()
    }

    /** Hands the stored palette, finishes and piece rendering to the boards and the pieces. */
    private fun applyBoardStyle() {
        val palette = BoardThemes.byIndex(store.boardTheme)
        val boardFinish = Material.byIndex(store.boardMaterial)
        val pieceFinish = Material.byIndex(store.pieceMaterial)

        PieceArt.style = store.pieceStyle
        PieceArt.material = pieceFinish

        board.theme = palette
        board.boardMaterial = boardFinish
        board2d.showCoordinates = store.coordinates
        board3d?.pieceMaterial = pieceFinish
    }

    // ---------------------------------------------------------------- game flow

    /**
     * Starts a fresh game with the same opponent, difficulty and time control. With
     * [swapSides] the player takes the other colour: the side switches in a game against
     * the engine, and in a two-player game the board is flipped for the other seating.
     */
    private fun startNewGame(swapSides: Boolean = false) {
        generation++
        if (swapSides) {
            if (mode == Mode.VS_AI) {
                humanColor = if (humanColor == WHITE) BLACK else WHITE
            } else {
                flipped = !flipped
            }
        }
        game.setupStart()
        sanHistory.clear()
        moveHistory.clear()
        keyHistory.clear()
        keyHistory.add(game.positionKey())
        thinking = false
        gameOver = false
        paused = false
        resultTag = "*"
        resultTitle = ""
        resultDetail = ""
        gameId = System.currentTimeMillis()
        if (mode == Mode.VS_AI) {
            flipped = humanColor == BLACK
        } else if (!swapSides) {
            flipped = false
        }
        board.flipped = flipped
        board.cancelAnimation()
        board.clearHint()
        board.clearLastMove()
        board.interactive = true
        overlay.visibility = View.GONE

        clock = if (control.timed) GameClock(control, game.side).also { it.start(SystemClock.uptimeMillis()) } else null

        refreshUi()
        maybeStartEngine()
    }

    private fun onBoardMove(move: Int) {
        if (paused || thinking || gameOver) return
        if (mode == Mode.VS_AI && game.side != humanColor) return
        if (!game.isLegal(move)) return
        applyMove(move)
    }

    /**
     * The Pause control: stops both clocks and locks the board for as long as it is on.
     * The pill becomes Resume and hands the clock back to the side to move, with the
     * increments exactly as they were.
     */
    private fun togglePause() {
        if (gameOver) return
        if (!paused) {
            if (thinking) return
            paused = true
            clock?.pause(SystemClock.uptimeMillis())
        } else {
            paused = false
            clock?.resume(SystemClock.uptimeMillis())
        }
        refreshUi()
    }

    /** Keeps the pause pill in step: Pause while the game runs, Resume while it is paused. */
    private fun paintPause() {
        pauseButton.text = if (paused) "Resume" else "Pause"
        pauseButton.contentDescription = if (paused) "Resume the game" else "Pause the game"
        pauseButton.setTextColor(if (paused) Palette.bg else Palette.text)
        pauseButton.background = rounded(
            if (paused) Palette.accent else Palette.cardHi,
            14f,
            if (paused) 0 else Palette.line,
            1f
        )
        pauseButton.alpha = if (pauseButton.isEnabled) 1f else 0.42f
    }

    private fun applyMove(move: Int) {
        val notation = san(game, move)
        board.clearHint()

        val capture = game.board[Mv.to(move)] != EMPTY || Mv.flag(move) == Mv.EN_PASSANT
        Haptics.play(boardHost, capture)

        val mover = game.side
        game.makeMove(move)
        moveHistory.add(move)
        sanHistory.add(notation)
        keyHistory.add(game.positionKey())

        clock?.press(mover, game.side, SystemClock.uptimeMillis())

        board.setLastMove(Mv.from(move), Mv.to(move))
        board.animateMove(Mv.from(move), Mv.to(move))
        board.flipped = flipped

        if (!checkEnd()) {
            when {
                game.inCheck(game.side) -> Sounds.play(SoundEvent.CHECK)
                capture -> Sounds.play(SoundEvent.CAPTURE)
                else -> Sounds.play(SoundEvent.MOVE)
            }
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
        clock?.pause(SystemClock.uptimeMillis())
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
                finishGame("Checkmate", "$winner wins")
            } else {
                finishGame("Stalemate", "Draw · no legal moves")
            }
            return true
        }
        if (game.halfmove >= 100) {
            finishGame("Draw", "Fifty-move rule")
            return true
        }
        if (game.insufficientMaterial()) {
            finishGame("Draw", "Insufficient material")
            return true
        }
        val key = game.positionKey()
        var count = 0
        for (k in keyHistory) if (k == key) count++
        if (count >= 3) {
            finishGame("Draw", "Threefold repetition")
            return true
        }
        return false
    }

    private fun finishGame(title: String, detail: String) {
        if (gameOver) return
        gameOver = true
        thinking = false
        paused = false
        board.interactive = false
        resultTitle = title
        resultDetail = detail
        resultTag = when {
            title == "Draw" || title == "Stalemate" -> "1/2-1/2"
            detail.startsWith("White") -> "1-0"
            detail.startsWith("Black") -> "0-1"
            else -> "*"
        }
        clock?.pause(SystemClock.uptimeMillis())
        overlayTitle.text = title
        overlayDetail.text = detail.uppercase()
        overlayNote.text = noteFor(title, detail)
        overlayReview.visibility = if (moveHistory.isEmpty()) View.GONE else View.VISIBLE
        overlay.visibility = View.VISIBLE

        store.recordFinished(resultTag, humanColor, mode == Mode.VS_AI)
        awardAchievements(title)
        Sounds.play(SoundEvent.END)
        persist(true)
        refreshUi()
    }

    /** Reads what the finished game says about the player and keeps what it earned. */
    private fun awardAchievements(title: String) {
        if (mode != Mode.VS_AI) return
        val playerWhite = humanColor == WHITE
        val won = (resultTag == "1-0" && playerWhite) || (resultTag == "0-1" && !playerWhite)
        val facts = GameFacts(
            aiGame = true,
            won = won,
            difficulty = difficulty.title,
            mate = title == "Checkmate" && won,
            playerMoves = Achievements.playerMoves(sanHistory.size, playerWhite)
        )
        store.awardAchievements(Achievements.fromGame(facts))
    }

    private fun noteFor(title: String, detail: String): String {
        val moves = sanHistory.size
        val plural = if (moves == 1) "move" else "moves"
        return when {
            title == "Checkmate" -> "$moves $plural played · ${difficulty.title} engine"
            title == "Draw" || title == "Stalemate" -> "$moves $plural played · $detail"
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
        finishGame("Resigned", "$winner wins")
        refreshUi()
    }

    private fun undoMove() {
        if (paused || thinking || moveHistory.isEmpty() || gameOver) return
        generation++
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
        clock?.resume(SystemClock.uptimeMillis())
        refreshUi()
    }

    private fun showHint() {
        if (paused || thinking || gameOver) return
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
        board.interactive = !thinking && !gameOver && !paused && isHumanTurn()

        modeChip.text = headerLine()

        topColor = if (mode == Mode.VS_AI) (humanColor xor 8) and 8 else BLACK
        bottomColor = if (mode == Mode.VS_AI) humanColor else WHITE

        bindCard(true, topColor)
        bindCard(false, bottomColor)

        statusText.text = when {
            gameOver -> ""
            paused -> "PAUSED"
            thinking -> "ENGINE THINKING"
            game.inCheck(game.side) -> "CHECK · ${sideName(game.side).uppercase()} TO MOVE"
            else -> "${sideName(game.side).uppercase()} TO MOVE"
        }
        statusText.setTextColor(if (!gameOver && !paused && game.inCheck(game.side)) Palette.coral else Palette.textDim)

        undoButton.isEnabled = moveHistory.isNotEmpty() && !thinking && !gameOver && !paused
        hintButton.isEnabled = !thinking && !gameOver && !paused && isHumanTurn()
        pauseButton.isEnabled = paused || (!thinking && !gameOver)
        paintPause()

        moveText.text = movesText()
        moveScroll.post { moveScroll.fullScroll(View.FOCUS_RIGHT) }
        paintClocks()
    }

    private fun headerLine(): String {
        val clockPart = if (control.timed) " · ${control.blurb}" else ""
        return if (mode == Mode.VS_AI) {
            "AI · ${difficulty.title.uppercase()}$clockPart"
        } else {
            "TWO PLAYERS$clockPart"
        }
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

    private fun paintClocks() {
        if (!::topClock.isInitialized) return
        val c = clock
        if (c == null || !c.timed) {
            topClock.text = ""
            bottomClock.text = ""
            return
        }
        paintClock(topClock, c, topColor)
        paintClock(bottomClock, c, bottomColor)
    }

    private fun paintClock(view: TextView, c: GameClock, color: Int) {
        val ms = c.remaining(color)
        view.text = formatClock(ms)
        val active = !gameOver && !paused && c.active == color
        view.setTextColor(
            when {
                gameOver -> Palette.textDim
                ms < 10_000 -> Palette.coral
                active -> Palette.text
                else -> Palette.textDim
            }
        )
        view.alpha = if (active || gameOver) 1f else 0.7f
    }

    private fun formatClock(ms: Long): String {
        val value = ms.coerceAtLeast(0L)
        if (value < 20_000) {
            val tenths = value / 100
            return String.format(Locale.US, "0:%02d.%d", tenths / 10, tenths % 10)
        }
        val total = (value + 999) / 1000
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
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

    // ---------------------------------------------------------------- storage

    private fun pgnText(): String {
        val white = if (mode == Mode.VS_AI) (if (humanColor == WHITE) "Player" else aiName()) else "White"
        val black = if (mode == Mode.VS_AI) (if (humanColor == BLACK) "Player" else aiName()) else "Black"
        val sb = StringBuilder()
        sb.append("[Event \"Casual game\"]\n")
        sb.append("[Site \"Gambit\"]\n")
        sb.append("[Date \"").append(dateTag()).append("\"]\n")
        sb.append("[White \"").append(white).append("\"]\n")
        sb.append("[Black \"").append(black).append("\"]\n")
        sb.append("[Result \"").append(resultTag).append("\"]\n")
        if (control.timed) sb.append("[TimeControl \"").append(control.baseSeconds).append('+').append(control.incrementSeconds).append("\"]\n")
        sb.append("\n")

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

    private fun dateTag(): String {
        val c = java.util.Calendar.getInstance()
        return String.format(
            Locale.US,
            "%04d.%02d.%02d",
            c.get(java.util.Calendar.YEAR),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    private fun persist(finished: Boolean) {
        if (moveHistory.isEmpty()) return
        val archived = ArchivedGame(
            id = gameId,
            moves = moveHistory.toIntArray(),
            pgn = pgnText(),
            result = if (finished) resultTag else "*",
            title = if (finished) resultTitle else "In progress",
            detail = if (finished) resultDetail else "${sideName(game.side)} to move",
            mode = if (mode == Mode.VS_AI) "ai" else "local",
            difficulty = difficulty.title,
            humanColor = humanColor,
            savedAt = System.currentTimeMillis(),
            finished = finished,
            timeControl = control.key
        )
        store.save(archived)
    }

    private fun restore(archived: ArchivedGame) {
        mode = if (archived.mode == "ai") Mode.VS_AI else Mode.TWO_PLAYERS
        difficulty = try {
            Difficulty.valueOf(archived.difficulty.uppercase(Locale.US))
        } catch (t: Throwable) {
            Difficulty.MEDIUM
        }
        humanColor = archived.humanColor
        control = TimeControl.byKey(archived.timeControl)
        gameId = archived.id

        generation++
        game.setupStart()
        sanHistory.clear()
        moveHistory.clear()
        keyHistory.clear()
        keyHistory.add(game.positionKey())
        for (m in archived.moves) {
            if (!game.isLegal(m)) break
            val notation = san(game, m)
            game.makeMove(m)
            moveHistory.add(m)
            sanHistory.add(notation)
            keyHistory.add(game.positionKey())
        }

        thinking = false
        gameOver = false
        paused = false
        resultTag = "*"
        resultTitle = ""
        resultDetail = ""
        flipped = mode == Mode.VS_AI && humanColor == BLACK
        board.flipped = flipped
        board.cancelAnimation()
        board.clearHint()
        board.interactive = true
        overlay.visibility = View.GONE

        if (moveHistory.isNotEmpty()) {
            val last = moveHistory[moveHistory.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }

        clock = if (control.timed) GameClock(control, game.side).also { it.start(SystemClock.uptimeMillis()) } else null
    }

    private fun openReview() {
        if (moveHistory.isEmpty()) return
        val intent = Intent(this, ReviewActivity::class.java).apply {
            putExtra(ReviewActivity.EXTRA_MOVES, moveHistory.toIntArray())
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_VS_AI = "vs_ai"
        const val EXTRA_DIFFICULTY = "difficulty"
        const val EXTRA_COLOR = "color"
        const val EXTRA_TIME = "time"
        const val EXTRA_RESUME_ID = "resume_id"

        private const val TICK_MS = 100L
        private val START_COUNTS = intArrayOf(0, 8, 2, 2, 2, 1, 1)
    }
}
