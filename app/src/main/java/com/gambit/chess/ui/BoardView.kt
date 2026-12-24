package com.gambit.chess.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.GameState
import com.gambit.chess.game.Mv
import com.gambit.chess.game.colorOf
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class BoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs), BoardSurface {

    override var state: GameState? = null
        set(value) {
            field = value
            invalidate()
        }

    override var flipped = false
        set(value) {
            field = value
            cacheSpan = -1f
            invalidate()
        }

    /** Square colours. Changing it drops the cached board surface so it repaints. */
    override var theme: BoardTheme = BoardThemes.ALL[0]
        set(value) {
            field = value
            cacheSpan = -1f
            invalidate()
        }

    /** The finish the squares are drawn with; it is baked into the cached board surface. */
    override var boardMaterial: Material = Material.WOOD
        set(value) {
            if (field == value) return
            field = value
            cacheSpan = -1f
            invalidate()
        }

    /** Whether the file and rank letters are drawn along the board's edge. */
    var showCoordinates = true
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override var interactive = true
        set(value) {
            field = value
            if (!value) {
                selected = -1
                targetMoves = emptyList()
                dragging = false
                dragSq = -1
            }
            invalidate()
        }

    override var onMove: ((Int) -> Unit)? = null

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f
    private var span = 0f

    private var selected = -1
    private var targetMoves: List<Int> = emptyList()
    private var lastFrom = -1
    private var lastTo = -1
    private var lastMoveStarted = 0L
    private var checkTrackedSquare = -1
    private var checkStarted = 0L
    private var hintFrom = -1
    private var hintTo = -1
    private var hintUntil = 0L

    private var animating = false
    private var animFrom = -1
    private var animTo = -1
    private var animStart = 0L
    private var animDur = 175L

    private var dragSq = -1
    private var dragging = false
    private var dragX = 0f
    private var dragY = 0f
    private var downX = 0f
    private var downY = 0f

    private var promoOptions: List<Int> = emptyList()
    private val promoRects = ArrayList<RectF>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val boardPath = Path()
    private val rect = RectF()
    private val tileRect = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipRect = Rect()
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // The frame, the squares and every finish never change while the board keeps its
    // size, so they are rendered once into one bitmap instead of being painted again on
    // every frame. Only highlights, coordinates and pieces are drawn live.
    private var boardCache: Bitmap? = null
    private var cacheSpan = 0f
    private var cacheLeft = 0f
    private var cacheTop = 0f
    private var cacheW = 0
    private var cacheH = 0

    // The radial shaders of the live highlights are built once per board size, so a drag
    // or a move animation draws without allocating anything.
    private var shaderCell = -1f
    private var lastGlowShader: RadialGradient? = null
    private var selectGlowShader: RadialGradient? = null
    private var checkGlowShader: RadialGradient? = null
    private var moveHaloShader: RadialGradient? = null
    private var captureHaloShader: RadialGradient? = null

    // The screen-space rectangle a move animation needs repainted each frame.
    private var animDirtyL = 0
    private var animDirtyT = 0
    private var animDirtyR = 0
    private var animDirtyB = 0
    private var animDirtySet = false

    private var windowVisible = true

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == View.VISIBLE
        if (windowVisible) invalidate()
    }

    private val hintPath = Path()
    private var hintPathKey = Long.MIN_VALUE
    private val finishPath = Path()

    private var markCells = IntArray(64)
    private var markArrows = IntArray(0)
    private var markMode = false
    private var markTapped: ((Int) -> Unit)? = null
    private var markDragged: ((Int, Int) -> Unit)? = null
    private var markDown = -1
    private val markPath = Path()

    private var bestFrom = -1
    private var bestTo = -1
    private val bestPath = Path()

    override fun setLastMove(from: Int, to: Int) {
        lastFrom = from
        lastTo = to
        lastMoveStarted = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun clearLastMove() {
        lastFrom = -1
        lastTo = -1
        lastMoveStarted = 0L
        checkTrackedSquare = -1
        checkStarted = 0L
        invalidate()
    }

    override fun showHint(move: Int, durationMs: Long) {
        hintFrom = Mv.from(move)
        hintTo = Mv.to(move)
        hintUntil = SystemClock.uptimeMillis() + durationMs
        invalidate()
        postDelayed({ if (SystemClock.uptimeMillis() >= hintUntil) invalidate() }, durationMs + 30L)
    }

    override fun clearHint() {
        hintFrom = -1
        hintTo = -1
        invalidate()
    }

    override fun setMarks(cells: IntArray, arrows: IntArray) {
        markCells = cells.copyOf(64)
        markArrows = arrows.copyOf()
        invalidate()
    }

    override fun setMarkMode(on: Boolean, onSquare: (Int) -> Unit, onArrow: (Int, Int) -> Unit) {
        markMode = on
        markTapped = if (on) onSquare else null
        markDragged = if (on) onArrow else null
        markDown = -1
        invalidate()
    }

    override fun setBestMove(from: Int, to: Int) {
        bestFrom = if (from in 0..63 && to in 0..63 && from != to) from else -1
        bestTo = if (bestFrom >= 0) to else -1
        invalidate()
    }

    override fun animateMove(from: Int, to: Int) {
        if (!Motion.enabled(context)) {
            // Animations are turned off in the system settings: the piece is simply there.
            animating = false
            invalidate()
            return
        }
        animFrom = from
        animTo = to
        animStart = SystemClock.uptimeMillis()
        animating = true
        computeAnimDirty(from, to)
        invalidate()
    }

    /** The one rectangle the flight touches, so later frames repaint only those pixels. */
    private fun computeAnimDirty(from: Int, to: Int) {
        if (cell <= 0f) {
            animDirtySet = false
            return
        }
        val pad = cell * 0.95f
        val fx = centerX(from)
        val fy = centerY(from)
        val tx = centerX(to)
        val ty = centerY(to)
        animDirtyL = (min(fx, tx) - pad).toInt() - 1
        animDirtyT = (min(fy, ty) - pad).toInt() - 1
        animDirtyR = (max(fx, tx) + pad).toInt() + 1
        animDirtyB = (max(fy, ty) + pad).toInt() + 1
        animDirtySet = true
    }

    override fun cancelAnimation() {
        animating = false
    }

    override fun refresh() {
        invalidate()
    }

    private fun layoutGeometry() {
        val pad = context.dp(4f)
        val w = width - pad * 2
        val h = height - pad * 2
        span = min(w, h)
        cell = span / 8f
        ox = (width - span) / 2f
        oy = (height - span) / 2f
    }

    private fun squareLeft(sq: Int): Float {
        val f = sq and 7
        return ox + (if (flipped) 7 - f else f) * cell
    }

    private fun squareTop(sq: Int): Float {
        val r = sq shr 3
        return oy + (if (flipped) r else 7 - r) * cell
    }

    private fun centerX(sq: Int): Float = squareLeft(sq) + cell / 2f
    private fun centerY(sq: Int): Float = squareTop(sq) + cell / 2f

    private fun squareAt(x: Float, y: Float): Int {
        if (cell <= 0f) return -1
        val fx = ((x - ox) / cell).toInt()
        val fy = ((y - oy) / cell).toInt()
        if (fx < 0 || fx > 7 || fy < 0 || fy > 7) return -1
        val file = if (flipped) 7 - fx else fx
        val rank = if (flipped) fy else 7 - fy
        return rank * 8 + file
    }

    override fun onDraw(canvas: Canvas) {
        val st = state ?: return
        if (width == 0 || height == 0) return
        layoutGeometry()
        if (cell <= 0f) return

        val corner = cell * 0.07f
        val lip = min(context.dp(3f), min(ox, oy).coerceAtLeast(0f))

        rect.set(ox, oy, ox + span, oy + span)
        boardPath.reset()
        boardPath.addRoundRect(rect, corner, corner, Path.Direction.CW)

        shadersForCell()
        ensureSceneCache(canvas, corner, lip)

        val now = SystemClock.uptimeMillis()
        val moving = Motion.enabled(context)
        val pulse = if (moving) (0.5 + 0.5 * Math.sin(now / 520.0)).toFloat() else 0.5f
        val inCheck = st.inCheck(st.side)
        val checkSq = if (inCheck) st.kingSquare(st.side) else -1
        if (checkSq >= 0 && checkSq != checkTrackedSquare) {
            checkTrackedSquare = checkSq
            checkStarted = now
        } else if (checkSq < 0) {
            checkTrackedSquare = -1
        }
        val lastEnv = if (moving && lastFrom >= 0 && lastMoveStarted > 0L) {
            Motion.glowEnvelope(now - lastMoveStarted)
        } else {
            0f
        }
        val checkEnv = if (moving && checkTrackedSquare >= 0) {
            Motion.glowEnvelope(now - checkStarted)
        } else {
            0f
        }

        canvas.save()
        canvas.clipPath(boardPath)
        drawHighlights(canvas, pulse, lastEnv, checkEnv)
        drawBestCells(canvas)
        drawMarkCells(canvas)
        if (showCoordinates) drawCoordinates(canvas)
        drawHint(canvas)
        drawPieces(canvas, st)
        drawBestArrow(canvas)
        drawMarkArrows(canvas)
        drawMoveMarkers(canvas, st, pulse)
        canvas.restore()

        if (promoOptions.isNotEmpty()) drawPromotion(canvas, st)

        if (animating) {
            val elapsed = (SystemClock.uptimeMillis() - animStart).toFloat()
            val t = (elapsed / animDur).coerceIn(0f, 1f)
            val e = 1f - (1f - t) * (1f - t) * (1f - t)
            val piece = st.board[animTo]
            if (piece != EMPTY) {
                val fx = centerX(animFrom)
                val fy = centerY(animFrom)
                val tx = centerX(animTo)
                val ty = centerY(animTo)
                val pop = 1f + 0.05f * sin(t * Math.PI).toFloat()
                PieceArt.draw(
                    canvas, piece,
                    fx + (tx - fx) * e,
                    fy + (ty - fy) * e,
                    cell * 1.02f * pop
                )
            }
            if (t >= 1f) {
                animating = false
            } else {
                invalidateAnimFrame()
            }
        }

        if (dragging && dragSq >= 0) {
            val piece = st.board[dragSq]
            if (piece != EMPTY) {
                // A lifted piece throws a wider, softer shadow, clear of its base.
                PieceArt.drawShadow(
                    canvas,
                    dragX + cell * 0.01f,
                    dragY + cell * 0.34f,
                    cell * 0.94f,
                    cell * 0.28f,
                    128
                )
                PieceArt.draw(canvas, piece, dragX, dragY, cell * 1.12f, 255, false)
            }
        }

        val animated = selected >= 0 || lastEnv > 0.001f || checkEnv > 0.001f
        if (moving && windowVisible && isAttachedToWindow && !dragging && !animating && animated) {
            postInvalidateDelayed(HIGHLIGHT_FRAME_MS)
        }
    }

    /** The one rectangle the move animation needs repainted on the next frame. */
    private fun invalidateAnimFrame() {
        if (!animDirtySet) {
            postInvalidateOnAnimation()
            return
        }
        val l = animDirtyL.coerceAtLeast(0)
        val t = animDirtyT.coerceAtLeast(0)
        val r = animDirtyR.coerceAtMost(width)
        val b = animDirtyB.coerceAtMost(height)
        if (l < r && t < b) postInvalidateOnAnimation(l, t, r, b) else postInvalidateOnAnimation()
    }

    /** The bevelled frame the board sits in: a soft shadow, a lit lip and a dark seam. */
    private fun drawFrame(canvas: Canvas, corner: Float, lip: Float) {
        val left = ox - lip
        val top = oy - lip
        val right = ox + span + lip
        val bottom = oy + span + lip
        val radius = corner + lip * 0.6f

        // The whole board casts a soft shadow onto the page behind it.
        paint.shader = null
        paint.color = Color.argb(96, 0, 0, 0)
        val drop = lip * 0.7f + context.dp(1.4f)
        rect.set(left + lip * 0.2f, top + drop, right - lip * 0.2f, bottom + drop)
        canvas.drawRoundRect(rect, radius, radius, paint)

        // The frame takes its colour from the board palette, darker than the squares.
        val base = theme.dark
        val lit = mix(base, Color.WHITE, 0.34f)
        val mid = mix(base, Color.BLACK, 0.34f)
        val deep = mix(base, Color.BLACK, 0.66f)
        rect.set(left, top, right, bottom)
        paint.shader = LinearGradient(
            left, top, right, bottom,
            intArrayOf(lit, mid, deep),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        // The bevel: light on the upper-left edge, shadow on the lower-right.
        val inset = lip * 0.24f
        rect.set(left + inset, top + inset, right - inset, bottom - inset)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = lip * 0.42f
        stroke.shader = LinearGradient(
            left, top, right, bottom,
            intArrayOf(Color.argb(138, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(130, 0, 0, 0)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius - inset, radius - inset, stroke)
        stroke.shader = null

        // The bright inner lip that overhangs the squares.
        rect.set(ox - lip * 0.2f, oy - lip * 0.2f, ox + span + lip * 0.2f, oy + span + lip * 0.2f)
        stroke.strokeWidth = (lip * 0.32f).coerceAtLeast(1f)
        stroke.color = Color.argb(120, 255, 255, 255)
        canvas.drawRoundRect(rect, radius - lip * 0.35f, radius - lip * 0.35f, stroke)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt().coerceIn(0, 255)
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt().coerceIn(0, 255)
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, bl)
    }

    /** The radial shaders of the live highlights, built once for the current board size. */
    private fun shadersForCell() {
        if (shaderCell == cell) return
        shaderCell = cell
        lastGlowShader = RadialGradient(
            0f, 0f, cell * 0.82f,
            intArrayOf(Color.argb(255, 242, 178, 74), Color.argb(128, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP
        )
        selectGlowShader = RadialGradient(
            0f, 0f, cell * 0.80f,
            intArrayOf(Color.argb(255, 255, 208, 120), Color.argb(72, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        checkGlowShader = RadialGradient(
            0f, 0f, cell * 0.78f,
            intArrayOf(Color.argb(255, 238, 88, 60), Color.argb(0, 238, 88, 60)),
            null, Shader.TileMode.CLAMP
        )
        moveHaloShader = RadialGradient(
            0f, 0f, cell * 0.38f,
            intArrayOf(Color.argb(255, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
        captureHaloShader = RadialGradient(
            0f, 0f, cell * 0.52f,
            intArrayOf(Color.argb(255, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
    }

    /**
     * The frame, the squares, their finish, the inner shadow and the seam never change
     * while the board keeps its size, so they are painted once into one bitmap. A frame
     * of the board is then a single blit plus the live highlights and pieces.
     */
    private fun ensureSceneCache(canvas: Canvas, corner: Float, lip: Float) {
        val drop = lip * 0.7f + context.dp(1.4f)
        val left = ox - lip
        val top = oy - lip
        val right = ox + span + lip
        val bottom = oy + span + lip + drop
        val w = (right - left).toInt() + 2
        val h = (bottom - top).toInt() + 2
        var cache = boardCache
        if (cache == null || cacheSpan != span || cache.width != w || cache.height != h) {
            cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(cache)
            c.translate(-left, -top)
            drawFrame(c, corner, lip)
            c.save()
            c.clipPath(boardPath)
            drawSquares(c)
            drawFinish(c)
            drawTileBevel(c)
            drawSheen(c)
            drawInnerShadow(c)
            c.restore()

            // The crisp seam where the squares sit inside the frame.
            rect.set(ox, oy, ox + span, oy + span)
            stroke.style = Paint.Style.STROKE
            stroke.strokeWidth = context.dp(1f)
            stroke.color = Color.argb(84, 0, 0, 0)
            c.drawRoundRect(rect, corner, corner, stroke)
            rect.inset(context.dp(1f), context.dp(1f))
            val seam = context.dp(1f)
            stroke.strokeWidth = context.dp(0.8f)
            stroke.color = Color.argb(34, 255, 255, 255)
            c.drawRoundRect(rect, max(0f, corner - seam * 0.5f), max(0f, corner - seam * 0.5f), stroke)
            stroke.shader = null

            boardCache = cache
            cacheSpan = span
            cacheLeft = left
            cacheTop = top
            cacheW = w
            cacheH = h
        }
        canvas.drawBitmap(cache, cacheLeft, cacheTop, bitmapPaint)
    }

    /**
     * The finish of the squares, drawn once into the cached board surface: the same
     * materials the 3D board uses, at the scale a flat board can carry.
     */
    private fun drawFinish(canvas: Canvas) {
        when (boardMaterial) {
            Material.WOOD -> drawWood(canvas)
            Material.MARBLE -> drawMarble(canvas)
            Material.OBSIDIAN -> drawGloss(canvas)
            Material.CERAMIC -> drawCeramic(canvas)
            else -> drawIvory(canvas)
        }
    }

    /** Flowing wood grain, a warm wash and the odd knot, different on every square. */
    private fun drawWood(canvas: Canvas) {
        for (sq in 0..63) {
            val left = squareLeft(sq)
            val top = squareTop(sq)
            val seed = (sq * 37 + (sq shr 3) * 11) % 11
            if (seed % 3 == 0) {
                paint.color = Color.argb(9 + (seed % 4) * 3, 92, 58, 26)
                canvas.drawRect(left, top, left + cell, top + cell, paint)
            }
            stroke.style = Paint.Style.STROKE
            stroke.strokeCap = Paint.Cap.ROUND
            for (k in 0 until 4) {
                val shift = (((seed + k * 3) % 5) - 2) * cell * 0.05f
                val y = top + cell * (0.13f + k * 0.24f) + shift
                val wave = cell * (0.042f + 0.028f * ((seed + k) % 3))
                val dir = if ((seed + k) % 2 == 0) 1f else -1f
                stroke.strokeWidth = cell * (0.008f + 0.006f * ((seed + k) % 2))
                stroke.color = Color.argb(14 + k * 4, 42, 25, 10)
                finishPath.reset()
                finishPath.moveTo(left - cell * 0.04f, y)
                finishPath.cubicTo(
                    left + cell * 0.3f, y + wave * dir,
                    left + cell * 0.68f, y - wave * dir,
                    left + cell * 1.04f, y + wave * 0.35f
                )
                canvas.drawPath(finishPath, stroke)
            }
            if (seed % 4 == 0) {
                val kx = left + cell * (0.28f + 0.1f * (seed % 4))
                val ky = top + cell * (0.36f + 0.08f * ((seed + 1) % 4))
                for (r in 0 until 2) {
                    stroke.strokeWidth = cell * (0.012f - r * 0.004f)
                    stroke.color = Color.argb(20 - r * 7, 42, 25, 10)
                    canvas.drawOval(
                        kx - cell * (0.10f - r * 0.03f),
                        ky - cell * (0.034f - r * 0.01f),
                        kx + cell * (0.10f - r * 0.03f),
                        ky + cell * (0.034f - r * 0.01f),
                        stroke
                    )
                }
            }
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    /** Soft clouds and two weights of flowing veins through the stone. */
    private fun drawMarble(canvas: Canvas) {
        for (sq in 0..63) {
            val left = squareLeft(sq)
            val top = squareTop(sq)
            val seed = (sq * 23 + (sq shr 3) * 7) % 9
            paint.shader = RadialGradient(
                left + cell * (0.25f + 0.1f * (seed % 4)),
                top + cell * (0.3f + 0.12f * (seed % 3)),
                cell * 0.75f,
                intArrayOf(Color.argb(10 + (seed % 3) * 3, 130, 142, 156), Color.argb(0, 130, 142, 156)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(left, top, left + cell, top + cell, paint)
        }
        paint.shader = null

        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        for (pass in 0 until 2) {
            val count = if (pass == 0) 6 else 10
            stroke.strokeWidth = if (pass == 0) cell * 0.03f else cell * 0.012f
            for (i in 0 until count) {
                var x = ox + span * ((i + 0.3f) / count)
                var y = oy - cell * 0.1f
                finishPath.reset()
                finishPath.moveTo(x, y)
                var step = 0
                while (y < oy + span + cell * 0.1f) {
                    val swing = cell * ((if ((i + step) % 2 == 0) 0.42f else -0.34f) * (0.6f + 0.12f * pass))
                    val nx = (x + swing).coerceIn(ox - cell * 0.1f, ox + span + cell * 0.1f)
                    val ny = y + cell * 0.62f
                    val cx = (x + nx) / 2f + swing * 0.35f
                    finishPath.quadTo(cx, (y + ny) / 2f, nx, ny)
                    x = nx
                    y = ny
                    step++
                }
                stroke.color = if (pass == 0) {
                    Color.argb(24 + (i % 3) * 8, 110, 122, 136)
                } else {
                    Color.argb(14 + (i % 3) * 5, 148, 160, 174)
                }
                canvas.drawPath(finishPath, stroke)
            }
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    /** Dark glass: a deep sheen, two streaks and a corner glare like polished stone. */
    private fun drawGloss(canvas: Canvas) {
        paint.shader = LinearGradient(
            ox, oy, ox + span, oy + span,
            intArrayOf(Color.argb(54, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(40, 0, 0, 0)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)

        paint.shader = LinearGradient(
            ox + span * 0.05f, oy,
            ox + span * 0.55f, oy + span,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(30, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)

        paint.shader = LinearGradient(
            ox + span * 0.45f, oy + span * 0.1f,
            ox + span * 0.85f, oy + span,
            intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(18, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)

        paint.shader = RadialGradient(
            ox + span * 0.16f, oy + span * 0.12f, span * 0.55f,
            intArrayOf(Color.argb(46, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)
        paint.shader = null
    }

    /** Fine chalky speckle, the same on every repaint. */
    private fun drawCeramic(canvas: Canvas) {
        for (sq in 0..63) {
            val left = squareLeft(sq)
            val top = squareTop(sq)
            var seed = (sq * 2654435761L) and 0x7FFFFFFF
            for (i in 0 until 9) {
                seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFF
                val fx = (seed % 1000).toFloat() / 1000f
                seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFF
                val fy = (seed % 1000).toFloat() / 1000f
                val r = cell * (0.012f + 0.016f * ((seed shr 8) % 3).toFloat() / 2f)
                paint.color = if ((seed shr 12) % 2 == 0L) {
                    Color.argb(16, 255, 255, 255)
                } else {
                    Color.argb(12, 0, 0, 0)
                }
                canvas.drawCircle(left + cell * fx, top + cell * fy, r, paint)
            }
        }
    }

    /** Warm shell banding for ivory: soft diagonal light and a fine curved line. */
    private fun drawIvory(canvas: Canvas) {
        for (sq in 0..63) {
            val left = squareLeft(sq)
            val top = squareTop(sq)
            val seed = (sq * 17 + (sq shr 3) * 5) % 5
            paint.shader = LinearGradient(
                left, top, left + cell, top + cell,
                intArrayOf(Color.argb(10, 255, 246, 226), Color.argb(0, 255, 246, 226), Color.argb(9, 90, 62, 34)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(left, top, left + cell, top + cell, paint)
            stroke.style = Paint.Style.STROKE
            stroke.strokeCap = Paint.Cap.ROUND
            stroke.strokeWidth = cell * 0.012f
            stroke.color = Color.argb(10, 120, 86, 48)
            finishPath.reset()
            val y = top + cell * (0.3f + seed * 0.12f)
            finishPath.moveTo(left, y)
            finishPath.cubicTo(left + cell * 0.35f, y - cell * 0.08f, left + cell * 0.65f, y + cell * 0.08f, left + cell, y)
            canvas.drawPath(finishPath, stroke)
        }
        paint.shader = null
        stroke.strokeCap = Paint.Cap.BUTT
    }

    /** A faint bevel and seam on every square, so the board reads as individual tiles. */
    private fun drawTileBevel(canvas: Canvas) {
        for (sq in 0..63) {
            val l = squareLeft(sq)
            val t = squareTop(sq)
            val r = l + cell
            val b = t + cell
            paint.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.argb(20, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(24, 0, 0, 0)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(l, t, r, b, paint)
            paint.shader = null
            val inset = cell * 0.025f
            stroke.style = Paint.Style.STROKE
            stroke.strokeWidth = (cell * 0.012f).coerceAtLeast(1f)
            stroke.color = Color.argb(22, 255, 255, 255)
            canvas.drawLine(l + inset, t + inset, r - inset, t + inset, stroke)
            canvas.drawLine(l + inset, t + inset, l + inset, b - inset, stroke)
            stroke.color = Color.argb(28, 0, 0, 0)
            canvas.drawLine(l + inset, b - inset, r - inset, b - inset, stroke)
            canvas.drawLine(r - inset, t + inset, r - inset, b - inset, stroke)
        }
    }

    private fun drawSquares(canvas: Canvas) {
        for (sq in 0..63) {
            val light = ((sq shr 3) + (sq and 7)) % 2 == 1
            val base = if (light) theme.light else theme.dark
            val tone = (((sq * 7 + (sq shr 3) * 5) % 5) - 2) * 0.012f
            paint.color = mix(base, if (tone >= 0f) Color.WHITE else Color.BLACK, kotlin.math.abs(tone))
            val l = squareLeft(sq)
            val t = squareTop(sq)
            canvas.drawRect(l, t, l + cell, t + cell, paint)
        }
    }

    /** A shadow under the frame lip and a soft rim of light on the far edges. */
    private fun drawInnerShadow(canvas: Canvas) {
        val edge = cell * 0.55f
        paint.shader = LinearGradient(
            0f, oy, 0f, oy + edge,
            Color.argb(96, 0, 0, 0), Color.argb(0, 0, 0, 0), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + edge, paint)
        paint.shader = LinearGradient(
            ox, 0f, ox + edge * 0.8f, 0f,
            Color.argb(64, 0, 0, 0), Color.argb(0, 0, 0, 0), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + edge * 0.8f, oy + span, paint)
        paint.shader = LinearGradient(
            0f, oy + span, 0f, oy + span - edge * 0.6f,
            Color.argb(34, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy + span - edge * 0.6f, ox + span, oy + span, paint)
        paint.shader = LinearGradient(
            ox + span, 0f, ox + span - edge * 0.5f, 0f,
            Color.argb(24, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox + span - edge * 0.5f, oy, ox + span, oy + span, paint)
        paint.shader = null
    }

    private fun drawHighlights(canvas: Canvas, pulse: Float, lastEnv: Float, checkEnv: Float) {
        // The last move: two soft amber glows that bloom and fade over a quiet mark.
        if (lastFrom >= 0) {
            glowSquare(canvas, lastFrom, pulse, lastEnv, 50f + 20f * pulse)
            glowSquare(canvas, lastTo, pulse, lastEnv, 66f + 28f * pulse)
        }

        if (checkTrackedSquare >= 0) {
            checkSquareMark(canvas, checkTrackedSquare, pulse, checkEnv)
        }

        if (selected >= 0) drawSelected(canvas, selected, pulse)
    }

    /** The king in check: a quiet coral mark under a pulse that blooms and fades away. */
    private fun checkSquareMark(canvas: Canvas, sq: Int, pulse: Float, env: Float) {
        val l = squareLeft(sq)
        val t = squareTop(sq)
        tileRect.set(l + cell * 0.035f, t + cell * 0.035f, l + cell * 0.965f, t + cell * 0.965f)
        paint.shader = null
        paint.color = Color.argb(28, 238, 88, 60)
        canvas.drawRoundRect(tileRect, cell * 0.16f, cell * 0.16f, paint)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = context.dp(1.2f).coerceAtLeast(1f)
        stroke.color = Color.argb(92, 238, 88, 60)
        canvas.drawRoundRect(tileRect, cell * 0.16f, cell * 0.16f, stroke)
        if (env <= 0.001f) return
        val shader = checkGlowShader ?: return
        val cx = centerX(sq)
        val cy = centerY(sq)
        val k = (0.72f + 0.05f * pulse) / 0.78f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(k, k)
        glowPaint.shader = shader
        glowPaint.alpha = ((150f + 60f * pulse) * env).toInt().coerceIn(0, 255)
        canvas.drawCircle(0f, 0f, cell * 0.78f, glowPaint)
        canvas.restore()
        glowPaint.shader = null
    }

    /** The legal move markers sit above the pieces so a capture ring reads cleanly. */
    private fun drawMoveMarkers(canvas: Canvas, st: GameState, pulse: Float) {
        if (selected < 0) return
        for (m in targetMoves) {
            val to = Mv.to(m)
            val occupied = st.board[to] != EMPTY || Mv.flag(m) == Mv.EN_PASSANT
            if (occupied) {
                drawCaptureTarget(canvas, to, pulse)
            } else {
                drawMoveTarget(canvas, to, pulse)
            }
        }
    }

    /** One square of the last move: a quiet amber mark under a bloom that fades out. */
    private fun glowSquare(canvas: Canvas, sq: Int, pulse: Float, env: Float, alpha: Float) {
        val l = squareLeft(sq)
        val t = squareTop(sq)
        tileRect.set(l + cell * 0.02f, t + cell * 0.02f, l + cell * 0.98f, t + cell * 0.98f)
        paint.shader = null
        paint.color = Color.argb(30, 242, 178, 74)
        canvas.drawRoundRect(tileRect, cell * 0.16f, cell * 0.16f, paint)
        if (env > 0.001f) {
            val shader = lastGlowShader
            if (shader != null) {
                val cx = l + cell / 2f
                val cy = t + cell / 2f
                canvas.save()
                canvas.translate(cx, cy)
                glowPaint.shader = shader
                glowPaint.alpha = (alpha * env).toInt().coerceIn(0, 255)
                tileRect.set(-cell * 0.48f, -cell * 0.48f, cell * 0.48f, cell * 0.48f)
                canvas.drawRoundRect(tileRect, cell * 0.16f, cell * 0.16f, glowPaint)
                canvas.restore()
                glowPaint.shader = null
            }
        }
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = context.dp(1.2f).coerceAtLeast(1f)
        val ring = 64f + (104f + 56f * pulse - 64f) * env
        stroke.color = Color.argb(ring.toInt().coerceIn(0, 255), 242, 178, 74)
        tileRect.set(l + cell * 0.065f, t + cell * 0.065f, l + cell * 0.935f, t + cell * 0.935f)
        canvas.drawRoundRect(tileRect, cell * 0.13f, cell * 0.13f, stroke)
    }

    /** The selected square: a warm pool of light, a soft halo and a crisp inner ring. */
    private fun drawSelected(canvas: Canvas, sq: Int, pulse: Float) {
        val l = squareLeft(sq)
        val t = squareTop(sq)
        val cx = l + cell / 2f
        val cy = t + cell / 2f
        val shader = selectGlowShader
        if (shader != null) {
            canvas.save()
            canvas.translate(cx, cy)
            glowPaint.shader = shader
            glowPaint.alpha = (84f + 30f * pulse).toInt().coerceIn(0, 255)
            tileRect.set(-cell * 0.47f, -cell * 0.47f, cell * 0.47f, cell * 0.47f)
            canvas.drawRoundRect(tileRect, cell * 0.17f, cell * 0.17f, glowPaint)
            canvas.restore()
            glowPaint.shader = null
        }
        tileRect.set(l + cell * 0.03f, t + cell * 0.03f, l + cell * 0.97f, t + cell * 0.97f)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = cell * 0.085f
        stroke.color = Color.argb((60 + 46 * pulse).toInt().coerceIn(0, 255), 242, 178, 74)
        canvas.drawRoundRect(tileRect, cell * 0.17f, cell * 0.17f, stroke)
        stroke.strokeWidth = cell * 0.040f
        stroke.color = Color.argb(240, 255, 208, 120)
        tileRect.inset(cell * 0.028f, cell * 0.028f)
        canvas.drawRoundRect(tileRect, cell * 0.15f, cell * 0.15f, stroke)
    }

    /** A quiet square a piece can move to: a pulsing halo, a ring and a bright core. */
    private fun drawMoveTarget(canvas: Canvas, sq: Int, pulse: Float) {
        val cx = centerX(sq)
        val cy = centerY(sq)
        val shader = moveHaloShader
        canvas.save()
        canvas.translate(cx, cy)
        if (shader != null) {
            val k = (0.34f + 0.04f * pulse) / 0.38f
            canvas.save()
            canvas.scale(k, k)
            glowPaint.shader = shader
            glowPaint.alpha = (96f + 40f * pulse).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, cell * 0.38f, glowPaint)
            canvas.restore()
            glowPaint.shader = null
        }
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = cell * 0.045f
        stroke.color = Color.argb((150 + 70 * pulse).toInt().coerceIn(0, 255), 242, 178, 74)
        canvas.drawCircle(0f, 0f, cell * (0.155f + 0.012f * pulse), stroke)
        paint.shader = null
        paint.color = Color.argb(242, 242, 178, 74)
        canvas.drawCircle(0f, 0f, cell * (0.115f + 0.012f * pulse), paint)
        paint.color = Color.argb(115, 255, 245, 220)
        canvas.drawCircle(-cell * 0.03f, -cell * 0.03f, cell * 0.035f, paint)
        canvas.restore()
    }

    /** A capture target: a larger pulsing ring and halo around the piece to take. */
    private fun drawCaptureTarget(canvas: Canvas, sq: Int, pulse: Float) {
        val cx = centerX(sq)
        val cy = centerY(sq)
        val shader = captureHaloShader
        canvas.save()
        canvas.translate(cx, cy)
        if (shader != null) {
            val k = (0.48f + 0.03f * pulse) / 0.52f
            canvas.save()
            canvas.scale(k, k)
            glowPaint.shader = shader
            glowPaint.alpha = (84f + 36f * pulse).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, cell * 0.52f, glowPaint)
            canvas.restore()
            glowPaint.shader = null
        }
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = cell * 0.062f
        stroke.color = Color.argb((220 + 30 * pulse).toInt().coerceIn(0, 255), 242, 178, 74)
        canvas.drawCircle(0f, 0f, cell * (0.40f + 0.018f * pulse), stroke)
        stroke.strokeWidth = cell * 0.022f
        stroke.color = Color.argb((120 + 60 * pulse).toInt().coerceIn(0, 255), 255, 214, 130)
        canvas.drawCircle(0f, 0f, cell * (0.47f + 0.02f * pulse), stroke)
        stroke.strokeCap = Paint.Cap.BUTT
        canvas.restore()
    }

    private fun drawCoordinates(canvas: Canvas) {
        text.textSize = cell * 0.16f
        for (fi in 0..7) {
            val file = if (flipped) 7 - fi else fi
            val light = (file and 1) == 1
            text.color = if (light) theme.inkOnLight else theme.inkOnDark
            val s = (('a'.code + file).toChar()).toString()
            canvas.drawText(s, ox + fi * cell + cell * 0.075f, oy + 7 * cell + cell * 0.83f, text)
        }
        for (ri in 0..7) {
            val rank = if (flipped) ri else 7 - ri
            val leftFile = if (flipped) 7 else 0
            val light = ((rank + leftFile) % 2) == 1
            text.color = if (light) theme.inkOnLight else theme.inkOnDark
            val s = (('1'.code + rank).toChar()).toString()
            canvas.drawText(s, ox + cell * 0.075f, oy + ri * cell + cell * 0.24f, text)
        }
    }

    private fun drawSheen(canvas: Canvas) {
        paint.shader = LinearGradient(
            ox, oy, ox + span * 0.9f, oy + span,
            intArrayOf(Color.argb(16, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(10, 0, 0, 0)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)
        paint.shader = null
    }
    private fun drawHint(canvas: Canvas) {
        if (hintFrom < 0 || SystemClock.uptimeMillis() > hintUntil) return
        val fx = centerX(hintFrom)
        val fy = centerY(hintFrom)
        val tx = centerX(hintTo)
        val ty = centerY(hintTo)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = cell * 0.085f
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.color = Color.argb(190, 90, 210, 168)
        canvas.drawLine(fx, fy, tx, ty, stroke)

        val key = (hintFrom.toLong() shl 40) or (hintTo.toLong() shl 32) or cell.toLong()
        if (hintPathKey != key) {
            val angle = Math.atan2((ty - fy).toDouble(), (tx - fx).toDouble())
            val head = cell * 0.24f
            hintPath.reset()
            hintPath.moveTo(tx, ty)
            hintPath.lineTo(
                tx - head * Math.cos(angle - 0.5).toFloat(),
                ty - head * Math.sin(angle - 0.5).toFloat()
            )
            hintPath.lineTo(
                tx - head * Math.cos(angle + 0.5).toFloat(),
                ty - head * Math.sin(angle + 0.5).toFloat()
            )
            hintPath.close()
            hintPathKey = key
        }
        paint.color = Color.argb(190, 90, 210, 168)
        canvas.drawPath(hintPath, paint)
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun drawPieces(canvas: Canvas, st: GameState) {
        canvas.getClipBounds(clipRect)
        val pad = cell * 0.95f
        val left = clipRect.left - pad
        val top = clipRect.top - pad
        val right = clipRect.right + pad
        val bottom = clipRect.bottom + pad
        // Every piece casts a soft contact shadow first, so no shadow lands on a piece.
        for (sq in 0..63) {
            val piece = st.board[sq]
            if (piece == EMPTY) continue
            if (animating && sq == animTo) continue
            if (dragging && sq == dragSq) continue
            if (selected == sq && dragging) continue
            val cx = centerX(sq)
            val cy = centerY(sq)
            if (cx < left || cx > right || cy < top || cy > bottom) continue
            PieceArt.drawShadow(
                canvas,
                cx,
                cy + cell * 0.40f,
                cell * 0.68f,
                cell * 0.17f,
                126
            )
        }
        for (sq in 0..63) {
            val piece = st.board[sq]
            if (piece == EMPTY) continue
            if (animating && sq == animTo) continue
            if (dragging && sq == dragSq) continue
            if (selected == sq && dragging) continue
            val cx = centerX(sq)
            val cy = centerY(sq)
            if (cx < left || cx > right || cy < top || cy > bottom) continue
            PieceArt.draw(canvas, piece, cx, cy, cell * 1.04f, 255, false)
        }
    }

    /** The engine's best move: a soft accent wash on its two squares, under the pieces. */
    private fun drawBestCells(canvas: Canvas) {
        if (bestFrom !in 0..63 || bestTo !in 0..63 || bestFrom == bestTo) return
        drawBestCell(canvas, bestFrom)
        drawBestCell(canvas, bestTo)
    }

    private fun drawBestCell(canvas: Canvas, sq: Int) {
        val l = squareLeft(sq)
        val t = squareTop(sq)
        tileRect.set(l + cell * 0.035f, t + cell * 0.035f, l + cell * 0.965f, t + cell * 0.965f)
        paint.shader = null
        paint.alpha = 255
        paint.color = BEST_FILL
        canvas.drawRoundRect(tileRect, cell * 0.16f, cell * 0.16f, paint)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = context.dp(1.2f).coerceAtLeast(1f)
        stroke.color = BEST_RING
        canvas.drawRoundRect(tileRect, cell * 0.16f, cell * 0.16f, stroke)
    }

    /** The engine's best move arrow, drawn apart from the player's own arrows. */
    private fun drawBestArrow(canvas: Canvas) {
        if (bestFrom !in 0..63 || bestTo !in 0..63 || bestFrom == bestTo) return
        val fx = centerX(bestFrom)
        val fy = centerY(bestFrom)
        val tx = centerX(bestTo)
        val ty = centerY(bestTo)
        val dx = tx - fx
        val dy = ty - fy
        val len = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
        if (len < 1f) return
        val ux = dx / len
        val uy = dy / len
        val head = cell * 0.34f
        paint.shader = null
        paint.alpha = 255
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = cell * 0.12f
        stroke.color = BEST_LINE
        canvas.drawLine(fx, fy, tx - ux * head * 0.85f, ty - uy * head * 0.85f, stroke)
        val angle = Math.atan2(dy.toDouble(), dx.toDouble())
        bestPath.reset()
        bestPath.moveTo(tx, ty)
        bestPath.lineTo(tx - head * Math.cos(angle - 0.5).toFloat(), ty - head * Math.sin(angle - 0.5).toFloat())
        bestPath.lineTo(tx - head * Math.cos(angle + 0.5).toFloat(), ty - head * Math.sin(angle + 0.5).toFloat())
        bestPath.close()
        paint.color = BEST_LINE
        canvas.drawPath(bestPath, paint)
        stroke.strokeCap = Paint.Cap.BUTT
    }

    /** The player's own notes: plan (green) or threat (red) squares, under the pieces. */
    private fun drawMarkCells(canvas: Canvas) {
        paint.shader = null
        paint.alpha = 255
        for (sq in 0..63) {
            val mark = markCells[sq]
            if (mark == 0) continue
            paint.color = if (mark == 1) PLAN_FILL else THREAT_FILL
            val l = squareLeft(sq)
            val t = squareTop(sq)
            canvas.drawRect(l, t, l + cell, t + cell, paint)
        }
    }

    /** The mark arrows, drawn over the pieces so they stay readable. */
    private fun drawMarkArrows(canvas: Canvas) {
        if (markArrows.isEmpty()) return
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = cell * 0.10f
        val head = cell * 0.30f
        paint.shader = null
        paint.alpha = 255
        for (i in markArrows.indices step 2) {
            val from = markArrows[i]
            val to = markArrows[i + 1]
            if (from !in 0..63 || to !in 0..63 || from == to) continue
            val color = if (markCells[from] == 2) THREAT_LINE else PLAN_LINE
            stroke.color = color
            val fx = centerX(from)
            val fy = centerY(from)
            val tx = centerX(to)
            val ty = centerY(to)
            val dx = tx - fx
            val dy = ty - fy
            val len = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
            if (len < 1f) continue
            val ux = dx / len
            val uy = dy / len
            canvas.drawLine(fx, fy, tx - ux * head * 0.85f, ty - uy * head * 0.85f, stroke)
            val angle = Math.atan2(dy.toDouble(), dx.toDouble())
            markPath.reset()
            markPath.moveTo(tx, ty)
            markPath.lineTo(tx - head * Math.cos(angle - 0.5).toFloat(), ty - head * Math.sin(angle - 0.5).toFloat())
            markPath.lineTo(tx - head * Math.cos(angle + 0.5).toFloat(), ty - head * Math.sin(angle + 0.5).toFloat())
            markPath.close()
            paint.color = color
            canvas.drawPath(markPath, paint)
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun drawPromotion(canvas: Canvas, st: GameState) {
        paint.shader = null
        paint.color = Color.argb(180, 12, 8, 6)
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)

        val pw = cell * 4.3f
        val ph = cell * 1.2f
        val px = ox + (span - pw) / 2f
        val py = oy + (span - ph) / 2f
        val radius = ph * 0.32f

        // The picker floats over the board with its own shadow and a bevelled rim.
        rect.set(px - cell * 0.04f, py + cell * 0.10f, px + pw + cell * 0.04f, py + ph + cell * 0.14f)
        paint.color = Color.argb(110, 0, 0, 0)
        canvas.drawRoundRect(rect, radius * 1.05f, radius * 1.05f, paint)

        rect.set(px, py, px + pw, py + ph)
        paint.shader = LinearGradient(
            px, py, px, py + ph,
            intArrayOf(mix(Palette.cardHi, Color.WHITE, 0.10f), mix(Palette.card, Color.BLACK, 0.18f)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = context.dp(1.4f)
        stroke.color = Color.argb(160, 242, 178, 74)
        canvas.drawRoundRect(rect, radius, radius, stroke)
        stroke.strokeWidth = context.dp(0.8f)
        stroke.color = Color.argb(70, 255, 255, 255)
        rect.inset(context.dp(2f), context.dp(2f))
        canvas.drawRoundRect(rect, radius - context.dp(1.5f), radius - context.dp(1.5f), stroke)

        promoRects.clear()
        val step = pw / 4f
        for (i in 0..3) {
            val left = px + step * i
            promoRects.add(RectF(left, py, left + step, py + ph))
            if (i > 0) {
                stroke.style = Paint.Style.STROKE
                stroke.strokeWidth = context.dp(0.8f)
                stroke.color = Color.argb(46, 255, 255, 255)
                canvas.drawLine(left, py + ph * 0.22f, left, py + ph * 0.78f, stroke)
            }
            val m = promoOptions.getOrNull(i) ?: continue
            val cx = left + step / 2f
            val cy = py + ph / 2f
            PieceArt.drawShadow(canvas, cx, cy + ph * 0.30f, ph * 0.52f, ph * 0.12f, 90)
            PieceArt.draw(canvas, Mv.promo(m) or st.side, cx, cy, ph * 0.96f, 255, false)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val st = state ?: return false
        if (markMode) return handleMarkTouch(event)
        if (!interactive) return false
        if (promoOptions.isNotEmpty()) return handlePromotion(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                val sq = squareAt(event.x, event.y)
                if (sq < 0) return true

                if (selected >= 0) {
                    val m = targetMoves.firstOrNull { Mv.to(it) == sq }
                    if (m != null) {
                        attemptMove(m, st)
                        return true
                    }
                }

                val piece = st.board[sq]
                if (piece != EMPTY && colorOf(piece) == st.side) {
                    selected = sq
                    targetMoves = st.movesFrom(sq)
                    dragSq = sq
                    dragging = false
                    dragX = event.x
                    dragY = event.y
                    invalidate()
                } else {
                    selected = -1
                    targetMoves = emptyList()
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragSq >= 0) {
                    val oldX = dragX
                    val oldY = dragY
                    val wasDragging = dragging
                    dragX = event.x
                    dragY = event.y
                    if (!dragging && (abs(event.x - downX) > cell * 0.13f || abs(event.y - downY) > cell * 0.13f)) {
                        dragging = true
                    }
                    if (dragging) {
                        if (wasDragging) invalidateDragSpan(oldX, oldY, dragX, dragY) else invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (dragging && dragSq >= 0) {
                    val sq = squareAt(event.x, event.y)
                    val m = targetMoves.firstOrNull { Mv.to(it) == sq }
                    if (m != null) {
                        attemptMove(m, st)
                    } else {
                        dragging = false
                        invalidate()
                    }
                }
                dragSq = -1
                dragging = false
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                dragSq = -1
                dragging = false
                invalidate()
                return true
            }
        }
        return true
    }

    /** Repaints only the span between the old and the new point of a dragged piece. */
    private fun invalidateDragSpan(oldX: Float, oldY: Float, newX: Float, newY: Float) {
        val pad = cell * 0.95f
        val l = (min(oldX, newX) - pad).toInt().coerceAtLeast(0)
        val t = (min(oldY, newY) - pad).toInt().coerceAtLeast(0)
        val r = (max(oldX, newX) + pad).toInt().coerceAtMost(width)
        val b = (max(oldY, newY) + pad).toInt().coerceAtMost(height)
        if (l < r && t < b) invalidate(l, t, r, b) else invalidate()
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
                    markTapped?.invoke(from)
                } else if (to >= 0) {
                    markDragged?.invoke(from, to)
                }
            }
            MotionEvent.ACTION_CANCEL -> markDown = -1
        }
        return true
    }

    private fun attemptMove(m: Int, st: GameState) {
        val moves = targetMoves
        if (Mv.promo(m) != 0) {
            promoOptions = moves.filter { Mv.to(it) == Mv.to(m) }
            selected = -1
            targetMoves = emptyList()
            dragSq = -1
            dragging = false
            invalidate()
            return
        }
        commit(m)
    }

    private fun commit(m: Int) {
        selected = -1
        targetMoves = emptyList()
        dragSq = -1
        dragging = false
        invalidate()
        onMove?.invoke(m)
    }

    private fun handlePromotion(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        for (i in promoRects.indices) {
            if (promoRects[i].contains(event.x, event.y)) {
                val m = promoOptions.getOrNull(i)
                promoOptions = emptyList()
                promoRects.clear()
                invalidate()
                if (m != null) commit(m)
                return true
            }
        }
        promoOptions = emptyList()
        promoRects.clear()
        invalidate()
        return true
    }

    private companion object {
        /** About twenty-five frames a second for the slow glows: plenty for a breath. */
        const val HIGHLIGHT_FRAME_MS = 40L

        val PLAN_FILL = Color.argb(90, 90, 210, 168)
        val THREAT_FILL = Color.argb(90, 238, 107, 77)
        val PLAN_LINE = Color.argb(225, 90, 210, 168)
        val THREAT_LINE = Color.argb(225, 238, 107, 77)
        val BEST_FILL = Color.argb(64, 242, 178, 74)
        val BEST_RING = Color.argb(138, 242, 178, 74)
        val BEST_LINE = Color.argb(240, 242, 178, 74)
    }
}
