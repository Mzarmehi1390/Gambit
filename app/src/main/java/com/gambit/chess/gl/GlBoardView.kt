package com.gambit.chess.gl

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.GameState
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.Mv
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.colorOf
import com.gambit.chess.game.typeOf
import com.gambit.chess.ui.BoardSurface
import com.gambit.chess.ui.BoardTheme
import com.gambit.chess.ui.BoardThemes
import com.gambit.chess.ui.Material
import com.gambit.chess.ui.Motion as UiMotion
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private const val AMBER = 0xFFF2B24A.toInt()
private const val CORAL = 0xFFEE6B4D.toInt()
private const val MINT = 0xFF5AD2A8.toInt()
private const val FRAME_COLOR = 0xFF2A1B12.toInt()
private const val MARK_COLOR = 0xB8F2B24A.toInt()
private const val RING_COLOR = 0xA0EE6B4D.toInt()

/** One immutable snapshot of everything the renderer needs for a frame. */
internal class BoardFrame(
    val version: Int,
    val squares: IntArray,
    val colors: IntArray,
    val targets: IntArray,
    val captures: IntArray,
    val promoSquare: Int,
    val promoPieces: IntArray,
    val selected: Int,
    val checkSquare: Int
)

/** A move being played: the arc it travels, the piece and what it took. */
internal class MoveAnim(
    val from: Int,
    val to: Int,
    val piece: Int,
    val captured: Int,
    val capturedSquare: Int,
    val start: Long
)

/** The piece under the finger while it is dragged above the board. */
internal class DragPiece(val square: Int, val x: Float, val z: Float)

/** The camera the 3D board looks through: an orbit around the middle of the board. */
internal object Camera3D {
    const val FOV = 42f
    const val PITCH = 52.0
    const val TARGET_Y = 0.15f
    const val NEAR = 0.5f
    const val FAR = 90f

    const val MIN_PITCH = 35f
    const val MAX_PITCH = 80f
    const val MIN_ZOOM = 0.75f
    const val MAX_ZOOM = 1.8f

    /**
     * Radius that has to stay in view. It is the board half diagonal plus a little room,
     * so the board fills the width of the view instead of floating in the middle of it.
     */
    private const val RADIUS = 5.05f

    fun clampPitch(value: Float): Float = value.coerceIn(MIN_PITCH, MAX_PITCH)

    fun clampZoom(value: Float): Float = value.coerceIn(MIN_ZOOM, MAX_ZOOM)

    fun distance(aspect: Float, zoom: Float): Float {
        val halfV = Math.toRadians(FOV / 2.0)
        val halfH = atan(tan(halfV) * aspect)
        val half = min(halfV, halfH)
        return (RADIUS / sin(half)).toFloat() / zoom.coerceAtLeast(0.1f)
    }

    fun eye(aspect: Float, azimuthDeg: Float, pitchDeg: Float, zoom: Float): FloatArray {
        val out = FloatArray(3)
        eyeInto(out, aspect, azimuthDeg, pitchDeg, zoom)
        return out
    }

    /** Writes the camera position into [out] without allocating, for the render loop. */
    fun eyeInto(out: FloatArray, aspect: Float, azimuthDeg: Float, pitchDeg: Float, zoom: Float) {
        val d = distance(aspect, zoom)
        val pitch = Math.toRadians(clampPitch(pitchDeg).toDouble())
        val azimuth = Math.toRadians(azimuthDeg.toDouble())
        out[0] = (d * cos(pitch) * sin(azimuth)).toFloat()
        out[1] = (TARGET_Y + d * sin(pitch)).toFloat()
        out[2] = (d * cos(pitch) * cos(azimuth)).toFloat()
    }

    fun viewMatrix(
        out: FloatArray,
        aspect: Float,
        azimuthDeg: Float,
        pitchDeg: Float,
        zoom: Float
    ) {
        val e = eye(aspect, azimuthDeg, pitchDeg, zoom)
        Matrix.setLookAtM(out, 0, e[0], e[1], e[2], 0f, TARGET_Y, 0f, 0f, 1f, 0f)
    }
}

/**
 * The 3D board: a GLSurfaceView that draws the same [GameState] the 2D board draws, with
 * lit volumes for the pieces and the board. Tapping a square selects a piece or plays a
 * legal move; the selection, the last move, check and the legal targets are painted onto
 * the board surface itself.
 */
class GlBoardView @JvmOverloads constructor(
    context: Context,
    startQuality: Quality = Quality.BALANCED,
    autoQuality: Boolean = false
) : GLSurfaceView(context), BoardSurface {

    companion object {
        const val PROMO_SPACING = 0.44f
        const val PROMO_SCALE = 0.62f
        const val PROMO_Y = 0.04f

        /** How long a move flies, settles after landing and a captured piece takes to fall. */
        const val MOVE_MS = 220L
        const val SETTLE_MS = 150L
        const val TOPPLE_MS = 320L

        /** How far the idle camera drifts, in degrees, and how long its sway takes. */
        const val DRIFT_AZIMUTH = 2.4f
        const val DRIFT_PITCH = 0.7f
    }

    /** The profile the renderer runs at: resolution, shadows and anti-aliasing. */
    @Volatile
    internal var quality: Quality = startQuality
        private set

    /** True while the profile was picked for the device rather than chosen by the user. */
    private val autoPick = autoQuality

    private var gameState: GameState? = null
    private var themeValue: BoardTheme = BoardThemes.ALL[0]
    private var interactiveValue = true

    private var selected = -1
    private var targets: List<Int> = emptyList()
    private var lastFrom = -1
    private var lastTo = -1
    private var lastMoveStarted = 0L
    private var checkTracked = -1
    private var checkStarted = 0L
    private var hintFrom = -1
    private var hintTo = -1
    private var promoOptions: List<Int> = emptyList()
    private var version = 0

    /** The player's own notes: square highlights and arrows, read by the renderer's thread. */
    @Volatile
    internal var markCells = IntArray(64)
        private set

    @Volatile
    internal var markArrows = IntArray(0)
        private set

    /** The engine's best move, packed from/to, or -1 when hidden; read by the renderer. */
    @Volatile
    internal var bestMove = -1
        private set

    private var markMode = false
    private var markSquareTapped: ((Int) -> Unit)? = null
    private var markArrowDragged: ((Int, Int) -> Unit)? = null
    private var markDown = -1

    /** The position before the last published one: what a move took is read from here. */
    private var previousSquares: IntArray? = null
    private var skipNextAnimation = false
    private var dragSquare = -1
    private var dragging = false
    private var dragStartX = 0f
    private var dragStartY = 0f
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    @Volatile
    internal var anim: MoveAnim? = null
        private set

    @Volatile
    internal var drag: DragPiece? = null
        private set

    @Volatile
    internal var frame: BoardFrame? = null
        private set

    @Volatile
    internal var flip = false
        private set

    @Volatile
    internal var cameraAzimuth = 0f
        private set

    @Volatile
    internal var cameraPitch = Camera3D.PITCH.toFloat()
        private set

    @Volatile
    internal var cameraZoom = 1f
        private set

    private var orbiting = false
    private var orbitX = 0f
    private var orbitY = 0f
    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    /** How much of the idle camera drift is blended in right now: 0..1. */
    @Volatile
    internal var idleBlend = 0f

    private var lastInteraction = SystemClock.uptimeMillis()

    /** Two fingers zoom the board; the orbit keeps the camera inside its limits. */
    private val scaleDetector = android.view.ScaleGestureDetector(
        context,
        object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                cameraZoom = Camera3D.clampZoom(cameraZoom * detector.scaleFactor)
                requestRender()
                return true
            }
        }
    )

    @Volatile
    internal var boardFinish: Material = Material.WOOD
        private set

    @Volatile
    internal var pieceFinish: Material = Material.WOOD
        private set

    private val renderer = BoardRenderer(this)

    private val hintClear = Runnable {
        hintFrom = -1
        hintTo = -1
        publish()
    }

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        preserveEGLContextOnPause = true
        isFocusable = true
    }

    // ---------------------------------------------------------------- BoardSurface

    override var state: GameState?
        get() = gameState
        set(value) {
            gameState = value
            publish()
        }

    override var flipped: Boolean
        get() = flip
        set(value) {
            flip = value
            cameraAzimuth = if (value) 180f else 0f
            publish()
        }

    override var interactive: Boolean
        get() = interactiveValue
        set(value) {
            interactiveValue = value
            if (!value) {
                selected = -1
                targets = emptyList()
                promoOptions = emptyList()
                dragging = false
                dragSquare = -1
                drag = null
            }
            publish()
        }

    override var theme: BoardTheme
        get() = themeValue
        set(value) {
            themeValue = value
            publish()
        }

    /** The finish of the squares: wood, marble, ceramic, obsidian or ivory. */
    override var boardMaterial: Material
        get() = boardFinish
        set(value) {
            if (boardFinish == value) return
            boardFinish = value
            requestRender()
        }

    /** The finish of the pieces, the light and the dark side alike. */
    var pieceMaterial: Material
        get() = pieceFinish
        set(value) {
            if (pieceFinish == value) return
            pieceFinish = value
            requestRender()
        }

    override var onMove: ((Int) -> Unit)? = null

    override fun setLastMove(from: Int, to: Int) {
        lastFrom = from
        lastTo = to
        lastMoveStarted = SystemClock.uptimeMillis()
        publish()
    }

    override fun clearLastMove() {
        lastFrom = -1
        lastTo = -1
        lastMoveStarted = 0L
        checkTracked = -1
        checkStarted = 0L
        publish()
    }

    internal val lastMoveFrom: Int get() = lastFrom
    internal val lastMoveTo: Int get() = lastTo

    /** How strong the last-move bloom is at [now]: it fades to zero on its own. */
    internal fun lastMoveGlowEnvelope(now: Long): Float =
        if (lastFrom < 0 || lastTo < 0 || lastMoveStarted <= 0L) 0f
        else UiMotion.glowEnvelope(now - lastMoveStarted)

    /** How strong the check pulse is at [now]: it fades to zero on its own. */
    internal fun checkGlowEnvelope(now: Long): Float =
        if (checkTracked < 0 || checkStarted <= 0L) 0f
        else UiMotion.glowEnvelope(now - checkStarted)

    override fun showHint(move: Int, durationMs: Long) {
        hintFrom = Mv.from(move)
        hintTo = Mv.to(move)
        publish()
        removeCallbacks(hintClear)
        postDelayed(hintClear, durationMs)
    }

    override fun clearHint() {
        removeCallbacks(hintClear)
        hintFrom = -1
        hintTo = -1
        publish()
    }

    override fun setMarks(cells: IntArray, arrows: IntArray) {
        markCells = cells.copyOf(64)
        markArrows = arrows.copyOf()
        requestRender()
    }

    override fun setMarkMode(on: Boolean, onSquare: (Int) -> Unit, onArrow: (Int, Int) -> Unit) {
        markMode = on
        markSquareTapped = if (on) onSquare else null
        markArrowDragged = if (on) onArrow else null
        markDown = -1
        requestRender()
    }

    override fun setBestMove(from: Int, to: Int) {
        bestMove = if (from in 0..63 && to in 0..63 && from != to) (from shl 6) or to else -1
        requestRender()
    }

    /**
     * Starts the arc for the move that was just played. The board snapshot published
     * before this call still holds the position before the move, which is where the
     * travelling piece and the captured piece are read from.
     */
    override fun animateMove(from: Int, to: Int) {
        if (skipNextAnimation) {
            // The piece was dragged and dropped by hand: it is already where it landed.
            skipNextAnimation = false
            anim = null
            publish()
            return
        }
        val before = previousSquares
        var piece = before?.getOrNull(from) ?: EMPTY
        if (piece == EMPTY) piece = gameState?.board?.getOrNull(to) ?: EMPTY

        if (!UiMotion.enabled(context) || piece == EMPTY) {
            // Animations are turned off in the system settings: the piece is simply there.
            anim = null
            publish()
            return
        }

        var captured = before?.getOrNull(to) ?: EMPTY
        var capturedSquare = to
        if (captured == EMPTY && typeOf(piece) == PAWN && (from and 7) != (to and 7)) {
            val epSquare = (to and 7) or (from and 56)
            val ep = before?.getOrNull(epSquare) ?: EMPTY
            if (ep != EMPTY) {
                captured = ep
                capturedSquare = epSquare
            }
        }

        anim = if (piece == EMPTY) {
            null
        } else {
            MoveAnim(from, to, piece, captured, capturedSquare, SystemClock.uptimeMillis())
        }
        publish()
    }

    override fun cancelAnimation() {
        anim = null
        requestRender()
    }

    override fun refresh() {
        publish()
    }

    /** Steps one profile down when frames keep running slow. The setting is not touched. */
    internal fun stepDownQuality() {
        val next = QualityRules.stepDown(quality) ?: return
        quality = next
        requestRender()
    }

    /**
     * The GPU name is only readable once the GL context exists. When the profile was
     * picked for the device and the GPU turns out to be a slow one, it steps down once.
     */
    internal fun considerGpu(renderer: String?) {
        if (!autoPick || quality != Quality.HIGH) return
        if (!QualityRules.gpuIsSlow(renderer)) return
        quality = Quality.BALANCED
        requestRender()
    }

    /** The board is not on screen: the renderer lets go of its programs and buffers. */
    override fun onPause() {
        queueEvent { renderer.release() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        requestRender()
    }

    // ---------------------------------------------------------------- scene

    private fun publish() {
        val st = gameState
        val squares = IntArray(64)
        val colors = IntArray(64)
        var checkSquare = -1
        if (st != null) {
            System.arraycopy(st.board, 0, squares, 0, 64)
            val kingSquare = if (st.inCheck(st.side)) st.kingSquare(st.side) else -1
            checkSquare = kingSquare
            for (sq in 0..63) {
                val light = ((sq shr 3) + (sq and 7)) % 2 == 1
                var color = if (light) themeValue.light else themeValue.dark
                if (sq == lastFrom || sq == lastTo) color = BoardGeometry.blend(color, AMBER, 0.30f)
                if (sq == selected) color = BoardGeometry.blend(color, AMBER, 0.55f)
                if (sq == kingSquare) color = BoardGeometry.blend(color, CORAL, 0.45f)
                if (hintFrom >= 0 && (sq == hintFrom || sq == hintTo)) color = BoardGeometry.blend(color, MINT, 0.45f)
                colors[sq] = color
            }
        }

        if (checkSquare >= 0 && checkSquare != checkTracked) {
            checkTracked = checkSquare
            checkStarted = SystemClock.uptimeMillis()
        } else if (checkSquare < 0) {
            checkTracked = -1
        }

        val targetSquares = IntArray(targets.size) { Mv.to(targets[it]) }
        val captureSquares = ArrayList<Int>()
        for (move in targets) {
            val to = Mv.to(move)
            if (st != null && (st.board[to] != EMPTY || Mv.flag(move) == Mv.EN_PASSANT)) captureSquares.add(to)
        }

        val promoSquare = if (promoOptions.isNotEmpty()) Mv.to(promoOptions[0]) else -1
        val promoPieces = IntArray(promoOptions.size) { Mv.promo(promoOptions[it]) }

        previousSquares = frame?.squares
        version++
        frame = BoardFrame(
            version = version,
            squares = squares,
            colors = colors,
            targets = targetSquares,
            captures = captureSquares.toIntArray(),
            promoSquare = promoSquare,
            promoPieces = promoPieces,
            selected = selected,
            checkSquare = checkSquare
        )
        requestRender()
    }

    // ---------------------------------------------------------------- touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (markMode) return handleMarkTouch(event)
        if (!interactiveValue) return false
        lastInteraction = SystemClock.uptimeMillis()
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onPress(event)
            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger takes over: the piece goes back and the pinch zooms.
                dragging = false
                dragSquare = -1
                drag = null
                orbiting = false
                requestRender()
            }
            MotionEvent.ACTION_MOVE -> onTouchMove(event)
            MotionEvent.ACTION_POINTER_UP -> orbiting = false
            MotionEvent.ACTION_UP -> onRelease(event)
            MotionEvent.ACTION_CANCEL -> onRelease(null)
        }
        return true
    }

    /** While marking, a tap on a square calls back for the square, a drag for the arrow. */
    private fun handleMarkTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> markDown = squareAt(event.x, event.y)
            MotionEvent.ACTION_UP -> {
                val from = markDown
                markDown = -1
                if (from < 0) return true
                val to = squareAt(event.x, event.y)
                if (to == from) {
                    markSquareTapped?.invoke(from)
                } else if (to >= 0) {
                    markArrowDragged?.invoke(from, to)
                }
            }
            MotionEvent.ACTION_CANCEL -> markDown = -1
        }
        return true
    }

    private fun onPress(event: MotionEvent) {
        val st = gameState ?: return
        orbiting = false
        if (promoOptions.isNotEmpty()) {
            pickPromotion(event.x, event.y)
            return
        }
        dragStartX = event.x
        dragStartY = event.y
        dragging = false
        dragSquare = -1

        val square = squareAt(event.x, event.y)
        if (square < 0) {
            orbitX = event.x
            orbitY = event.y
            orbiting = true
            return
        }

        if (selected >= 0) {
            val move = targets.firstOrNull { Mv.to(it) == square }
            if (move != null) {
                if (Mv.promo(move) != 0) {
                    promoOptions = targets.filter { Mv.to(it) == Mv.to(move) }
                    selected = -1
                    targets = emptyList()
                    publish()
                } else {
                    commit(move)
                }
                return
            }
        }

        val piece = st.board[square]
        if (piece != EMPTY && colorOf(piece) == st.side) {
            selected = square
            targets = st.movesFrom(square)
            dragSquare = square
        } else {
            selected = -1
            targets = emptyList()
            // Nothing of ours under the finger: the board can be turned from here.
            orbitX = event.x
            orbitY = event.y
            orbiting = true
        }
        publish()
    }

    /**
     * One finger on a piece picks it up and carries it; one finger on empty board turns the
     * camera. Two fingers zoom instead of either.
     */
    private fun onTouchMove(event: MotionEvent) {
        if (scaleDetector.isInProgress) return

        if (dragSquare >= 0) {
            if (!dragging) {
                val dx = event.x - dragStartX
                val dy = event.y - dragStartY
                if (dx * dx + dy * dy > touchSlop * touchSlop) dragging = true
            }
            if (!dragging) return
            val point = boardPoint(event.x, event.y) ?: return
            drag = DragPiece(dragSquare, point[0], point[1])
            requestRender()
            return
        }

        if (orbiting) {
            val dx = event.x - orbitX
            val dy = event.y - orbitY
            orbitX = event.x
            orbitY = event.y
            cameraAzimuth = (cameraAzimuth - dx * 0.18f) % 360f
            cameraPitch = Camera3D.clampPitch(cameraPitch - dy * 0.12f)
            requestRender()
        }
    }

    private fun onRelease(event: MotionEvent?) {
        if (event != null) performClick()
        val wasDragging = dragging
        val wasOrbiting = orbiting
        dragging = false
        orbiting = false
        dragSquare = -1
        drag = null

        if (event != null && !wasDragging && !wasOrbiting) {
            // A second quick tap on the same spot puts the camera back to its default view.
            val now = SystemClock.uptimeMillis()
            val slop = 0.1f * min(width, height)
            val repeat = now - lastTapTime < 320L &&
                abs(event.x - lastTapX) < slop &&
                abs(event.y - lastTapY) < slop
            if (repeat) {
                resetCamera()
                lastTapTime = 0L
            } else {
                lastTapTime = now
                lastTapX = event.x
                lastTapY = event.y
            }
        }

        if (wasOrbiting || !wasDragging || event == null) {
            requestRender()
            return
        }

        val square = squareAt(event.x, event.y)
        val move = targets.firstOrNull { Mv.to(it) == square }
        if (move == null) {
            // Dropped away from a legal target: the piece returns to its square and the
            // legal-move markers stay up so the next tap can play one of them.
            publish()
            return
        }
        if (Mv.promo(move) != 0) {
            promoOptions = targets.filter { Mv.to(it) == Mv.to(move) }
            selected = -1
            targets = emptyList()
            publish()
            return
        }
        skipNextAnimation = true
        commit(move)
    }

    /** Back to the default three-quarter view of the side that is playing. */
    fun resetCamera() {
        cameraAzimuth = if (flip) 180f else 0f
        cameraPitch = Camera3D.PITCH.toFloat()
        cameraZoom = 1f
        requestRender()
    }

    /** Turns the camera around the board: the home screen spins the board behind its title. */
    fun setAzimuth(azimuthDeg: Float) {
        cameraAzimuth = azimuthDeg % 360f
        requestRender()
    }

    // ---------------------------------------------------------------- idle drift

    /** True while a move or a capture is still playing on the board. */
    internal fun animBusy(now: Long): Boolean {
        val a = anim ?: return false
        val elapsed = now - a.start
        val tail = if (a.captured != EMPTY) TOPPLE_MS else SETTLE_MS
        return elapsed < MOVE_MS + tail
    }

    /** The board is idle when no finger, drag, promotion or move is on it. */
    internal fun driftActive(now: Long): Boolean =
        UiMotion.enabled(context) &&
            !dragging && !orbiting && promoOptions.isEmpty() &&
            !animBusy(now) &&
            now - lastInteraction >= 600L

    /** The azimuth including the gentle idle sway. */
    internal fun effectiveAzimuth(now: Long): Float {
        val sway = (sin(now / 2400.0) * DRIFT_AZIMUTH * idleBlend).toFloat()
        return cameraAzimuth + sway
    }

    /** The pitch including the gentle idle sway. */
    internal fun effectivePitch(now: Long): Float {
        val nod = (sin(now / 3100.0 + 1.4) * DRIFT_PITCH * idleBlend).toFloat()
        return cameraPitch + nod
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun commit(move: Int) {
        selected = -1
        targets = emptyList()
        publish()
        onMove?.invoke(move)
    }

    private fun pickPromotion(x: Float, y: Float) {
        val options = promoOptions
        if (options.isEmpty()) return
        val centers = promoCenters()
        if (centers.size < options.size * 2) return

        var index = -1
        var best = Float.MAX_VALUE
        for (i in options.indices) {
            val dx = centers[i * 2] - x
            val dy = centers[i * 2 + 1] - y
            val d = dx * dx + dy * dy
            if (d < best) {
                best = d
                index = i
            }
        }
        val limit = 0.22f * min(width, height)
        if (index < 0 || best > limit * limit) {
            promoOptions = emptyList()
            publish()
            return
        }
        val move = options.getOrNull(index) ?: return
        promoOptions = emptyList()
        publish()
        onMove?.invoke(move)
    }

    // ---------------------------------------------------------------- picking

    private fun viewProjection(): FloatArray {
        val w = if (width > 0) width.toFloat() else 1f
        val h = if (height > 0) height.toFloat() else 1f
        val aspect = w / h
        val projection = FloatArray(16)
        val view = FloatArray(16)
        val now = SystemClock.uptimeMillis()
        Matrix.perspectiveM(projection, 0, Camera3D.FOV, aspect, Camera3D.NEAR, Camera3D.FAR)
        Camera3D.viewMatrix(view, aspect, effectiveAzimuth(now), effectivePitch(now), cameraZoom)
        val out = FloatArray(16)
        Matrix.multiplyMM(out, 0, projection, 0, view, 0)
        return out
    }

    private fun project(vp: FloatArray, x: Float, y: Float, z: Float): FloatArray {
        val point = floatArrayOf(x, y, z, 1f)
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, vp, 0, point, 0)
        if (clip[3] == 0f) return floatArrayOf(0f, 0f)
        val nx = clip[0] / clip[3]
        val ny = clip[1] / clip[3]
        return floatArrayOf((nx + 1f) * 0.5f * width, (1f - ny) * 0.5f * height)
    }

    /** Casts the touch onto the board plane and returns the point on it, or null. */
    private fun boardPoint(x: Float, y: Float): FloatArray? {
        if (width <= 0 || height <= 0) return null
        val vp = viewProjection()
        val inverse = FloatArray(16)
        if (!Matrix.invertM(inverse, 0, vp, 0)) return null

        val nx = 2f * x / width - 1f
        val ny = 1f - 2f * y / height
        val near = floatArrayOf(nx, ny, -1f, 1f)
        val far = floatArrayOf(nx, ny, 1f, 1f)
        val a = FloatArray(4)
        val b = FloatArray(4)
        Matrix.multiplyMV(a, 0, inverse, 0, near, 0)
        Matrix.multiplyMV(b, 0, inverse, 0, far, 0)
        if (a[3] == 0f || b[3] == 0f) return null

        val ax = a[0] / a[3]
        val ay = a[1] / a[3]
        val az = a[2] / a[3]
        val bx = b[0] / b[3]
        val by = b[1] / b[3]
        val bz = b[2] / b[3]

        val dy = by - ay
        if (dy >= -1e-5f && dy <= 1e-5f) return null
        val t = -ay / dy
        if (t < 0f) return null

        return floatArrayOf(ax + (bx - ax) * t, az + (bz - az) * t)
    }

    /** The square under the touch on the board plane, or -1 when it is off the board. */
    private fun squareAt(x: Float, y: Float): Int {
        val point = boardPoint(x, y) ?: return -1
        val file = floor(point[0] + BoardGeometry.HALF).toInt()
        val rank = floor(BoardGeometry.HALF - point[1]).toInt()
        if (file < 0 || file > 7 || rank < 0 || rank > 7) return -1
        return rank * 8 + file
    }

    private fun promoCenters(): FloatArray {
        if (promoOptions.isEmpty()) return FloatArray(0)
        val square = Mv.to(promoOptions[0])
        val vp = viewProjection()
        val cx = BoardGeometry.squareX(square)
        val cz = BoardGeometry.squareZ(square)
        val out = FloatArray(promoOptions.size * 2)
        for (i in promoOptions.indices) {
            val x = cx + (i - 1.5f) * PROMO_SPACING
            val p = project(vp, x, PROMO_Y + 0.3f, cz)
            out[i * 2] = p[0]
            out[i * 2 + 1] = p[1]
        }
        return out
    }
}

/** A vertex buffer and an index buffer for one mesh, owned by the GL thread. */
internal class GlMesh(data: MeshData) {

    private var vertexBuffer: FloatBuffer = allocateFloats(data.vertices.size, data.vertices)
    private var indexBuffer: ShortBuffer = allocateShorts(data.indices.size, data.indices)
    private var indexCount: Int = data.indices.size

    fun update(data: MeshData) {
        if (data.vertices.size == vertexBuffer.capacity()) {
            vertexBuffer.position(0)
            vertexBuffer.put(data.vertices)
            vertexBuffer.position(0)
        } else {
            vertexBuffer = allocateFloats(data.vertices.size, data.vertices)
        }
        if (data.indices.size != indexCount) {
            indexBuffer = allocateShorts(data.indices.size, data.indices)
            indexCount = data.indices.size
        }
    }

    fun draw(aPos: Int, aNormal: Int, aColor: Int) {
        if (indexCount == 0) return
        val stride = MeshData.FLOATS * 4
        vertexBuffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, vertexBuffer)
        vertexBuffer.position(3)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, stride, vertexBuffer)
        vertexBuffer.position(6)
        GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, stride, vertexBuffer)
        indexBuffer.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer)
    }

    private fun allocateFloats(size: Int, values: FloatArray): FloatBuffer {
        val buffer = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(values)
        buffer.position(0)
        return buffer
    }

    private fun allocateShorts(size: Int, values: ShortArray): ShortBuffer {
        val buffer = ByteBuffer.allocateDirect(size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        buffer.put(values)
        buffer.position(0)
        return buffer
    }
}

/** Compiles and links the two shaders the board and the pieces are drawn with. */
internal object GlProgram {

    fun build(vertexSource: String, fragmentSource: String): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        if (vertex == 0 || fragment == 0) return 0
        val program = GLES20.glCreateProgram()
        if (program == 0) return 0
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        if (status[0] == 0) {
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}

/**
 * Draws one frame: the lit board, the bevelled frame, the move markers and every piece as
 * a volumetric mesh. Nothing here decides the game; it only renders the snapshot the
 * board view publishes, so the rules and the engine stay the single source of truth.
 */
internal class BoardRenderer(private val view: GlBoardView) : GLSurfaceView.Renderer {

    private var surfaceW = 1
    private var surfaceH = 1

    /** True while the program and the meshes are alive; false after a release. */
    private var loaded = false

    private var program = 0
    private var aPos = 0
    private var aNormal = 0
    private var aColor = 0
    private var uViewProj = 0
    private var uModel = 0
    private var uBase = 0
    private var uLightDir = 0
    private var uLightColor = 0
    private var uFillDir = 0
    private var uFillColor = 0
    private var uRimColor = 0
    private var uRim = 0
    private var uFloorY = 0
    private var uAmbient = 0
    private var uEye = 0
    private var uSpecular = 0
    private var uShininess = 0
    private var uGrain = 0
    private var uMaterial = 0
    private var uAlpha = 0

    private var pieceLight = floatArrayOf(1f, 1f, 1f)
    private var pieceDark = floatArrayOf(0f, 0f, 0f)

    private var boardMesh: GlMesh? = null
    private var frameMesh: GlMesh? = null
    private val pieceMeshes = arrayOfNulls<GlMesh>(7)
    private var discMesh: GlMesh? = null
    private var ringMesh: GlMesh? = null
    private var shadowMesh: GlMesh? = null
    private var floorMesh: GlMesh? = null
    private var checkGlowMesh: GlMesh? = null
    private var moveGlowMesh: GlMesh? = null
    private var markMesh: GlMesh? = null
    private var shaftMesh: GlMesh? = null
    private var arrowHeadMesh: GlMesh? = null
    private val planColor = BoardGeometry.rgba(MINT)
    private val threatColor = BoardGeometry.rgba(CORAL)
    private val bestColor = BoardGeometry.rgba(AMBER)

    /** Offscreen target, used when the profile renders above or below the screen size. */
    private var fboId = 0
    private var fboTexture = 0
    private var fboDepth = 0
    private var fboW = 0
    private var fboH = 0

    private var blitProgram = 0
    private var blitPos = 0
    private var blitColor = 0
    private var blitTex = 0
    private var blitQuad: FloatBuffer? = null

    private val budget = FrameBudget(QualityRules.BUDGET_MS)
    private var lastFrameNs = 0L
    private var lastSoftNs = 0L
    private var continuous = false

    private var builtVersion = -1

    private val projection = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)
    private val eye = FloatArray(3)

    // Cached uniform state: a value the shader already holds is never uploaded twice.
    private var hasBase = false
    private val baseCache = FloatArray(3)
    private val eyeCache = FloatArray(3)
    private var hasEye = false
    private var rimCache = Float.NaN
    private var grainCache = Float.NaN
    private var specularCache = Float.NaN
    private var shininessCache = Float.NaN
    private var alphaCache = Float.NaN
    private var materialCache = Int.MIN_VALUE
    private var lastPieceFinish: Material? = null

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        loaded = false
        load()
    }

    /** Builds the program and every mesh the board draws; runs again after a release. */
    private fun load() {
        if (loaded) return
        program = GlProgram.build(VERTEX_SHADER, FRAGMENT_SHADER)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        aColor = GLES20.glGetAttribLocation(program, "aColor")
        uViewProj = GLES20.glGetUniformLocation(program, "uViewProj")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uBase = GLES20.glGetUniformLocation(program, "uBase")
        uLightDir = GLES20.glGetUniformLocation(program, "uLightDir")
        uLightColor = GLES20.glGetUniformLocation(program, "uLightColor")
        uFillDir = GLES20.glGetUniformLocation(program, "uFillDir")
        uFillColor = GLES20.glGetUniformLocation(program, "uFillColor")
        uRimColor = GLES20.glGetUniformLocation(program, "uRimColor")
        uRim = GLES20.glGetUniformLocation(program, "uRim")
        uFloorY = GLES20.glGetUniformLocation(program, "uFloorY")
        uAmbient = GLES20.glGetUniformLocation(program, "uAmbient")
        uEye = GLES20.glGetUniformLocation(program, "uEye")
        uSpecular = GLES20.glGetUniformLocation(program, "uSpecular")
        uShininess = GLES20.glGetUniformLocation(program, "uShininess")
        uGrain = GLES20.glGetUniformLocation(program, "uGrain")
        uMaterial = GLES20.glGetUniformLocation(program, "uMaterial")
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha")

        // The studio lights never change: upload them once with the program, not per frame.
        // A soft daytime key with a neutral fill and a quiet rim keeps the wood natural.
        GLES20.glUseProgram(program)
        GLES20.glUniform3f(uLightDir, 0.34f, 0.86f, 0.38f)
        GLES20.glUniform3f(uLightColor, 1.02f, 0.94f, 0.84f)
        GLES20.glUniform3f(uFillDir, -0.55f, 0.38f, -0.74f)
        GLES20.glUniform3f(uFillColor, 0.36f, 0.40f, 0.44f)
        GLES20.glUniform3f(uAmbient, 0.28f, 0.27f, 0.26f)
        GLES20.glUniform3f(uRimColor, 0.86f, 0.88f, 0.90f)
        GLES20.glUniform1f(uFloorY, BoardGeometry.FLOOR_Y)
        GLES20.glUseProgram(0)
        resetUniformCache()
        lastPieceFinish = null

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glClearColor(0.055f, 0.039f, 0.027f, 1f)

        boardMesh = GlMesh(BoardGeometry.board(IntArray(64) { 0xFF7C7C7C.toInt() }))
        frameMesh = GlMesh(BoardGeometry.frame(FRAME_COLOR))
        discMesh = GlMesh(BoardGeometry.disc(0.145f, MARK_COLOR))
        ringMesh = GlMesh(BoardGeometry.ring(0.335f, 0.405f, RING_COLOR))
        shadowMesh = GlMesh(BoardGeometry.disc(0.5f, 0xFF000000.toInt()))
        markMesh = GlMesh(BoardGeometry.square(0xFFFFFFFF.toInt()))
        shaftMesh = GlMesh(BoardGeometry.shaft(0xFFFFFFFF.toInt()))
        arrowHeadMesh = GlMesh(BoardGeometry.arrowHead(0xFFFFFFFF.toInt()))
        floorMesh = GlMesh(BoardGeometry.floor(0xFFFFFFFF.toInt()))
        checkGlowMesh = GlMesh(BoardGeometry.glowSquare(CORAL))
        moveGlowMesh = GlMesh(BoardGeometry.glowSquare(AMBER))
        for (type in 1..6) pieceMeshes[type] = GlMesh(Pieces.build(type))

        blitProgram = GlProgram.build(BLIT_VERTEX_SHADER, BLIT_FRAGMENT_SHADER)
        blitPos = GLES20.glGetAttribLocation(blitProgram, "aPos")
        blitColor = GLES20.glGetAttribLocation(blitProgram, "aColor")
        blitTex = GLES20.glGetUniformLocation(blitProgram, "uTex")
        blitQuad = buildBlitQuad()

        builtVersion = -1
        loaded = true
        view.considerGpu(GLES20.glGetString(GLES20.GL_RENDERER))
    }

    /** Drops every buffer and program: the board is not on screen. */
    fun release() {
        if (!loaded) return
        deleteTarget()
        if (program != 0) GLES20.glDeleteProgram(program)
        if (blitProgram != 0) GLES20.glDeleteProgram(blitProgram)
        program = 0
        blitProgram = 0
        boardMesh = null
        frameMesh = null
        discMesh = null
        ringMesh = null
        shadowMesh = null
        floorMesh = null
        checkGlowMesh = null
        moveGlowMesh = null
        markMesh = null
        shaftMesh = null
        arrowHeadMesh = null
        blitQuad = null
        for (i in pieceMeshes.indices) pieceMeshes[i] = null
        builtVersion = -1
        loaded = false
    }

    private fun buildBlitQuad(): FloatBuffer {
        // Two triangles as a strip: position in clip space, the texture coordinate rides
        // in the colour attribute so the same vertex layout works for the blit.
        val data = floatArrayOf(
            -1f, -1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f,
            1f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f,
            -1f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f,
            1f, 1f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 1f
        )
        return ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(data)
            position(0)
        }
    }

    /** Makes sure the offscreen target matches [width] x [height]; false when it cannot. */
    private fun ensureTarget(width: Int, height: Int): Boolean {
        if (fboId != 0 && fboW == width && fboH == height) return true
        deleteTarget()

        val texture = IntArray(1)
        GLES20.glGenTextures(1, texture, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val depth = IntArray(1)
        GLES20.glGenRenderbuffers(1, depth, 0)
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depth[0])
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, width, height)

        val framebuffer = IntArray(1)
        GLES20.glGenFramebuffers(1, framebuffer, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0])
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D, texture[0], 0
        )
        GLES20.glFramebufferRenderbuffer(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT,
            GLES20.GL_RENDERBUFFER, depth[0]
        )

        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            GLES20.glDeleteFramebuffers(1, framebuffer, 0)
            GLES20.glDeleteRenderbuffers(1, depth, 0)
            GLES20.glDeleteTextures(1, texture, 0)
            fboId = 0
            return false
        }

        fboId = framebuffer[0]
        fboTexture = texture[0]
        fboDepth = depth[0]
        fboW = width
        fboH = height
        return true
    }

    private fun deleteTarget() {
        if (fboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        if (fboDepth != 0) GLES20.glDeleteRenderbuffers(1, intArrayOf(fboDepth), 0)
        if (fboTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTexture), 0)
        fboId = 0
        fboTexture = 0
        fboDepth = 0
        fboW = 0
        fboH = 0
    }

    /** Draws the offscreen picture over the whole screen, scaled down by the filter. */
    private fun blit() {
        val quad = blitQuad ?: return
        if (blitProgram == 0) return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(blitProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexture)
        GLES20.glUniform1i(blitTex, 0)
        GLES20.glEnableVertexAttribArray(blitPos)
        GLES20.glEnableVertexAttribArray(blitColor)
        val stride = MeshData.FLOATS * 4
        quad.position(0)
        GLES20.glVertexAttribPointer(blitPos, 3, GLES20.GL_FLOAT, false, stride, quad)
        quad.position(6)
        GLES20.glVertexAttribPointer(blitColor, 4, GLES20.GL_FLOAT, false, stride, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(blitPos)
        GLES20.glDisableVertexAttribArray(blitColor)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceW = if (width > 0) width else 1
        surfaceH = if (height > 0) height else 1
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!loaded) load()
        val snapshot = view.frame ?: return
        if (program == 0) return

        // Frame time only counts while the board is drawing continuously, during a move or
        // a drag: between those bursts the gap since the last frame says nothing.
        val nowNs = System.nanoTime()
        if (continuous && lastFrameNs != 0L) {
            val frameMs = (nowNs - lastFrameNs) / 1_000_000f
            if (budget.add(frameMs)) {
                budget.reset()
                view.stepDownQuality()
            }
        } else {
            budget.reset()
        }
        lastFrameNs = nowNs

        // The idle camera drift eases in when nothing is happening on the board and
        // eases straight back out as soon as a finger, a drag or a move takes over.
        val nowMs = SystemClock.uptimeMillis()
        val driftTarget = if (view.driftActive(nowMs)) 1f else 0f
        var blend = view.idleBlend + (driftTarget - view.idleBlend) * 0.12f
        if (blend < 0.002f && driftTarget == 0f) blend = 0f
        if (blend > 0.998f && driftTarget == 1f) blend = 1f
        view.idleBlend = blend

        val aspect = surfaceW.toFloat() / surfaceH.toFloat()
        val azimuth = view.effectiveAzimuth(nowMs)
        val pitch = view.effectivePitch(nowMs)
        Matrix.perspectiveM(projection, 0, Camera3D.FOV, aspect, Camera3D.NEAR, Camera3D.FAR)
        Camera3D.eyeInto(eye, aspect, azimuth, pitch, view.cameraZoom)
        Matrix.setLookAtM(
            viewMatrix, 0, eye[0], eye[1], eye[2],
            0f, Camera3D.TARGET_Y, 0f, 0f, 1f, 0f
        )
        Matrix.multiplyMM(viewProjection, 0, projection, 0, viewMatrix, 0)

        // A profile that renders above or below the screen size goes through the target:
        // larger for anti-aliasing, smaller to fill fewer pixels.
        val scale = view.quality.renderScale
        val offscreen = scale > 1.02f || scale < 0.98f
        var drawnOffscreen = false
        if (offscreen) {
            val tw = (surfaceW * scale).toInt().coerceAtLeast(1)
            val th = (surfaceH * scale).toInt().coerceAtLeast(1)
            if (ensureTarget(tw, th)) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
                GLES20.glViewport(0, 0, tw, th)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
                drawScene(snapshot, eye)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                GLES20.glViewport(0, 0, surfaceW, surfaceH)
                blit()
                drawnOffscreen = true
            }
        }
        if (!drawnOffscreen) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, surfaceW, surfaceH)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            drawScene(snapshot, eye)
        }
    }

    private fun resetUniformCache() {
        hasBase = false
        hasEye = false
        rimCache = Float.NaN
        grainCache = Float.NaN
        specularCache = Float.NaN
        shininessCache = Float.NaN
        alphaCache = Float.NaN
        materialCache = Int.MIN_VALUE
    }

    private fun setBase(r: Float, g: Float, b: Float) {
        if (hasBase && baseCache[0] == r && baseCache[1] == g && baseCache[2] == b) return
        baseCache[0] = r
        baseCache[1] = g
        baseCache[2] = b
        hasBase = true
        GLES20.glUniform3f(uBase, r, g, b)
    }

    private fun setSide(side: FloatArray) {
        setBase(side[0], side[1], side[2])
    }

    private fun setEye(eye: FloatArray) {
        if (hasEye && eyeCache[0] == eye[0] && eyeCache[1] == eye[1] && eyeCache[2] == eye[2]) return
        eyeCache[0] = eye[0]
        eyeCache[1] = eye[1]
        eyeCache[2] = eye[2]
        hasEye = true
        GLES20.glUniform3f(uEye, eye[0], eye[1], eye[2])
    }

    private fun setRim(v: Float) {
        if (rimCache == v) return
        rimCache = v
        GLES20.glUniform1f(uRim, v)
    }

    private fun setGrain(v: Float) {
        if (grainCache == v) return
        grainCache = v
        GLES20.glUniform1f(uGrain, v)
    }

    private fun setSpecular(v: Float) {
        if (specularCache == v) return
        specularCache = v
        GLES20.glUniform1f(uSpecular, v)
    }

    private fun setShininess(v: Float) {
        if (shininessCache == v) return
        shininessCache = v
        GLES20.glUniform1f(uShininess, v)
    }

    private fun setAlpha(v: Float) {
        if (alphaCache == v) return
        alphaCache = v
        GLES20.glUniform1f(uAlpha, v)
    }

    private fun setMaterial(v: Int) {
        if (materialCache == v) return
        materialCache = v
        GLES20.glUniform1i(uMaterial, v)
    }

    /** Draws the board, its markers, the shadows and every piece into the current target. */
    private fun drawScene(snapshot: BoardFrame, eye: FloatArray) {
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glEnableVertexAttribArray(aColor)
        GLES20.glUniformMatrix4fv(uViewProj, 1, false, viewProjection, 0)
        setEye(eye)

        if (snapshot.version != builtVersion) {
            boardMesh?.update(BoardGeometry.board(snapshot.colors))
            builtVersion = snapshot.version
        }

        val boardFinish = view.boardFinish
        val pieceFinish = view.pieceFinish
        if (pieceFinish !== lastPieceFinish) {
            lastPieceFinish = pieceFinish
            val light = pieceFinish.lightChannels()
            val dark = pieceFinish.darkChannels()
            // Pieces read clearly against every board: the light side is lifted towards
            // ivory and the dark side is kept out of pure black, so details stay visible.
            for (i in 0 until 3) {
                light[i] = (light[i] + (1f - light[i]) * 0.18f).coerceIn(0f, 1f)
                dark[i] = (dark[i] * 0.82f + 0.09f).coerceIn(0f, 1f)
            }
            pieceLight = light
            pieceDark = dark
        }
        val lightSide = pieceLight
        val darkSide = pieceDark

        val now = SystemClock.uptimeMillis()
        val anim = view.anim
        var flight = 1f
        var settle = 1f
        var topple = 1f
        if (anim != null) {
            val elapsed = (now - anim.start).coerceAtLeast(0L)
            flight = (elapsed.toFloat() / GlBoardView.MOVE_MS).coerceIn(0f, 1f)
            settle = ((elapsed - GlBoardView.MOVE_MS).toFloat() / GlBoardView.SETTLE_MS).coerceIn(0f, 1f)
            topple = ((elapsed - GlBoardView.MOVE_MS).toFloat() / GlBoardView.TOPPLE_MS).coerceIn(0f, 1f)
        }
        val dragPiece = view.drag
        val shadows = view.quality.shadows
        val motionOn = UiMotion.enabled(view.context)

        // The studio floor and the faint mirrored board beneath it, only on the profiles
        // that can afford the extra passes.
        if (shadows > 0) {
            GLES20.glDepthMask(false)
            setRim(0f)
            setBase(1f, 1f, 1f)
            place(0f, 0f, 0f, 0f, 1f)
            setMaterial(-3)
            setAlpha(if (shadows >= 2) 0.62f else 0.5f)
            floorMesh?.draw(aPos, aNormal, aColor)

            setMaterial(-4)
            setAlpha(if (shadows >= 2) 0.34f else 0.22f)
            placeReflected()
            boardMesh?.draw(aPos, aNormal, aColor)
            frameMesh?.draw(aPos, aNormal, aColor)
            GLES20.glDepthMask(true)
        }

        // The board: the palette gives the colours, the finish gives the pattern and gloss.
        setAlpha(1f)
        place(0f, 0f, 0f, 0f, 1f)
        setBase(1f, 1f, 1f)
        setMaterial(boardFinish.pattern)
        setRim(0.08f)
        setGrain(boardFinish.grain)
        setSpecular(boardFinish.specular)
        setShininess(boardFinish.shininess)
        boardMesh?.draw(aPos, aNormal, aColor)

        // The frame is the same finish, quieter, with a little more edge light.
        place(0f, 0f, 0f, 0f, 1f)
        setRim(0.28f)
        setGrain(boardFinish.grain * 0.55f)
        setSpecular(boardFinish.specular * 0.8f)
        frameMesh?.draw(aPos, aNormal, aColor)
        setRim(0f)

        // The last move: an amber bloom over its squares that fades away on its own.
        val lastEnv = if (motionOn) view.lastMoveGlowEnvelope(now) else 0f
        if (lastEnv > 0.001f) {
            val from = view.lastMoveFrom
            val to = view.lastMoveTo
            val breath = (0.5 + 0.5 * Math.sin(now / 460.0)).toFloat()
            setMaterial(-5)
            setAlpha((0.28f + 0.30f * breath) * lastEnv)
            if (from >= 0) {
                place(
                    BoardGeometry.squareX(from),
                    0.0035f,
                    BoardGeometry.squareZ(from),
                    0f,
                    1f
                )
                moveGlowMesh?.draw(aPos, aNormal, aColor)
            }
            if (to >= 0 && to != from) {
                place(
                    BoardGeometry.squareX(to),
                    0.0035f,
                    BoardGeometry.squareZ(to),
                    0f,
                    1f
                )
                moveGlowMesh?.draw(aPos, aNormal, aColor)
            }
            setAlpha(1f)
        }

        // Contact shadows under the pieces: soft, and only on the profiles that ask for them.
        if (shadows > 0) {
            setMaterial(-2)
            setGrain(0f)
            setSpecular(0f)
            setShininess(8f)
            setBase(1f, 1f, 1f)
            val raisedVisible = snapshot.selected >= 0 && dragPiece == null &&
                snapshot.squares.getOrElse(snapshot.selected) { EMPTY } != EMPTY &&
                (anim == null || flight >= 1f || snapshot.selected != anim.to)
            if (shadows >= 2) {
                setAlpha(0.24f)
                for (square in 0..63) {
                    if (snapshot.squares[square] == EMPTY) continue
                    if (anim != null && flight < 1f && square == anim.to) continue
                    if (dragPiece != null && square == dragPiece.square) continue
                    if (snapshot.selected == square && dragPiece == null) continue
                    place(
                        BoardGeometry.squareX(square) - 0.045f,
                        0.004f,
                        BoardGeometry.squareZ(square) - 0.04f,
                        0f,
                        1.3f
                    )
                    shadowMesh?.draw(aPos, aNormal, aColor)
                }
                if (raisedVisible) {
                    setAlpha(0.16f)
                    place(
                        BoardGeometry.squareX(snapshot.selected) - 0.045f,
                        0.004f,
                        BoardGeometry.squareZ(snapshot.selected) - 0.04f,
                        0f,
                        1.44f
                    )
                    shadowMesh?.draw(aPos, aNormal, aColor)
                }
            }
            setAlpha(if (shadows >= 2) 0.4f else 0.46f)
            for (square in 0..63) {
                if (snapshot.squares[square] == EMPTY) continue
                if (anim != null && flight < 1f && square == anim.to) continue
                if (dragPiece != null && square == dragPiece.square) continue
                if (snapshot.selected == square && dragPiece == null) continue
                place(
                    BoardGeometry.squareX(square) - 0.025f,
                    0.0045f,
                    BoardGeometry.squareZ(square) - 0.02f,
                    0f,
                    0.88f
                )
                shadowMesh?.draw(aPos, aNormal, aColor)
            }
            if (raisedVisible) {
                setAlpha(0.26f)
                place(
                    BoardGeometry.squareX(snapshot.selected) - 0.025f,
                    0.0045f,
                    BoardGeometry.squareZ(snapshot.selected) - 0.02f,
                    0f,
                    1.0f
                )
                shadowMesh?.draw(aPos, aNormal, aColor)
            }
        }

        // Markers sit against the board: flat colour, no finish, no rim.
        setAlpha(1f)
        setMaterial(-1)
        setGrain(0f)
        setSpecular(0f)
        setShininess(8f)
        for (square in snapshot.targets) {
            place(BoardGeometry.squareX(square), 0.006f, BoardGeometry.squareZ(square), 0f, 1f)
            discMesh?.draw(aPos, aNormal, aColor)
        }
        for (square in snapshot.captures) {
            place(BoardGeometry.squareX(square), 0.006f, BoardGeometry.squareZ(square), 0f, 1f)
            ringMesh?.draw(aPos, aNormal, aColor)
        }

        // The engine's best move: a soft accent wash on its two squares, under the pieces.
        val bestCode = view.bestMove
        val bestFrom = if (bestCode >= 0) (bestCode ushr 6) and 63 else -1
        val bestTo = if (bestCode >= 0) bestCode and 63 else -1
        if (bestFrom in 0..63 && bestTo in 0..63 && bestFrom != bestTo) {
            setMaterial(-1)
            setGrain(0f)
            setSpecular(0f)
            setShininess(8f)
            setRim(0f)
            setBase(bestColor[0], bestColor[1], bestColor[2])
            setAlpha(0.32f)
            place(BoardGeometry.squareX(bestFrom), 0.0055f, BoardGeometry.squareZ(bestFrom), 0f, 0.93f)
            markMesh?.draw(aPos, aNormal, aColor)
            place(BoardGeometry.squareX(bestTo), 0.0055f, BoardGeometry.squareZ(bestTo), 0f, 0.93f)
            markMesh?.draw(aPos, aNormal, aColor)
            setAlpha(1f)
            setBase(1f, 1f, 1f)
        }

        // The player's own notes: plan (green) or threat (red) squares, under the pieces.
        val markedCells = view.markCells
        var hasMarkCells = false
        for (square in 0..63) {
            if (markedCells.getOrElse(square) { 0 } != 0) {
                hasMarkCells = true
                break
            }
        }
        if (hasMarkCells) {
            setMaterial(-1)
            setGrain(0f)
            setSpecular(0f)
            setShininess(8f)
            setRim(0f)
            setAlpha(0.42f)
            for (square in 0..63) {
                val mark = markedCells.getOrElse(square) { 0 }
                if (mark == 0) continue
                val c = if (mark == 2) threatColor else planColor
                setBase(c[0], c[1], c[2])
                place(BoardGeometry.squareX(square), 0.005f, BoardGeometry.squareZ(square), 0f, 1f)
                markMesh?.draw(aPos, aNormal, aColor)
            }
            setAlpha(1f)
            setBase(1f, 1f, 1f)
        }

        // The check square breathes with a slow coral pulse that fades out on its own.
        if (snapshot.checkSquare >= 0) {
            val checkEnv = if (motionOn) view.checkGlowEnvelope(now) else 0f
            if (checkEnv > 0.001f) {
                val breath = (0.5 + 0.5 * Math.sin(now / 540.0)).toFloat()
                setRim(0f)
                setMaterial(-5)
                setAlpha((0.28f + 0.58f * breath) * checkEnv)
                place(
                    BoardGeometry.squareX(snapshot.checkSquare),
                    0.004f,
                    BoardGeometry.squareZ(snapshot.checkSquare),
                    0f,
                    1f
                )
                checkGlowMesh?.draw(aPos, aNormal, aColor)
                setAlpha(1f)
            }
        }

        // Pieces: the finish of the piece material, on the light and on the dark side,
        // with the studio rim tracing their silhouettes.
        setMaterial(pieceFinish.pattern)
        setGrain(pieceFinish.grain)
        setSpecular(pieceFinish.specular)
        setShininess(pieceFinish.shininess)
        setRim(0.78f)
        setAlpha(1f)
        for (square in 0..63) {
            val piece = snapshot.squares[square]
            if (piece == EMPTY) continue
            if (anim != null && (flight < 1f || settle < 1f) && square == anim.to) continue
            if (dragPiece != null && square == dragPiece.square) continue
            if (snapshot.selected == square && dragPiece == null) continue
            val mesh = pieceMeshes[typeOf(piece)] ?: continue
            val white = colorOf(piece) == WHITE
            place(
                BoardGeometry.squareX(square),
                0f,
                BoardGeometry.squareZ(square),
                yawFor(piece),
                1f
            )
            setSide(if (white) lightSide else darkSide)
            mesh.draw(aPos, aNormal, aColor)
        }

        // The selected piece rises a touch above its square.
        if (snapshot.selected >= 0 && dragPiece == null) {
            val sel = snapshot.selected
            val piece = snapshot.squares.getOrElse(sel) { EMPTY }
            if (piece != EMPTY) {
                val mesh = pieceMeshes[typeOf(piece)]
                if (mesh != null) {
                    val white = colorOf(piece) == WHITE
                    place(
                        BoardGeometry.squareX(sel),
                        Motion.SELECT_LIFT,
                        BoardGeometry.squareZ(sel),
                        yawFor(piece),
                        Motion.SELECT_SCALE
                    )
                    setSide(if (white) lightSide else darkSide)
                    mesh.draw(aPos, aNormal, aColor)
                }
            }
        }

        if (snapshot.promoSquare >= 0) {
            val cx = BoardGeometry.squareX(snapshot.promoSquare)
            val cz = BoardGeometry.squareZ(snapshot.promoSquare)
            for (i in snapshot.promoPieces.indices) {
                val promo = snapshot.promoPieces[i]
                val mesh = pieceMeshes[promo] ?: continue
                place(
                    cx + (i - 1.5f) * GlBoardView.PROMO_SPACING,
                    GlBoardView.PROMO_Y,
                    cz,
                    yawFor(promo),
                    GlBoardView.PROMO_SCALE
                )
                setBase(lightSide[0], lightSide[1], lightSide[2])
                mesh.draw(aPos, aNormal, aColor)
            }
        }

        // The captured piece keeps its square until the flying piece lands, then topples
        // over and falls away.
        if (anim != null && anim.captured != EMPTY) {
            val sx = BoardGeometry.squareX(anim.capturedSquare)
            val sz = BoardGeometry.squareZ(anim.capturedSquare)
            if (flight < 1f) {
                drawPiece(anim.captured, sx, 0f, sz, 1f, 1f)
            } else if (topple < 1f) {
                drawToppled(anim, sx, sz, topple)
            }
        }

        // The piece in flight: it lifts off its square, leans into the arc and casts a
        // soft shadow that widens and lightens as it rises.
        if (anim != null && flight < 1f) {
            val fromX = BoardGeometry.squareX(anim.from)
            val fromZ = BoardGeometry.squareZ(anim.from)
            val toX = BoardGeometry.squareX(anim.to)
            val toZ = BoardGeometry.squareZ(anim.to)
            val e = Motion.ease(flight)
            val px = fromX + (toX - fromX) * e
            val py = Motion.lift(flight)
            val pz = fromZ + (toZ - fromZ) * e
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
            drawFlightShadow(px, pz, py)
            drawFlyingPiece(anim, px, py, pz, flight, toX - fromX, toZ - fromZ)
        }

        // The tiny squash as the piece settles on its landing square.
        if (anim != null && flight >= 1f && settle < 1f) {
            drawSettlePiece(anim, settle)
        }

        // The piece under the finger: lifted above the board, on top of everything, with a
        // soft lift shadow cast onto the board below it.
        if (dragPiece != null) {
            val held = snapshot.squares.getOrElse(dragPiece.square) { EMPTY }
            if (held != EMPTY) {
                drawFlightShadow(dragPiece.x, dragPiece.z, Motion.DRAG_LIFT)
                GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
                drawPiece(held, dragPiece.x, Motion.DRAG_LIFT, dragPiece.z, 1.08f, 1f)
            }
        }

        // The engine's best move: a wider accent arrow, drawn over the scene apart from
        // the player's own arrows.
        if (bestFrom in 0..63 && bestTo in 0..63 && bestFrom != bestTo) {
            setMaterial(-1)
            setGrain(0f)
            setSpecular(0f)
            setShininess(8f)
            setRim(0f)
            setAlpha(0.96f)
            setBase(bestColor[0], bestColor[1], bestColor[2])
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            val fx = BoardGeometry.squareX(bestFrom)
            val fz = BoardGeometry.squareZ(bestFrom)
            val tx = BoardGeometry.squareX(bestTo)
            val tz = BoardGeometry.squareZ(bestTo)
            val dx = tx - fx
            val dz = tz - fz
            val length = sqrt(dx * dx + dz * dz)
            if (length > 0.001f) {
                val angle = Math.toDegrees(Math.atan2(dx.toDouble(), dz.toDouble())).toFloat()
                if (length > 0.6f) {
                    placeStretch(fx, 0.0105f, fz, angle, 0.16f, length - 0.55f)
                    shaftMesh?.draw(aPos, aNormal, aColor)
                }
                place(tx - dx / length * 0.55f, 0.0115f, tz - dz / length * 0.55f, angle, 1.1f)
                arrowHeadMesh?.draw(aPos, aNormal, aColor)
            }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            setAlpha(1f)
            setBase(1f, 1f, 1f)
        }

        // The player's own arrows, drawn over the scene so they read like notes on the board.
        val markedArrows = view.markArrows
        if (markedArrows.isNotEmpty()) {
            setMaterial(-1)
            setGrain(0f)
            setSpecular(0f)
            setShininess(8f)
            setRim(0f)
            setAlpha(0.9f)
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            for (i in markedArrows.indices step 2) {
                val from = markedArrows[i]
                val to = markedArrows[i + 1]
                if (from !in 0..63 || to !in 0..63 || from == to) continue
                val fx = BoardGeometry.squareX(from)
                val fz = BoardGeometry.squareZ(from)
                val tx = BoardGeometry.squareX(to)
                val tz = BoardGeometry.squareZ(to)
                val dx = tx - fx
                val dz = tz - fz
                val length = sqrt(dx * dx + dz * dz)
                if (length < 0.001f) continue
                val c = if (markedCells.getOrElse(from) { 0 } == 2) threatColor else planColor
                setBase(c[0], c[1], c[2])
                val angle = Math.toDegrees(Math.atan2(dx.toDouble(), dz.toDouble())).toFloat()
                if (length > 0.55f) {
                    placeStretch(fx, 0.010f, fz, angle, 0.13f, length - 0.5f)
                    shaftMesh?.draw(aPos, aNormal, aColor)
                }
                place(tx - dx / length * 0.5f, 0.011f, tz - dz / length * 0.5f, angle, 1f)
                arrowHeadMesh?.draw(aPos, aNormal, aColor)
            }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            setAlpha(1f)
            setBase(1f, 1f, 1f)
        }

        val capturedBusy = anim != null && anim.captured != EMPTY && topple < 1f
        continuous = anim != null && (flight < 1f || settle < 1f || capturedBusy)
        if (continuous) {
            view.requestRender()
        }

        // Slow ambient motion (the glows and the idle camera drift) is drawn at a calm
        // cadence rather than every frame, so it never eats the frame budget.
        val checkSoft = snapshot.checkSquare >= 0 && motionOn && view.checkGlowEnvelope(now) > 0.001f
        val lastSoft = motionOn && view.lastMoveGlowEnvelope(now) > 0.001f
        val softWanted = checkSoft || lastSoft ||
            view.idleBlend > 0.001f ||
            view.driftActive(now)
        if (softWanted) {
            val nowNs = System.nanoTime()
            if (nowNs - lastSoftNs >= SOFT_FRAME_NS) {
                lastSoftNs = nowNs
                view.requestRender()
            }
        }
    }

    /** The piece in flight: tilted into the direction of travel and slightly enlarged. */
    private fun drawFlyingPiece(
        anim: MoveAnim,
        x: Float,
        y: Float,
        z: Float,
        flight: Float,
        dx: Float,
        dz: Float
    ) {
        val mesh = pieceMeshes[typeOf(anim.piece)] ?: return
        val white = colorOf(anim.piece) == WHITE
        val len = kotlin.math.sqrt(dx * dx + dz * dz)
        val tilt = Motion.travelTilt(flight)
        val pop = 1f + 0.05f * (y / Motion.LIFT)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        if (len > 1e-4f && tilt != 0f) {
            Matrix.rotateM(model, 0, tilt, dz / len, 0f, -dx / len)
        }
        Matrix.rotateM(model, 0, yawFor(anim.piece), 0f, 1f, 0f)
        Matrix.scaleM(model, 0, pop, pop, pop)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        setSide(if (white) pieceLight else pieceDark)
        setAlpha(1f)
        mesh.draw(aPos, aNormal, aColor)
    }

    /** A soft shadow on the board under the piece in flight. */
    private fun drawFlightShadow(x: Float, z: Float, height: Float) {
        val fly = (height / Motion.LIFT).coerceIn(0f, 1f)
        GLES20.glDepthMask(false)
        setMaterial(-2)
        setRim(0f)
        setGrain(0f)
        setSpecular(0f)
        setShininess(8f)
        setBase(1f, 1f, 1f)
        place(x - 0.05f, 0.006f, z - 0.04f, 0f, 0.9f + 0.65f * fly)
        setAlpha(0.34f * (1f - 0.45f * fly))
        shadowMesh?.draw(aPos, aNormal, aColor)
        GLES20.glDepthMask(true)
        val finish = view.pieceFinish
        setMaterial(finish.pattern)
        setGrain(finish.grain)
        setSpecular(finish.specular)
        setShininess(finish.shininess)
        setRim(0.78f)
        setAlpha(1f)
    }

    /** The piece at its landing square, squashing a hair and springing back to rest. */
    private fun drawSettlePiece(anim: MoveAnim, settle: Float) {
        val mesh = pieceMeshes[typeOf(anim.piece)] ?: return
        val white = colorOf(anim.piece) == WHITE
        val squash = Motion.settleSquash(settle)
        val sy = 1f - 0.065f * squash
        val sxz = 1f + 0.03f * squash
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, BoardGeometry.squareX(anim.to), 0f, BoardGeometry.squareZ(anim.to))
        Matrix.rotateM(model, 0, yawFor(anim.piece), 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sxz, sy, sxz)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        setSide(if (white) pieceLight else pieceDark)
        setAlpha(1f)
        mesh.draw(aPos, aNormal, aColor)
    }

    /** A captured piece tipping over its base edge, away from the piece that took it. */
    private fun drawToppled(anim: MoveAnim, sx: Float, sz: Float, t: Float) {
        val mesh = pieceMeshes[typeOf(anim.captured)] ?: return
        val white = colorOf(anim.captured) == WHITE
        var dx = sx - BoardGeometry.squareX(anim.from)
        var dz = sz - BoardGeometry.squareZ(anim.from)
        val len = kotlin.math.sqrt(dx * dx + dz * dz)
        if (len < 0.05f) {
            dx = BoardGeometry.squareX(anim.to) - BoardGeometry.squareX(anim.from)
            dz = BoardGeometry.squareZ(anim.to) - BoardGeometry.squareZ(anim.from)
            val l2 = kotlin.math.sqrt(dx * dx + dz * dz)
            if (l2 < 0.05f) {
                dx = 1f
                dz = 0f
            } else {
                dx /= l2
                dz /= l2
            }
        } else {
            dx /= len
            dz /= len
        }
        val angle = 86f * Motion.ease(t)
        val fadeOut = ((t - 0.78f) / 0.22f).coerceIn(0f, 1f)
        val alpha = 1f - fadeOut * fadeOut
        val pivot = 0.28f
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, sx + dx * pivot, 0f, sz + dz * pivot)
        Matrix.rotateM(model, 0, angle, dz, 0f, -dx)
        Matrix.translateM(model, 0, -dx * pivot, 0f, -dz * pivot)
        Matrix.rotateM(model, 0, yawFor(anim.captured), 0f, 1f, 0f)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        setSide(if (white) pieceLight else pieceDark)
        setAlpha(alpha)
        mesh.draw(aPos, aNormal, aColor)
        setAlpha(1f)
    }

    /** Draws one piece at a point of the board: the moves, the capture and the drag. */
    private fun drawPiece(piece: Int, x: Float, y: Float, z: Float, scale: Float, alpha: Float) {
        val mesh = pieceMeshes[typeOf(piece)] ?: return
        val white = colorOf(piece) == WHITE
        place(x, y, z, yawFor(piece), scale)
        setSide(if (white) pieceLight else pieceDark)
        setAlpha(alpha)
        mesh.draw(aPos, aNormal, aColor)
        setAlpha(1f)
    }

    /** The knights are turned sideways so their horse-head profile faces the camera. */
    private fun yawFor(piece: Int): Float {
        val white = colorOf(piece) == WHITE
        return if (typeOf(piece) == KNIGHT) {
            if (white) 90f else 270f
        } else {
            if (white) 0f else 180f
        }
    }

    private fun place(x: Float, y: Float, z: Float, degrees: Float, scale: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        if (degrees != 0f) Matrix.rotateM(model, 0, degrees, 0f, 1f, 0f)
        if (scale != 1f) Matrix.scaleM(model, 0, scale, scale, scale)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
    }

    /** Like [place], but stretches the mesh by [sx] across and [sz] along the board. */
    private fun placeStretch(x: Float, y: Float, z: Float, degrees: Float, sx: Float, sz: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        if (degrees != 0f) Matrix.rotateM(model, 0, degrees, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sx, 1f, sz)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
    }

    /** Mirrors the model around the floor plane: the faint reflection under the board. */
    private fun placeReflected() {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 0f, 2f * BoardGeometry.FLOOR_Y, 0f)
        Matrix.scaleM(model, 0, 1f, -1f, 1f)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
    }

    private companion object {
        /** About twenty-two frames a second for the slow ambient motion. */
        const val SOFT_FRAME_NS = 45_000_000L

        const val VERTEX_SHADER = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec4 aColor;
            uniform mat4 uViewProj;
            uniform mat4 uModel;
            varying vec3 vNormal;
            varying vec3 vWorld;
            varying vec3 vPos;
            varying vec4 vColor;
            void main() {
                vec4 world = uModel * vec4(aPos, 1.0);
                vWorld = world.xyz;
                vPos = aPos;
                vNormal = (uModel * vec4(aNormal, 0.0)).xyz;
                vColor = aColor;
                gl_Position = uViewProj * world;
            }
        """

        const val FRAGMENT_SHADER = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform vec3 uBase;
            uniform vec3 uLightDir;
            uniform vec3 uLightColor;
            uniform vec3 uFillDir;
            uniform vec3 uFillColor;
            uniform vec3 uAmbient;
            uniform vec3 uRimColor;
            uniform vec3 uEye;
            uniform float uSpecular;
            uniform float uShininess;
            uniform float uGrain;
            uniform float uRim;
            uniform float uFloorY;
            uniform int uMaterial;
            uniform float uAlpha;
            varying vec3 vNormal;
            varying vec3 vWorld;
            varying vec3 vPos;
            varying vec4 vColor;

            float hash21(vec2 p) {
                p = fract(p * vec2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }

            float vnoise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                float a = hash21(i);
                float b = hash21(i + vec2(1.0, 0.0));
                float c = hash21(i + vec2(0.0, 1.0));
                float d = hash21(i + vec2(1.0, 1.0));
                return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
            }

            float fbm(vec2 p) {
                float sum = 0.0;
                float amp = 0.5;
                for (int i = 0; i < 3; i++) {
                    sum += amp * vnoise(p);
                    p = p * 2.03 + 1.7;
                    amp *= 0.5;
                }
                return sum;
            }

            vec3 finish(vec3 base) {
                if (uMaterial < 0) return base;
                vec2 p = vPos.xz + vec2(vPos.y * 0.8, vPos.y * 0.35);
                if (uMaterial == 0) {
                    float g = fbm(p * vec2(3.2, 0.8));
                    float band = 0.5 + 0.5 * sin((p.x * 1.5 + g * 3.4) * 6.2831);
                    float fine = 0.5 + 0.5 * sin((p.x * 9.0 + g * 12.0) * 6.2831);
                    float wave = band * 0.72 + fine * 0.28;
                    return base * (1.0 - uGrain * 0.14 + uGrain * 0.24 * wave);
                }
                if (uMaterial == 1) {
                    float cloud = fbm(p * 1.6);
                    float vein = abs(sin((p.x + p.y * 0.6) * 2.1 + cloud * 5.0));
                    float line = smoothstep(0.86, 1.0, vein);
                    vec3 body = base * (0.92 + 0.14 * cloud);
                    return mix(body, vec3(1.0), line * uGrain * 0.35) * (1.0 - line * uGrain * 0.10);
                }
                if (uMaterial == 2) {
                    float speck = vnoise(p * 48.0);
                    return base * (1.0 + (speck - 0.5) * 0.05 * uGrain);
                }
                if (uMaterial == 3) {
                    float sheen = fbm(p * 1.9);
                    float glass = smoothstep(0.35, 0.85, sheen);
                    return base * (1.0 - uGrain * 0.28 + uGrain * 0.32 * glass);
                }
                float soft = vnoise(p * 7.0);
                return base * (1.0 - uGrain * 0.05 + uGrain * 0.10 * soft);
            }

            void main() {
                if (uMaterial == -2) {
                    // A soft contact shadow: black, easing out from the middle of its disc.
                    float r = clamp(length(vPos.xz) * 2.0, 0.0, 1.0);
                    float a = 1.0 - r;
                    a = a * a * (3.0 - 2.0 * a);
                    gl_FragColor = vec4(0.015, 0.017, 0.022, a * uAlpha);
                    return;
                }
                if (uMaterial == -3) {
                    // The studio floor: a dark pool under the board with a faint warm halo.
                    vec2 p = vPos.xz;
                    float box = max(abs(p.x), abs(p.y)) / 6.4;
                    float pool = 1.0 - smoothstep(0.15, 1.0, box);
                    float halo = 1.0 - smoothstep(0.0, 5.5, length(p));
                    vec3 floorColor = vec3(0.020, 0.014, 0.010)
                        + vec3(0.042, 0.028, 0.018) * pool
                        + vec3(0.070, 0.052, 0.032) * halo * 0.45;
                    gl_FragColor = vec4(floorColor, pool * uAlpha);
                    return;
                }
                if (uMaterial == -4) {
                    // The faint reflection of the board under its edge, fading with depth.
                    float below = max(uFloorY - vWorld.y, 0.0);
                    float fade = clamp(1.0 - below / 1.65, 0.0, 1.0);
                    fade = fade * fade;
                    vec3 refl = mix(vColor.rgb, vColor.rgb * vec3(1.0, 0.86, 0.68), 0.5) * 0.75;
                    gl_FragColor = vec4(refl, fade * uAlpha);
                    return;
                }
                if (uMaterial == -5) {
                    // The breathing check square: a soft coral glow inside a thin ring.
                    vec2 p = vPos.xz * 2.0;
                    float edge = max(abs(p.x), abs(p.y));
                    float soft = 1.0 - smoothstep(0.30, 1.0, edge);
                    float ring = smoothstep(0.64, 0.84, edge) * (1.0 - smoothstep(0.86, 1.0, edge));
                    float a = (soft * 0.55 + ring * 0.55) * uAlpha;
                    gl_FragColor = vec4(vColor.rgb, a);
                    return;
                }
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uLightDir);
                vec3 fl = normalize(uFillDir);
                vec3 v = normalize(uEye - vWorld);
                vec3 h = normalize(l + v);
                vec3 base = finish(vColor.rgb * uBase);
                float key = max(dot(n, l), 0.0);
                float fill = max(dot(n, fl), 0.0);
                float sky = 0.5 + 0.5 * n.y;
                float spec = pow(max(dot(n, h), 0.0), uShininess) * uSpecular;
                float specFill = pow(max(dot(n, normalize(fl + v)), 0.0), uShininess) * uSpecular * 0.3;
                float rim = pow(1.0 - max(dot(n, v), 0.0), 2.6) * uRim * (0.65 + 0.35 * max(n.y, 0.0));
                vec3 color = base * (
                    uAmbient * (0.88 + 0.12 * sky) +
                    uLightColor * key +
                    uFillColor * (fill * 0.65 + 0.16 * sky)
                );
                color += uLightColor * spec + uFillColor * specFill + uRimColor * rim;
                gl_FragColor = vec4(color, vColor.a * uAlpha);
            }
        """

        const val BLIT_VERTEX_SHADER = """
            attribute vec3 aPos;
            attribute vec4 aColor;
            varying vec2 vUv;
            void main() {
                vUv = aColor.xy;
                gl_Position = vec4(aPos.x, aPos.y, 0.0, 1.0);
            }
        """

        const val BLIT_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            varying vec2 vUv;
            void main() {
                gl_FragColor = texture2D(uTex, vUv);
            }
        """
    }
}
