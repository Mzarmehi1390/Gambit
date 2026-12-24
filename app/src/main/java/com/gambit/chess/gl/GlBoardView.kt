package com.gambit.chess.gl

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.GameState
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
import kotlin.math.tan

private const val AMBER = 0xFFF2B24A.toInt()
private const val CORAL = 0xFFEE6B4D.toInt()
private const val MINT = 0xFF5AD2A8.toInt()
private const val FRAME_COLOR = 0xFF2A2630.toInt()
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
    val promoPieces: IntArray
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
        val d = distance(aspect, zoom)
        val pitch = Math.toRadians(clampPitch(pitchDeg).toDouble())
        val azimuth = Math.toRadians(azimuthDeg.toDouble())
        return floatArrayOf(
            (d * cos(pitch) * sin(azimuth)).toFloat(),
            (TARGET_Y + d * sin(pitch)).toFloat(),
            (d * cos(pitch) * cos(azimuth)).toFloat()
        )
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

        /** How long a move flies and how long a captured piece takes to leave. */
        const val MOVE_MS = 220L
        const val FADE_MS = 170L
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
    private var hintFrom = -1
    private var hintTo = -1
    private var promoOptions: List<Int> = emptyList()
    private var version = 0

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
    internal var pieceFinish: Material = Material.IVORY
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
        publish()
    }

    override fun clearLastMove() {
        lastFrom = -1
        lastTo = -1
        publish()
    }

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
        if (st != null) {
            System.arraycopy(st.board, 0, squares, 0, 64)
            val kingSquare = if (st.inCheck(st.side)) st.kingSquare(st.side) else -1
            for (sq in 0..63) {
                val light = ((sq shr 3) + (sq and 7)) % 2 == 1
                var color = if (light) themeValue.light else themeValue.dark
                if (sq == lastFrom || sq == lastTo) color = BoardGeometry.blend(color, AMBER, 0.30f)
                if (sq == selected) color = BoardGeometry.blend(color, AMBER, 0.55f)
                if (sq == kingSquare) color = BoardGeometry.blend(color, CORAL, 0.55f)
                if (hintFrom >= 0 && (sq == hintFrom || sq == hintTo)) color = BoardGeometry.blend(color, MINT, 0.45f)
                colors[sq] = color
            }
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
            promoPieces = promoPieces
        )
        requestRender()
    }

    // ---------------------------------------------------------------- touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactiveValue) return false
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
        Matrix.perspectiveM(projection, 0, Camera3D.FOV, aspect, Camera3D.NEAR, Camera3D.FAR)
        Camera3D.viewMatrix(view, aspect, cameraAzimuth, cameraPitch, cameraZoom)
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
    private var continuous = false

    private var builtVersion = -1

    private val projection = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)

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

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glClearColor(0.031f, 0.043f, 0.067f, 1f)

        boardMesh = GlMesh(BoardGeometry.board(IntArray(64) { 0xFF7C7C7C.toInt() }))
        frameMesh = GlMesh(BoardGeometry.frame(FRAME_COLOR))
        discMesh = GlMesh(BoardGeometry.disc(0.145f, MARK_COLOR))
        ringMesh = GlMesh(BoardGeometry.ring(0.335f, 0.405f, RING_COLOR))
        shadowMesh = GlMesh(BoardGeometry.disc(0.5f, 0xFF000000.toInt()))
        floorMesh = GlMesh(BoardGeometry.floor(0xFFFFFFFF.toInt()))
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

        val aspect = surfaceW.toFloat() / surfaceH.toFloat()
        Matrix.perspectiveM(projection, 0, Camera3D.FOV, aspect, Camera3D.NEAR, Camera3D.FAR)
        Camera3D.viewMatrix(viewMatrix, aspect, view.cameraAzimuth, view.cameraPitch, view.cameraZoom)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, viewMatrix, 0)
        val eye = Camera3D.eye(aspect, view.cameraAzimuth, view.cameraPitch, view.cameraZoom)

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

    /** Draws the board, its markers, the shadows and every piece into the current target. */
    private fun drawScene(snapshot: BoardFrame, eye: FloatArray) {
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glEnableVertexAttribArray(aColor)
        GLES20.glUniformMatrix4fv(uViewProj, 1, false, viewProjection, 0)
        // Studio lighting: a warm key from the upper right, a cool fill from the left
        // and a cool rim that outlines the pieces against the dark room.
        GLES20.glUniform3f(uLightDir, 0.42f, 0.80f, 0.42f)
        GLES20.glUniform3f(uLightColor, 1.05f, 0.95f, 0.82f)
        GLES20.glUniform3f(uFillDir, -0.55f, 0.38f, -0.74f)
        GLES20.glUniform3f(uFillColor, 0.32f, 0.43f, 0.58f)
        GLES20.glUniform3f(uAmbient, 0.24f, 0.26f, 0.30f)
        GLES20.glUniform3f(uRimColor, 0.80f, 0.90f, 1.00f)
        GLES20.glUniform1f(uFloorY, BoardGeometry.FLOOR_Y)
        GLES20.glUniform3f(uEye, eye[0], eye[1], eye[2])

        if (snapshot.version != builtVersion) {
            boardMesh?.update(BoardGeometry.board(snapshot.colors))
            builtVersion = snapshot.version
        }

        val boardFinish = view.boardFinish
        val pieceFinish = view.pieceFinish
        pieceLight = pieceFinish.lightChannels()
        pieceDark = pieceFinish.darkChannels()
        val lightSide = pieceLight
        val darkSide = pieceDark

        val now = SystemClock.uptimeMillis()
        val anim = view.anim
        var flight = 1f
        var fade = 1f
        if (anim != null) {
            val elapsed = now - anim.start
            flight = (elapsed.toFloat() / GlBoardView.MOVE_MS).coerceIn(0f, 1f)
            fade = ((elapsed - GlBoardView.MOVE_MS).toFloat() / GlBoardView.FADE_MS).coerceIn(0f, 1f)
        }
        val dragPiece = view.drag
        val shadows = view.quality.shadows

        // The studio floor and the faint mirrored board beneath it, only on the profiles
        // that can afford the extra passes.
        if (shadows > 0) {
            GLES20.glDepthMask(false)
            GLES20.glUniform1f(uRim, 0f)
            GLES20.glUniform3f(uBase, 1f, 1f, 1f)
            place(0f, 0f, 0f, 0f, 1f)
            GLES20.glUniform1i(uMaterial, -3)
            GLES20.glUniform1f(uAlpha, if (shadows >= 2) 0.62f else 0.5f)
            floorMesh?.draw(aPos, aNormal, aColor)

            GLES20.glUniform1i(uMaterial, -4)
            GLES20.glUniform1f(uAlpha, if (shadows >= 2) 0.34f else 0.22f)
            placeReflected()
            boardMesh?.draw(aPos, aNormal, aColor)
            frameMesh?.draw(aPos, aNormal, aColor)
            GLES20.glDepthMask(true)
        }

        // The board: the palette gives the colours, the finish gives the pattern and gloss.
        GLES20.glUniform1f(uAlpha, 1f)
        place(0f, 0f, 0f, 0f, 1f)
        GLES20.glUniform3f(uBase, 1f, 1f, 1f)
        GLES20.glUniform1i(uMaterial, boardFinish.pattern)
        GLES20.glUniform1f(uRim, 0.08f)
        GLES20.glUniform1f(uGrain, boardFinish.grain)
        GLES20.glUniform1f(uSpecular, boardFinish.specular)
        GLES20.glUniform1f(uShininess, boardFinish.shininess)
        boardMesh?.draw(aPos, aNormal, aColor)

        // The frame is the same finish, quieter, with a little more edge light.
        place(0f, 0f, 0f, 0f, 1f)
        GLES20.glUniform1f(uRim, 0.28f)
        GLES20.glUniform1f(uGrain, boardFinish.grain * 0.55f)
        GLES20.glUniform1f(uSpecular, boardFinish.specular * 0.8f)
        frameMesh?.draw(aPos, aNormal, aColor)
        GLES20.glUniform1f(uRim, 0f)

        // Contact shadows under the pieces: soft, and only on the profiles that ask for them.
        if (shadows > 0) {
            GLES20.glUniform1i(uMaterial, -2)
            GLES20.glUniform1f(uGrain, 0f)
            GLES20.glUniform1f(uSpecular, 0f)
            GLES20.glUniform1f(uShininess, 8f)
            GLES20.glUniform3f(uBase, 1f, 1f, 1f)
            for (square in 0..63) {
                if (snapshot.squares[square] == EMPTY) continue
                if (anim != null && flight < 1f && square == anim.to) continue
                if (dragPiece != null && square == dragPiece.square) continue
                val x = BoardGeometry.squareX(square)
                val z = BoardGeometry.squareZ(square)
                if (shadows >= 2) {
                    place(x - 0.045f, 0.004f, z - 0.04f, 0f, 1.3f)
                    GLES20.glUniform1f(uAlpha, 0.24f)
                    shadowMesh?.draw(aPos, aNormal, aColor)
                }
                place(x - 0.025f, 0.0045f, z - 0.02f, 0f, 0.88f)
                GLES20.glUniform1f(uAlpha, if (shadows >= 2) 0.4f else 0.46f)
                shadowMesh?.draw(aPos, aNormal, aColor)
            }
        }

        // Markers sit against the board: flat colour, no finish, no rim.
        GLES20.glUniform1f(uAlpha, 1f)
        GLES20.glUniform1i(uMaterial, -1)
        GLES20.glUniform1f(uGrain, 0f)
        GLES20.glUniform1f(uSpecular, 0f)
        GLES20.glUniform1f(uShininess, 8f)
        for (square in snapshot.targets) {
            place(BoardGeometry.squareX(square), 0.006f, BoardGeometry.squareZ(square), 0f, 1f)
            discMesh?.draw(aPos, aNormal, aColor)
        }
        for (square in snapshot.captures) {
            place(BoardGeometry.squareX(square), 0.006f, BoardGeometry.squareZ(square), 0f, 1f)
            ringMesh?.draw(aPos, aNormal, aColor)
        }

        // Pieces: the finish of the piece material, on the light and on the dark side,
        // with the studio rim tracing their silhouettes.
        GLES20.glUniform1i(uMaterial, pieceFinish.pattern)
        GLES20.glUniform1f(uGrain, pieceFinish.grain)
        GLES20.glUniform1f(uSpecular, pieceFinish.specular)
        GLES20.glUniform1f(uShininess, pieceFinish.shininess)
        GLES20.glUniform1f(uRim, 0.62f)
        GLES20.glUniform1f(uAlpha, 1f)
        for (square in 0..63) {
            val piece = snapshot.squares[square]
            if (piece == EMPTY) continue
            if (anim != null && flight < 1f && square == anim.to) continue
            if (dragPiece != null && square == dragPiece.square) continue
            val mesh = pieceMeshes[typeOf(piece)] ?: continue
            val white = colorOf(piece) == WHITE
            place(
                BoardGeometry.squareX(square),
                0f,
                BoardGeometry.squareZ(square),
                if (white) 0f else 180f,
                1f
            )
            val side = if (white) lightSide else darkSide
            GLES20.glUniform3f(uBase, side[0], side[1], side[2])
            mesh.draw(aPos, aNormal, aColor)
        }

        if (snapshot.promoSquare >= 0) {
            val cx = BoardGeometry.squareX(snapshot.promoSquare)
            val cz = BoardGeometry.squareZ(snapshot.promoSquare)
            for (i in snapshot.promoPieces.indices) {
                val mesh = pieceMeshes[snapshot.promoPieces[i]] ?: continue
                place(
                    cx + (i - 1.5f) * GlBoardView.PROMO_SPACING,
                    GlBoardView.PROMO_Y,
                    cz,
                    0f,
                    GlBoardView.PROMO_SCALE
                )
                GLES20.glUniform3f(uBase, lightSide[0], lightSide[1], lightSide[2])
                mesh.draw(aPos, aNormal, aColor)
            }
        }

        // The captured piece keeps its square until the flying piece lands, then leaves.
        if (anim != null && anim.captured != EMPTY) {
            val sx = BoardGeometry.squareX(anim.capturedSquare)
            val sz = BoardGeometry.squareZ(anim.capturedSquare)
            if (flight < 1f) {
                drawPiece(anim.captured, sx, 0f, sz, 1f, 1f)
            } else if (fade < 1f) {
                drawPiece(anim.captured, sx, 0.18f * fade, sz, Motion.captureScale(fade), 1f - fade)
            }
        }

        // The piece in flight: it lifts off its square, arcs over the board and lands.
        if (anim != null && flight < 1f) {
            val point = Motion.position(
                BoardGeometry.squareX(anim.from),
                BoardGeometry.squareZ(anim.from),
                BoardGeometry.squareX(anim.to),
                BoardGeometry.squareZ(anim.to),
                flight
            )
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
            drawPiece(anim.piece, point[0], point[1], point[2], 1f + 0.05f * (point[1] / Motion.LIFT), 1f)
        }

        // The piece under the finger: lifted above the board, on top of everything.
        if (dragPiece != null) {
            val held = snapshot.squares.getOrElse(dragPiece.square) { EMPTY }
            if (held != EMPTY) {
                GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
                drawPiece(held, dragPiece.x, Motion.DRAG_LIFT, dragPiece.z, 1.08f, 1f)
            }
        }

        continuous = anim != null && (flight < 1f || fade < 1f)
        if (continuous) {
            view.requestRender()
        }
    }

    /** Draws one piece at a point of the board: the moves, the capture and the drag. */
    private fun drawPiece(piece: Int, x: Float, y: Float, z: Float, scale: Float, alpha: Float) {
        val mesh = pieceMeshes[typeOf(piece)] ?: return
        val white = colorOf(piece) == WHITE
        place(x, y, z, if (white) 0f else 180f, scale)
        val side = if (white) pieceLight else pieceDark
        GLES20.glUniform3f(uBase, side[0], side[1], side[2])
        GLES20.glUniform1f(uAlpha, alpha)
        mesh.draw(aPos, aNormal, aColor)
        GLES20.glUniform1f(uAlpha, 1f)
    }

    private fun place(x: Float, y: Float, z: Float, degrees: Float, scale: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        if (degrees != 0f) Matrix.rotateM(model, 0, degrees, 0f, 1f, 0f)
        if (scale != 1f) Matrix.scaleM(model, 0, scale, scale, scale)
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
                    return base * (1.0 - uGrain * 0.16 + uGrain * 0.28 * band);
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
                    vec3 floorColor = vec3(0.018, 0.024, 0.035)
                        + vec3(0.030, 0.040, 0.058) * pool
                        + vec3(0.055, 0.046, 0.034) * halo * 0.45;
                    gl_FragColor = vec4(floorColor, pool * uAlpha);
                    return;
                }
                if (uMaterial == -4) {
                    // The faint reflection of the board under its edge, fading with depth.
                    float below = max(uFloorY - vWorld.y, 0.0);
                    float fade = clamp(1.0 - below / 1.65, 0.0, 1.0);
                    fade = fade * fade;
                    vec3 refl = mix(vColor.rgb, vColor.rgb * vec3(0.72, 0.82, 1.0), 0.5) * 0.75;
                    gl_FragColor = vec4(refl, fade * uAlpha);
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
