package com.gambit.chess

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.gambit.chess.data.GameStore
import com.gambit.chess.data.localEpochDay
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.WHITE
import com.gambit.chess.gl.GlBoardView
import com.gambit.chess.gl.GlSupport
import com.gambit.chess.gl.QualityRules
import com.gambit.chess.ui.BoardView
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.Haptics
import com.gambit.chess.ui.IconButton
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Motion
import com.gambit.chess.ui.Palette
import com.gambit.chess.ui.PieceArt
import com.gambit.chess.ui.brassFill
import com.gambit.chess.ui.dp
import com.gambit.chess.ui.dpi
import com.gambit.chess.ui.iconView
import com.gambit.chess.ui.label
import com.gambit.chess.ui.panel
import com.gambit.chess.ui.prepareWindow
import com.gambit.chess.ui.rounded
import com.gambit.chess.ui.title
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The home screen: one bold start screen. The 3D board turns slowly behind a giant knight
 * and the wordmark, one large Play button brings the player to the game, and the daily
 * puzzle and the library sit quietly underneath. Settings is in the top corner.
 */
class MainActivity : Activity() {

    private lateinit var store: GameStore

    private lateinit var heroHost: FrameLayout
    private lateinit var stage: StageView
    private lateinit var heroPiece: HeroPieceView
    private lateinit var puzzleCaption: TextView

    private var hero3d: GlBoardView? = null
    private var hero2d: BoardView? = null
    private var heroQualityKey: String = ""

    private var orbit: ValueAnimator? = null
    private var pieceFloat: ObjectAnimator? = null
    private var pieceTilt: ObjectAnimator? = null

    private var heroHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareWindow()
        store = GameStore(this)
        Haptics.enabled = store.haptics
        PieceArt.style = store.pieceStyle
        PieceArt.material = Material.byIndex(store.pieceMaterial)

        val metrics = resources.displayMetrics
        heroHeight = min((metrics.heightPixels * 0.64f).toInt(), dpi(600f)).coerceAtLeast(dpi(360f))

        val root = FrameLayout(this).apply { setBackgroundColor(Palette.bg) }

        heroHost = FrameLayout(this)
        root.addView(heroHost, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heroHeight, Gravity.TOP))
        buildHero()

        // A plain curtain over the board fades away once the screen opens.
        val curtain = View(this).apply { setBackgroundColor(Palette.bg) }
        root.addView(curtain, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heroHeight, Gravity.TOP))

        stage = StageView(this).apply { heroCut = heroHeight }
        root.addView(stage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val pieceSize = min(dpi(204f), (metrics.widthPixels * 0.52f).toInt())
        heroPiece = HeroPieceView(this)
        root.addView(
            heroPiece,
            FrameLayout.LayoutParams(pieceSize, pieceSize, Gravity.TOP or Gravity.CENTER_HORIZONTAL).also {
                it.topMargin = (heroHeight * 0.42f - pieceSize / 2f).toInt().coerceAtLeast(dpi(30f))
            }
        )

        val settings = IconButton(this, R.drawable.ic_settings, Palette.text).apply {
            contentDescription = "Settings"
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        root.addView(
            settings,
            FrameLayout.LayoutParams(dpi(44f), dpi(44f), Gravity.TOP or Gravity.END).also {
                it.topMargin = dpi(10f)
                it.rightMargin = dpi(16f)
            }
        )

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dpi(14f))
        }
        root.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // The spacer drops the wordmark and the controls to the lower half of the screen.
        content.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(24f), 0, dpi(24f), 0)
        }
        val crest = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        crest.addView(
            View(this).apply { background = rounded(Palette.accentDeep, 2f) },
            LinearLayout.LayoutParams(dpi(22f), dpi(2f))
        )
        crest.addView(
            iconView(R.drawable.ic_gambit_mark, Palette.accent, 22f),
            LinearLayout.LayoutParams(dpi(22f), dpi(22f)).also {
                it.leftMargin = dpi(7f)
                it.rightMargin = dpi(7f)
            }
        )
        crest.addView(
            View(this).apply { background = rounded(Palette.accentDeep, 2f) },
            LinearLayout.LayoutParams(dpi(22f), dpi(2f))
        )
        titleBox.addView(
            crest,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.bottomMargin = dpi(4f)
            }
        )
        val wordmark = title("GAMBIT", 50f, Palette.text, 0.14f)
        titleBox.addView(wordmark)
        val tagline = label("CHESS · TRAIN · PLAY", 9f, Palette.accent, "sans-serif-medium", 0.34f).apply {
            setPadding(0, dpi(6f), 0, 0)
        }
        titleBox.addView(tagline)
        content.addView(titleBox)

        val play = TextView(this).apply {
            text = "PLAY"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            letterSpacing = 0.20f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Palette.bg)
            background = playBackground()
            isClickable = true
            isFocusable = true
            contentDescription = "Play"
            setOnClickListener { startActivity(Intent(this@MainActivity, SetupActivity::class.java)) }
        }
        content.addView(
            play,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(64f)).also {
                it.setMargins(dpi(24f), dpi(22f), dpi(24f), 0)
            }
        )

        val entries = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        puzzleCaption = label(puzzleLine(store.puzzleState().activeStreak(localEpochDay())), 10.5f, Palette.textDim, "sans-serif", 0.01f)
        val puzzles = quietEntry(R.drawable.ic_puzzle, Palette.accent, "Puzzles", puzzleCaption) {
            startActivity(Intent(this@MainActivity, PuzzlesActivity::class.java))
        }
        val library = quietEntry(
            R.drawable.ic_library,
            Palette.mint,
            "Library",
            label("Saved and finished games", 10.5f, Palette.textDim, "sans-serif", 0.01f)
        ) {
            startActivity(Intent(this@MainActivity, LibraryActivity::class.java))
        }
        entries.addView(puzzles, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(64f)))
        entries.addView(
            library,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(64f)).also {
                it.topMargin = dpi(10f)
            }
        )
        content.addView(
            entries,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dpi(12f), dpi(10f), dpi(12f), 0)
            }
        )

        Motion.press(play)

        val coldStart = savedInstanceState == null
        val splash = if (coldStart && Motion.enabled(this)) buildSplash() else null
        if (splash != null) {
            root.addView(
                splash,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }
        setContentView(root)

        val contentEnter = {
            if (Motion.enabled(this)) {
                curtain.animate().alpha(0f).setDuration(800L).setStartDelay(60L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { curtain.visibility = View.GONE }
                    .start()
            } else {
                curtain.visibility = View.GONE
            }
            Motion.pop(heroPiece, 60L)
            Motion.enter(this, 120L, 70L, 16f, wordmark, tagline, play, puzzles, library, settings)
        }

        if (splash != null) {
            val overlay = splash
            val markBox = overlay.getChildAt(0)
            markBox.alpha = 0f
            markBox.scaleX = 0.88f
            markBox.scaleY = 0.88f
            markBox.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(360L)
                .setInterpolator(DecelerateInterpolator())
                .start()
            root.postDelayed({
                if (isFinishing || isDestroyed) return@postDelayed
                contentEnter()
                markBox.animate()
                    .alpha(0f)
                    .scaleX(1.06f)
                    .scaleY(1.06f)
                    .setDuration(300L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                overlay.animate()
                    .alpha(0f)
                    .setDuration(340L)
                    .setStartDelay(30L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { root.removeView(overlay) }
                    .start()
            }, SPLASH_HOLD_MS)
        } else {
            contentEnter()
        }
        startAmbient()
    }

    /** The launch splash: the Gambit mark over a soft amber glow on the dark room. */
    private fun buildSplash(): FrameLayout {
        val splash = FrameLayout(this).apply {
            setBackgroundColor(Palette.bg)
            isClickable = true
        }
        val markBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        markBox.addView(SplashMarkView(this), LinearLayout.LayoutParams(dpi(148f), dpi(148f)))
        val markName = title("GAMBIT", 14f, Palette.text, 0.42f).apply {
            gravity = Gravity.CENTER
            alpha = 0.88f
        }
        markBox.addView(
            markName,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.topMargin = dpi(4f)
            }
        )
        splash.addView(
            markBox,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        return splash
    }

    private companion object {
        /** How long the mark rests before the splash eases into the home screen. */
        const val SPLASH_HOLD_MS = 680L
    }

    override fun onResume() {
        super.onResume()
        Haptics.enabled = store.haptics
        if (store.quality != heroQualityKey) buildHero()
        applyTheme()
        hero3d?.onResume()
        startAmbient()
    }

    override fun onPause() {
        orbit?.let { if (it.isStarted && !it.isPaused) it.pause() }
        pieceFloat?.let { if (it.isStarted && !it.isPaused) it.pause() }
        pieceTilt?.let { if (it.isStarted && !it.isPaused) it.pause() }
        hero3d?.onPause()
        super.onPause()
    }

    // ---------------------------------------------------------------- hero

    /** Puts the live board in the hero: the 3D board when the device can draw it. */
    private fun buildHero() {
        orbit?.cancel()
        orbit = null
        hero3d?.onPause()
        heroHost.removeAllViews()
        hero3d = null
        hero2d = null
        heroQualityKey = store.quality

        val palette = BoardThemes.byIndex(store.boardTheme)
        val boardFinish = Material.byIndex(store.boardMaterial)
        val pieceFinish = Material.byIndex(store.pieceMaterial)

        if (GlSupport.available(this)) {
            val view = GlBoardView(
                this,
                GlSupport.quality(this, store.quality),
                store.quality == QualityRules.AUTO
            ).apply {
                theme = palette
                boardMaterial = boardFinish
                pieceMaterial = pieceFinish
                interactive = false
                state = GameState()
            }
            hero3d = view
            heroHost.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            val view = BoardView(this).apply {
                theme = palette
                boardMaterial = boardFinish
                showCoordinates = false
                interactive = false
                state = GameState()
            }
            hero2d = view
            heroHost.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    /** Hands the stored palette, finishes and piece style to the board and the giant piece. */
    private fun applyTheme() {
        val pieceFinish = Material.byIndex(store.pieceMaterial)
        PieceArt.style = store.pieceStyle
        PieceArt.material = pieceFinish

        val palette = BoardThemes.byIndex(store.boardTheme)
        val boardFinish = Material.byIndex(store.boardMaterial)
        hero2d?.theme = palette
        hero2d?.boardMaterial = boardFinish
        hero2d?.invalidate()
        hero3d?.theme = palette
        hero3d?.boardMaterial = boardFinish
        hero3d?.pieceMaterial = pieceFinish

        heroPiece.invalidate()
        puzzleCaption.text = puzzleLine(store.puzzleState().activeStreak(localEpochDay()))
    }

    private fun puzzleLine(streak: Int): String =
        if (streak > 0) "Daily tactic · $streak-day streak" else "One tactic a day"

    // ---------------------------------------------------------------- motion

    /** The slow turn of the board and the float of the knight, running while home is open. */
    private fun startAmbient() {
        if (!Motion.enabled(this)) {
            heroPiece.translationY = 0f
            heroPiece.rotation = 0f
            return
        }
        if (orbit == null) {
            hero3d?.let { board ->
                orbit = ValueAnimator.ofFloat(-24f, 336f).apply {
                    duration = 64_000L
                    interpolator = LinearInterpolator()
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.RESTART
                    addUpdateListener { board.setAzimuth(it.animatedValue as Float) }
                    start()
                }
            }
        } else if (orbit?.isPaused == true) {
            orbit?.resume()
        }
        if (pieceFloat == null) {
            pieceFloat = ObjectAnimator.ofFloat(heroPiece, "translationY", -dp(6f), dp(9f)).apply {
                duration = 3500L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
            pieceTilt = ObjectAnimator.ofFloat(heroPiece, "rotation", -4f, 4f).apply {
                duration = 5400L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        } else {
            if (pieceFloat?.isPaused == true) pieceFloat?.resume()
            if (pieceTilt?.isPaused == true) pieceTilt?.resume()
        }
    }

    private fun playBackground(): GradientDrawable = brassFill(22f)

    /** One quiet line of the start screen: an icon, a name, a small caption and a chevron. */
    private fun quietEntry(
        icon: Int,
        tint: Int,
        heading: String,
        caption: TextView,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(12f), 0, dpi(14f), 0)
            background = panel(18f, Palette.cardHi, Palette.card, Palette.line, 1f)
            isClickable = true
            isFocusable = true
            contentDescription = heading
            setOnClickListener { onClick() }
        }
        Motion.press(row)
        val badge = FrameLayout(this).apply {
            background = rounded(Palette.card, 12f, Palette.lineHi, 1f)
        }
        val glyph = iconView(icon, tint, 19f)
        badge.addView(glyph, FrameLayout.LayoutParams(dpi(19f), dpi(19f), Gravity.CENTER))
        row.addView(badge, LinearLayout.LayoutParams(dpi(38f), dpi(38f)))

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(title(heading, 15f, Palette.text, 0.03f))
        caption.maxLines = 1
        caption.ellipsize = TextUtils.TruncateAt.END
        texts.addView(caption, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.topMargin = dpi(3f)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
            it.leftMargin = dpi(13f)
        })

        val chevron = iconView(R.drawable.ic_next, Palette.brass, 18f)
        row.addView(chevron, LinearLayout.LayoutParams(dpi(18f), dpi(18f)))
        return row
    }
}

/** The dark veil over the hero and the page below it: glows, top shade and the board fade. */
private class StageView(context: Context) : View(context) {

    var heroCut: Int = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var drift = 0.5f
    private var drawnDrift = -1f
    private var driftAnim: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startDrift()
    }

    override fun onDetachedFromWindow() {
        stopDrift()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) startDrift() else stopDrift()
    }

    /** The same slow parallax the other screens' backdrop gives behind the page. */
    private fun startDrift() {
        if (driftAnim != null) return
        if (!Motion.enabled(context)) {
            drift = 0.5f
            drawnDrift = -1f
            invalidate()
            return
        }
        driftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val phase = anim.animatedValue as Float
                if (abs(phase - drawnDrift) >= 0.004f) {
                    drift = phase
                    drawnDrift = phase
                    invalidate()
                }
            }
            start()
        }
    }

    private fun stopDrift() {
        driftAnim?.cancel()
        driftAnim = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cut = heroCut.toFloat().coerceIn(0f, h)
        val bg = Palette.bg

        // Below the hero the page is the same dark room as the other screens, with two
        // quiet pools of colour drifting against each other: amber and mint.
        paint.shader = null
        paint.color = bg
        canvas.drawRect(0f, cut, w, h, paint)

        val t = drift * 2f - 1f
        val sway = t * w * 0.035f
        val lift = t * (h - cut) * 0.05f

        paint.shader = RadialGradient(
            w * 0.88f - sway, cut + (h - cut) * 0.14f + lift, w * 0.9f,
            intArrayOf(Color.argb(42, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, cut, w, h, paint)

        paint.shader = RadialGradient(
            w * 0.02f + sway, h * 0.94f - lift, w * 0.85f,
            intArrayOf(Color.argb(30, 156, 88, 42), Color.argb(0, 156, 88, 42)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, cut, w, h, paint)
        paint.shader = null

        if (cut <= 0f) return

        // A warm veil keeps the board behind the giant piece and lets the piece stand out.
        paint.color = Color.argb(56, 14, 10, 7)
        canvas.drawRect(0f, 0f, w, cut, paint)

        // The top of the screen sinks into the dark so the corner button reads.
        val top = context.dp(112f)
        paint.shader = LinearGradient(
            0f, 0f, 0f, top,
            Color.argb(232, 14, 10, 7), Color.argb(0, 14, 10, 7),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, min(top, cut), paint)

        // And the board melts into the page just above the wordmark.
        val fade = max(cut * 0.58f, cut - context.dp(150f)).coerceAtMost(cut)
        paint.shader = LinearGradient(
            0f, fade, 0f, cut,
            Color.argb(0, 14, 10, 7), bg,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, fade, w, cut, paint)
        paint.shader = null
    }
}

/** The giant knight that floats in front of the turning board. */
private class HeroPieceView(context: Context) : View(context) {

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val radius = size * 0.5f
        glow.shader = RadialGradient(
            cx, cy + size * 0.08f, radius,
            intArrayOf(Color.argb(64, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + size * 0.08f, radius, glow)
        glow.shader = null
        PieceArt.draw(canvas, WHITE or KNIGHT, cx, cy, size * 1.06f)
    }
}

/** The Gambit mark over a soft amber glow on the launch splash. */
private class SplashMarkView(context: Context) : View(context) {

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = context.getDrawable(R.drawable.ic_gambit_mark)?.mutate()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) * 0.62f
        glow.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(Color.argb(88, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, glow)
        glow.shader = null
        val d = mark ?: return
        val size = min(w, h) * 0.62f
        val half = size / 2f
        d.setBounds(
            (cx - half).toInt(),
            (cy - half).toInt(),
            (cx + half).toInt(),
            (cy + half).toInt()
        )
        d.draw(canvas)
    }
}
