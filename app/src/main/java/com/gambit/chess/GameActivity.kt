package com.gambit.chess

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.audio.SoundEvent
import com.gambit.chess.audio.Sounds
import com.gambit.chess.data.ArchivedGame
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
import com.gambit.chess.game.GameSummary
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import com.gambit.chess.game.TimeControl
import com.gambit.chess.game.TYPE_VALUES
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.colorOf
import com.gambit.chess.game.formatClockMs
import com.gambit.chess.game.san
import com.gambit.chess.game.summarizeGame
import com.gambit.chess.game.typeOf
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.BoardSurface
import com.gambit.chess.ui.CapturedRow
import com.gambit.chess.ui.Haptics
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
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

private enum class Mode { TWO_PLAYERS, VS_AI }

/**
 * The game screen: the board edge to edge between two slim floating player plates, one
 * bottom dock of controls, the move line, the engine and the result card. Started by the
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
    private val engineExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "gambit-engine").apply { isDaemon = true }
    }
    @Volatile
    private var activeSearch: Engine? = null
    private var flipped = false
    private var resultTag = "*"
    private var resultTitle = ""
    private var resultDetail = ""
    private var gameId = 0L
    private var startFen = ""

    private var clock: GameClock? = null
    private var countdownBucket = -1
    private var countdownColor = -1
    private val moveThinkMs = ArrayList<Long>()
    private var thinkStart = 0L
    private var thinkPausedAt = 0L
    private var uiActive = true
    private var topColor = BLACK
    private var bottomColor = WHITE

    private lateinit var store: GameStore

    private lateinit var root: FrameLayout
    private lateinit var column: LinearLayout
    private lateinit var spacerTop: View
    private lateinit var spacerBottom: View
    private lateinit var headerView: View
    private lateinit var topPlateView: View
    private lateinit var bottomPlateView: View
    private lateinit var dockView: View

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

    private lateinit var topName: TextView
    private lateinit var topCaptured: CapturedRow
    private lateinit var topClock: TextView

    private lateinit var bottomName: TextView
    private lateinit var bottomCaptured: CapturedRow
    private lateinit var bottomClock: TextView

    private lateinit var pauseButton: IconButton
    private lateinit var undoButton: IconButton
    private lateinit var hintButton: IconButton
    private lateinit var flipButton: IconButton

    private lateinit var overlay: FrameLayout
    private lateinit var overlayCard: View
    private lateinit var overlayTitle: TextView
    private lateinit var overlayDetail: TextView
    private lateinit var overlayNote: TextView
    private lateinit var overlaySummary: LinearLayout
    private lateinit var overlayReview: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            clock?.tick(now)
            paintClocks()
            maybeTickCountdown()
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
        root.post { fitBoard() }
        Motion.enter(this, 0L, 45L, 12f, headerView, topPlateView, bottomPlateView, moveScroll, dockView)
        applyBoard()

        startFen = normalizeFen(intent.getStringExtra(EXTRA_START_FEN))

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
        uiActive = true
        Sounds.enabled = store.sound
        Haptics.enabled = store.haptics
        rebuildBoardForQuality()
        applyBoardStyle()
        board.refresh()
        board3d?.onResume()
        val now = SystemClock.uptimeMillis()
        if (!paused && !thinking && !gameOver) clock?.resume(now)
        if (!paused && !gameOver) resumeThink(now)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        refreshUi()
    }

    override fun onPause() {
        board3d?.onPause()
        super.onPause()
        handler.removeCallbacks(ticker)
        uiActive = false
        pauseThink()
        clock?.pause(SystemClock.uptimeMillis())
        if (!gameOver) persist(false)
    }

    override fun onDestroy() {
        generation++
        cancelSearch()
        engineExecutor.shutdownNow()
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    /** Starts timing the side that is about to move, unless the screen is paused. */
    private fun beginThinkTurn(now: Long = SystemClock.uptimeMillis()) {
        thinkStart = now
        thinkPausedAt = if (paused || gameOver || !uiActive) now else 0L
    }

    private fun pauseThink(now: Long = SystemClock.uptimeMillis()) {
        if (thinkStart != 0L && thinkPausedAt == 0L) thinkPausedAt = now
    }

    private fun resumeThink(now: Long = SystemClock.uptimeMillis()) {
        if (thinkStart != 0L && thinkPausedAt != 0L) {
            thinkStart += now - thinkPausedAt
            thinkPausedAt = 0L
        }
    }

    /** Ends the current turn timer and returns how long it ran, pauses excluded. */
    private fun takeThinkMs(now: Long = SystemClock.uptimeMillis()): Long {
        val start = thinkStart
        if (start == 0L) return 0L
        val end = if (thinkPausedAt != 0L) thinkPausedAt else now
        thinkStart = 0L
        thinkPausedAt = 0L
        return (end - start).coerceAtLeast(0L)
    }

    // ---------------------------------------------------------------- layout

    private fun buildUi(): View {
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(5f), 0, dpi(3f))
        }

        headerView = buildHeader()
        column.addView(
            headerView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(38f)).also {
                it.setMargins(dpi(12f), 0, dpi(12f), 0)
            }
        )

        // The spare height is shared evenly above and below the board, so the board with
        // its two floating plates stays centred between the header and the dock.
        spacerTop = View(this)
        column.addView(spacerTop, LinearLayout.LayoutParams(1, 0, 1f))

        topPlateView = buildPlayerPlate(true)
        column.addView(
            topPlateView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(40f)).also {
                it.setMargins(dpi(12f), 0, dpi(12f), dpi(4f))
            }
        )

        board2d = BoardView(this)
        board2d.onMove = { move -> onBoardMove(move) }
        board2d.theme = BoardThemes.byIndex(store.boardTheme)
        boardHost = FrameLayout(this)
        boardHost.addView(
            board2d,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        board = board2d
        column.addView(
            boardHost,
            LinearLayout.LayoutParams(dpi(200f), dpi(200f)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.setMargins(0, dpi(2f), 0, dpi(4f))
            }
        )

        bottomPlateView = buildPlayerPlate(false)
        column.addView(
            bottomPlateView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(40f)).also {
                it.setMargins(dpi(12f), 0, dpi(12f), 0)
            }
        )
        column.addView(
            buildMoveStrip(),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(18f)).also {
                it.setMargins(dpi(14f), dpi(2f), dpi(14f), 0)
            }
        )

        spacerBottom = View(this)
        column.addView(spacerBottom, LinearLayout.LayoutParams(1, 0, 1f))

        dockView = buildDock()
        column.addView(
            dockView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f)).also {
                it.setMargins(dpi(12f), 0, dpi(12f), 0)
            }
        )

        root = FrameLayout(this)
        root.addView(
            screenRoot(column),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        overlay = buildOverlay()
        root.addView(
            overlay,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (l != ol || t != ot || r != or || b != ob) fitBoard()
        }
        return root
    }

    /**
     * Keeps the board a square that fills the width: on a tall screen the spare height goes
     * to the spacers around the board, on a short one the board shrinks to fit.
     */
    private fun fitBoard() {
        if (!::root.isInitialized || root.width <= 0 || root.height <= 0) return
        var fixed = column.paddingTop + column.paddingBottom
        for (i in 0 until column.childCount) {
            val child = column.getChildAt(i)
            if (child === boardHost || child === spacerTop || child === spacerBottom) continue
            val lp = child.layoutParams as LinearLayout.LayoutParams
            fixed += lp.topMargin + lp.bottomMargin + (if (lp.height > 0) lp.height else child.measuredHeight)
        }
        val boardLp = boardHost.layoutParams as LinearLayout.LayoutParams
        fixed += boardLp.topMargin + boardLp.bottomMargin
        val side = min(root.width, max(dpi(140f), root.height - fixed))
        if (boardLp.width != side || boardLp.height != side) {
            boardLp.width = side
            boardLp.height = side
            boardLp.gravity = Gravity.CENTER_HORIZONTAL
            boardHost.layoutParams = boardLp
        }
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val back = IconButton(this, R.drawable.ic_back, Palette.text)
        back.contentDescription = "Back to home"
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dpi(36f), dpi(36f)))

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(10f), 0, dpi(6f), 0)
        }
        modeChip = label("", 8.5f, Palette.accent, "sans-serif-medium", 0.20f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        statusText = label("", 11.5f, Palette.textDim, "sans-serif-medium", 0.05f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titles.addView(modeChip)
        titles.addView(
            statusText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.topMargin = dpi(2f)
            }
        )
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        glAvailable = GlSupport.available(this)
        use3d = glAvailable && store.board3d
        modeButton = IconButton(this, R.drawable.ic_cube, Palette.text)
        modeButton.contentDescription = "Switch between the 2D and the 3D board"
        modeButton.visibility = if (glAvailable) View.VISIBLE else View.GONE
        modeButton.setOnClickListener { toggleBoardMode() }
        header.addView(modeButton, LinearLayout.LayoutParams(dpi(36f), dpi(36f)).also { it.rightMargin = dpi(6f) })

        val newButton = IconButton(this, R.drawable.ic_new, Palette.text)
        newButton.contentDescription = "New game"
        newButton.setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
        }
        header.addView(newButton, LinearLayout.LayoutParams(dpi(36f), dpi(36f)))

        return header
    }

    private fun buildPlayerPlate(opponent: Boolean): View {
        val plate = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Palette.card, 15f, Color.argb(22, 255, 255, 255), 1f)
            setPadding(dpi(12f), 0, dpi(8f), 0)
        }

        val name = label("", 13.5f, Palette.text, "sans-serif-medium", 0.02f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dpi(96f)
        }
        plate.addView(
            name,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.rightMargin = dpi(4f)
            }
        )

        val captured = CapturedRow(this)
        plate.addView(
            captured,
            LinearLayout.LayoutParams(0, dpi(20f), 1f).also {
                it.leftMargin = dpi(6f)
                it.rightMargin = dpi(8f)
            }
        )

        val clockView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("monospace", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Palette.textDim)
            includeFontPadding = false
            setPadding(dpi(9f), dpi(5f), dpi(9f), dpi(5f))
            background = rounded(Palette.cardHi, 10f)
            minWidth = dpi(58f)
        }
        plate.addView(
            clockView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        if (opponent) {
            topName = name
            topCaptured = captured
            topClock = clockView
        } else {
            bottomName = name
            bottomCaptured = captured
            bottomClock = clockView
        }
        return plate
    }

    private fun buildMoveStrip(): View {
        moveScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        moveText = label("", 10f, Palette.textDim, "monospace", 0.02f).apply {
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
        }
        moveScroll.addView(
            moveText,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        return moveScroll
    }

    private fun buildDock(): View {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Palette.card, 24f, Color.argb(22, 255, 255, 255), 1f)
            setPadding(dpi(8f), dpi(5f), dpi(8f), dpi(5f))
        }

        pauseButton = IconButton(this, R.drawable.ic_pause, Palette.text).apply {
            contentDescription = "Pause the game"
            setOnClickListener { togglePause() }
        }
        undoButton = IconButton(this, R.drawable.ic_undo, Palette.text).apply {
            contentDescription = "Undo move"
            setOnClickListener { undoMove() }
        }
        hintButton = IconButton(this, R.drawable.ic_hint, Palette.text).apply {
            contentDescription = "Hint"
            setOnClickListener { showHint() }
        }
        flipButton = IconButton(this, R.drawable.ic_flip, Palette.text).apply {
            contentDescription = "Flip board"
            setOnClickListener {
                flipped = !flipped
                board.flipped = flipped
                refreshUi()
            }
        }
        val resignButton = IconButton(this, R.drawable.ic_flag, Palette.text).apply {
            contentDescription = "Resign"
            setOnClickListener { confirmResign() }
        }

        val buttons = listOf(pauseButton, undoButton, hintButton, flipButton, resignButton)
        for (b in buttons) {
            dock.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        return dock
    }

    private fun buildOverlay(): FrameLayout {
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(215, 5, 8, 12))
            visibility = View.GONE
            isClickable = true
            alpha = 0f
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpi(22f), dpi(26f), dpi(22f), dpi(20f))
            background = rounded(Palette.card, 28f, Color.argb(50, 242, 178, 74), 1f)
        }
        overlayCard = card

        overlayTitle = title("", 32f, Palette.text, 0.12f).apply { gravity = Gravity.CENTER }
        overlayDetail = label("", 13f, Palette.accent, "sans-serif-medium", 0.18f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpi(8f), 0, 0)
        }
        overlayNote = label("", 10.5f, Palette.textDim, "sans-serif", 0.02f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpi(10f), 0, dpi(12f))
        }
        overlaySummary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = rounded(Color.argb(120, 8, 11, 17), 14f, Color.argb(24, 255, 255, 255), 1f)
            setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(9f))
        }

        card.addView(overlayTitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(overlayDetail, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(overlayNote, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(
            overlaySummary,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.bottomMargin = dpi(14f)
            }
        )

        val rematchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rematch = pill("Rematch", true)
        rematch.setOnClickListener {
            hideResult()
            startNewGame()
        }
        val swap = pill("Swap sides", false)
        swap.setOnClickListener {
            hideResult()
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
        val home = pill("Home", false)
        home.setOnClickListener {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
            finish()
        }
        buttons.addView(overlayReview, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(6f) })
        buttons.addView(newGame, LinearLayout.LayoutParams(0, dpi(46f), 1f).also { it.rightMargin = dpi(6f) })
        buttons.addView(home, LinearLayout.LayoutParams(0, dpi(46f), 1f))
        card.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        frame.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).also {
                it.setMargins(dpi(14f), 0, dpi(14f), dpi(14f))
            }
        )
        return frame
    }

    /** Lifts the result card up from the bottom of the screen with a spring. */
    private fun showResult() {
        overlay.animate().cancel()
        overlayCard.animate().cancel()
        overlayTitle.animate().cancel()
        if (!Motion.enabled(this)) {
            overlay.alpha = 1f
            overlayCard.translationY = 0f
            overlayTitle.scaleX = 1f
            overlayTitle.scaleY = 1f
            overlay.visibility = View.VISIBLE
            return
        }
        overlay.alpha = 0f
        overlayCard.translationY = dpi(520f).toFloat()
        overlay.visibility = View.VISIBLE
        overlayCard.post {
            if (overlay.visibility != View.VISIBLE) return@post
            overlayCard.animate().cancel()
            val from = if (overlayCard.height > 0) overlayCard.height + dpi(30f) else dpi(520f)
            overlayCard.translationY = from.toFloat()
            overlay.animate().alpha(1f).setDuration(200L).setInterpolator(DecelerateInterpolator()).start()
            overlayCard.animate().translationY(0f).setDuration(480L)
                .setInterpolator(OvershootInterpolator(1.05f)).start()
            overlayTitle.scaleX = 0.86f
            overlayTitle.scaleY = 0.86f
            overlayTitle.animate().scaleX(1f).scaleY(1f).setDuration(460L).setStartDelay(140L)
                .setInterpolator(OvershootInterpolator(1.5f)).start()
        }
    }

    private fun hideResult() {
        overlay.animate().cancel()
        overlayCard.animate().cancel()
        overlayTitle.animate().cancel()
        overlay.visibility = View.GONE
    }

    // ---------------------------------------------------------------- 2D / 3D

    private fun toggleBoardMode() {
        if (!glAvailable) return
        use3d = !use3d
        store.board3d = use3d
        applyBoard()
        Motion.pulse(modeButton)
    }

    /**
     * Shows the 2D or the 3D board and hands it the current position. The game, the
     * clocks and the engine are never touched: both views read the same GameState.
     */
    private fun applyBoard() {
        val show3d = use3d && glAvailable
        if (show3d) {
            val quality = GlSupport.quality(this, store.quality)
            val view = board3d ?: GlBoardView(this, quality, store.quality == QualityRules.AUTO).also { created ->
                created.onMove = { move -> onBoardMove(move) }
                boardHost.addView(
                    created,
                    0,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
                board3d = created
                qualitySetting = store.quality
            }
            view.visibility = View.VISIBLE
            board = view
            modeButton.setTint(Palette.accent)
            rebindBoard()
            refreshUi()
            // Cross-fade: the 2D board stays on top and fades away over the 3D board.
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
            rebindBoard()
            refreshUi()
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

    /**
     * The quality setting can be changed in the Settings screen. When it differs from the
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
        cancelSearch()
        if (swapSides) {
            if (mode == Mode.VS_AI) {
                humanColor = if (humanColor == WHITE) BLACK else WHITE
            } else {
                flipped = !flipped
            }
        }
        setStartPosition()
        sanHistory.clear()
        moveHistory.clear()
        moveThinkMs.clear()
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
        hideResult()

        clock = if (control.timed) GameClock(control, game.side).also { it.start(SystemClock.uptimeMillis()) } else null

        refreshUi()
        beginThinkTurn()
        maybeStartEngine()
    }

    private fun normalizeFen(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        val probe = GameState()
        if (!probe.setFen(text)) return ""
        val normalized = probe.toFen()
        return if (normalized == STANDARD_FEN) "" else normalized
    }

    private fun setStartPosition() {
        if (startFen.isEmpty() || !game.setFen(startFen)) game.setupStart()
    }

    private fun onBoardMove(move: Int) {
        if (paused || thinking || gameOver) return
        if (mode == Mode.VS_AI && game.side != humanColor) return
        if (!game.isLegal(move)) return
        applyMove(move)
    }

    /**
     * The Pause control: stops both clocks and locks the board for as long as it is on.
     * The button becomes Resume and hands the clock back to the side to move, with the
     * increments exactly as they were.
     */
    private fun togglePause() {
        if (gameOver) return
        if (!paused) {
            if (thinking) return
            paused = true
            val now = SystemClock.uptimeMillis()
            pauseThink(now)
            clock?.pause(now)
        } else {
            paused = false
            val now = SystemClock.uptimeMillis()
            clock?.resume(now)
            resumeThink(now)
        }
        refreshUi()
        Motion.pulse(pauseButton)
    }

    /** Keeps the pause button in step: Pause while the game runs, Resume while it is paused. */
    private fun paintPause() {
        pauseButton.setIcon(if (paused) R.drawable.ic_play else R.drawable.ic_pause)
        pauseButton.setFilled(paused)
        pauseButton.setTint(if (paused) Palette.bg else Palette.text)
        pauseButton.contentDescription = if (paused) "Resume the game" else "Pause the game"
    }

    private fun applyMove(move: Int) {
        val mover = game.side
        moveThinkMs.add(takeThinkMs())
        val notation = san(game, move)
        board.clearHint()

        val capture = game.board[Mv.to(move)] != EMPTY || Mv.flag(move) == Mv.EN_PASSANT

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
                game.inCheck(game.side) -> {
                    Sounds.play(SoundEvent.CHECK)
                    Haptics.playCheck(boardHost)
                }
                capture -> {
                    Sounds.play(SoundEvent.CAPTURE)
                    Haptics.play(boardHost, true)
                }
                else -> {
                    Sounds.play(SoundEvent.MOVE)
                    Haptics.play(boardHost, false)
                }
            }
            beginThinkTurn()
            maybeStartEngine()
        }
        refreshUi()
    }

    /** Stops the search that is running, if any, keeping the last finished depth. */
    private fun cancelSearch() {
        activeSearch?.cancel()
        activeSearch = null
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
        cancelSearch()
        val engine = Engine(level)
        activeSearch = engine
        engineExecutor.execute {
            val move = try {
                engine.findBestMove(snapshot)
            } catch (t: Throwable) {
                0
            }
            runOnUiThread {
                if (activeSearch === engine) activeSearch = null
                if (myGeneration != generation) return@runOnUiThread
                thinking = false
                if (move != 0 && game.isLegal(move)) {
                    applyMove(move)
                } else {
                    checkEnd()
                    refreshUi()
                }
            }
        }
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
        generation++
        cancelSearch()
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
        val pendingThink = takeThinkMs()
        val summary = summarizeGame(moveHistory, moveThinkMs, control.timed, game.side, pendingThink)
        overlayTitle.text = title
        overlayDetail.text = detail.uppercase()
        overlayNote.text = noteFor(title, detail)
        fillSummary(summary)
        overlayReview.visibility = if (moveHistory.isEmpty()) View.GONE else View.VISIBLE
        showResult()

        store.recordFinished(resultTag, humanColor, mode == Mode.VS_AI)
        Sounds.play(SoundEvent.END)
        Haptics.playEnd(boardHost)
        persist(true)
        refreshUi()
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

    /** Fills the compact summary panel inside the result card from the finished game. */
    private fun fillSummary(summary: GameSummary) {
        overlaySummary.removeAllViews()
        val grid = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        grid.addView(
            summaryStat("MOVES", summary.moves.toString()),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        grid.addView(
            summaryStat("CAPTURES", summary.captures.toString()),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        overlaySummary.addView(
            grid,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val divider = View(this).apply { setBackgroundColor(Color.argb(22, 255, 255, 255)) }
        overlaySummary.addView(
            divider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)).also {
                it.topMargin = dpi(8f)
                it.bottomMargin = dpi(3f)
            }
        )
        overlaySummary.addView(
            summaryRow("CHECKS", "White ${summary.whiteChecks} · Black ${summary.blackChecks}"),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        if (summary.timed) {
            overlaySummary.addView(
                summaryRow(
                    "LONGEST THINK",
                    "White ${formatClockMs(summary.whiteLongestThinkMs)} · Black ${formatClockMs(summary.blackLongestThinkMs)}"
                ),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            overlaySummary.addView(
                summaryRow(
                    "TIME USED",
                    "White ${formatClockMs(summary.whiteTimeUsedMs)} · Black ${formatClockMs(summary.blackTimeUsedMs)}"
                ),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        overlaySummary.visibility = View.VISIBLE
    }

    private fun summaryStat(caption: String, value: String): View {
        val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        cell.addView(label(caption, 8f, Palette.textDim, "sans-serif-medium", 0.18f))
        cell.addView(
            title(value, 18f, Palette.text, 0.02f).apply {
                setPadding(0, dpi(1f), 0, 0)
            }
        )
        return cell
    }

    private fun summaryRow(caption: String, value: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpi(4f), 0, 0)
        }
        row.addView(
            label(caption, 8.5f, Palette.textDim, "sans-serif-medium", 0.16f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            label(value, 11f, Palette.text, "sans-serif-medium", 0.01f).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return row
    }

    /** Resign asks first: the button opens this confirmation instead of ending the game. */
    private fun confirmResign() {
        if (gameOver) return
        AlertDialog.Builder(this)
            .setTitle("Resign?")
            .setMessage("This ends the game as a loss.")
            .setPositiveButton("Resign") { _, _ -> resign() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun resign() {
        if (gameOver) return
        generation++
        cancelSearch()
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
        cancelSearch()
        hideResult()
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
        while (moveThinkMs.size > moveHistory.size) {
            moveThinkMs.removeAt(moveThinkMs.size - 1)
        }
        while (moveThinkMs.size < moveHistory.size) {
            moveThinkMs.add(0L)
        }
        clock?.resume(SystemClock.uptimeMillis())
        beginThinkTurn()
        refreshUi()
    }

    private fun showHint() {
        if (paused || thinking || gameOver) return
        val snapshot = game.clone()
        val myGeneration = generation
        thinking = true
        refreshUi()
        cancelSearch()
        val engine = Engine(Difficulty.MEDIUM)
        activeSearch = engine
        engineExecutor.execute {
            val move = try {
                engine.findBestMove(snapshot)
            } catch (t: Throwable) {
                0
            }
            runOnUiThread {
                if (activeSearch === engine) activeSearch = null
                if (myGeneration != generation) return@runOnUiThread
                thinking = false
                if (move != 0) board.showHint(move)
                refreshUi()
            }
        }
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
        val name = if (opponent) topName else bottomName
        val captured = if (opponent) topCaptured else bottomCaptured

        val isAi = mode == Mode.VS_AI && color != humanColor
        val displayName = if (isAi) aiName() else if (mode == Mode.VS_AI) "You" else sideName(color)
        name.text = displayName

        val mine = capturedPieces(color)
        captured.pieces = mine
        captured.advantage = advantageFor(color)
        captured.invalidate()
    }

    private fun paintClocks() {
        if (!::topClock.isInitialized) return
        val c = clock
        if (c == null || !c.timed) {
            topClock.visibility = View.GONE
            bottomClock.visibility = View.GONE
            return
        }
        topClock.visibility = View.VISIBLE
        bottomClock.visibility = View.VISIBLE
        paintClock(topClock, c, topColor)
        paintClock(bottomClock, c, bottomColor)
    }

    private fun paintClock(view: TextView, c: GameClock, color: Int) {
        val ms = c.remaining(color)
        view.text = formatClockMs(ms)
        val active = !gameOver && !paused && c.active == color
        view.setTextColor(
            when {
                gameOver -> Palette.textDim
                ms < 10_000 -> Palette.coral
                active -> Palette.text
                else -> Palette.textDim
            }
        )
        view.alpha = if (active || gameOver) 1f else 0.72f
    }

    /**
     * A soft tick on each whole second left of the active clock once it is down to its last
     * ten seconds. It goes through the same Sound switch as every other tone, and plays
     * once per second no matter how fast the ticker runs.
     */
    private fun maybeTickCountdown() {
        val c = clock
        if (c == null || !c.timed || gameOver) {
            countdownBucket = -1
            countdownColor = -1
            return
        }
        if (paused) return
        val color = c.active
        val ms = c.remaining(color)
        if (ms <= 0L || ms > 10_000L) {
            countdownBucket = -1
            countdownColor = -1
            return
        }
        val bucket = ((ms + 999L) / 1000L).toInt()
        if (bucket != countdownBucket || color != countdownColor) {
            countdownBucket = bucket
            countdownColor = color
            Sounds.play(SoundEvent.COUNTDOWN)
        }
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
        if (startFen.isNotEmpty()) {
            sb.append("[SetUp \"1\"]\n")
            sb.append("[FEN \"").append(startFen).append("\"]\n")
        }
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
        val remaining = clock
        val savedWhite = if (control.timed && remaining != null) remaining.remaining(WHITE).coerceAtLeast(0L) else -1L
        val savedBlack = if (control.timed && remaining != null) remaining.remaining(BLACK).coerceAtLeast(0L) else -1L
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
            timeControl = control.key,
            whiteMs = savedWhite,
            blackMs = savedBlack,
            startFen = startFen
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
        startFen = normalizeFen(archived.startFen)

        generation++
        setStartPosition()
        sanHistory.clear()
        moveHistory.clear()
        moveThinkMs.clear()
        keyHistory.clear()
        keyHistory.add(game.positionKey())
        for (m in archived.moves) {
            if (!game.isLegal(m)) break
            val notation = san(game, m)
            game.makeMove(m)
            moveHistory.add(m)
            moveThinkMs.add(0L)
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
        hideResult()

        if (moveHistory.isNotEmpty()) {
            val last = moveHistory[moveHistory.size - 1]
            board.setLastMove(Mv.from(last), Mv.to(last))
        }

        clock = if (control.timed) {
            GameClock(control, game.side, archived.whiteMs, archived.blackMs).also {
                it.start(SystemClock.uptimeMillis())
            }
        } else null
        beginThinkTurn()
    }

    private fun openReview() {
        if (moveHistory.isEmpty()) return
        startActivity(ReviewActivity.intent(this, moveHistory.toIntArray(), startFen))
    }

    companion object {
        const val EXTRA_VS_AI = "vs_ai"
        const val EXTRA_DIFFICULTY = "difficulty"
        const val EXTRA_COLOR = "color"
        const val EXTRA_TIME = "time"
        const val EXTRA_RESUME_ID = "resume_id"
        const val EXTRA_START_FEN = "start_fen"

        private const val TICK_MS = 100L
        private val START_COUNTS = intArrayOf(0, 8, 2, 2, 2, 1, 1)
        private val STANDARD_FEN = GameState().toFen()
    }
}
