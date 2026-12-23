package com.gambit.chess.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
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
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Squares and the sheen never change while the board keeps its size, so they are
    // rendered once into a bitmap instead of being painted again on every frame.
    private var boardCache: Bitmap? = null
    private var cacheSpan = 0f

    private val checkGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glowSquare = -1
    private var glowCell = 0f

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

    override fun setLastMove(from: Int, to: Int) {
        lastFrom = from
        lastTo = to
        invalidate()
    }

    override fun clearLastMove() {
        lastFrom = -1
        lastTo = -1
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

    override fun animateMove(from: Int, to: Int) {
        animFrom = from
        animTo = to
        animStart = SystemClock.uptimeMillis()
        animating = true
        invalidate()
    }

    override fun cancelAnimation() {
        animating = false
    }

    override fun refresh() {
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

        val corner = cell * 0.075f

        paint.color = Color.argb(80, 0, 0, 0)
        rect.set(ox + cell * 0.02f, oy + cell * 0.16f, ox + span, oy + span + cell * 0.16f)
        canvas.drawRoundRect(rect, corner, corner, paint)

        rect.set(ox, oy, ox + span, oy + span)
        boardPath.reset()
        boardPath.addRoundRect(rect, corner, corner, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(boardPath)
        drawBoardSurface(canvas)
        drawHighlights(canvas, st)
        drawMarks(canvas)
        if (showCoordinates) drawCoordinates(canvas)
        drawHint(canvas)
        drawPieces(canvas, st)
        canvas.restore()

        rect.set(ox, oy, ox + span, oy + span)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = context.dp(1f)
        stroke.color = Color.argb(48, 255, 255, 255)
        canvas.drawRoundRect(rect, corner, corner, stroke)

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
                    cell * 0.94f * pop
                )
            }
            if (t >= 1f) animating = false else postInvalidateOnAnimation()
        }

        if (dragging && dragSq >= 0) {
            val piece = st.board[dragSq]
            if (piece != EMPTY) {
                paint.color = Color.argb(60, 0, 0, 0)
                canvas.drawCircle(dragX, dragY + cell * 0.16f, cell * 0.34f, paint)
                PieceArt.draw(canvas, piece, dragX, dragY, cell * 1.04f)
            }
        }
    }

    private fun drawBoardSurface(canvas: Canvas) {
        val px = span.toInt().coerceAtLeast(1)
        var cache = boardCache
        if (cache == null || cacheSpan != span || cache.width != px) {
            cache = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val c = Canvas(cache)
            c.translate(-ox, -oy)
            drawSquares(c)
            drawFinish(c)
            drawSheen(c)
            boardCache = cache
            cacheSpan = span
        }
        canvas.drawBitmap(cache, ox, oy, bitmapPaint)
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
            else -> Unit
        }
    }

    private fun drawWood(canvas: Canvas) {
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = cell * 0.018f
        for (sq in 0..63) {
            val left = squareLeft(sq)
            val top = squareTop(sq)
            val seed = (sq * 37 + (sq shr 3) * 11) % 7
            // Each square starts its grain at a different height, so the lines do not
            // line up into stripes across the row.
            val shift = ((seed % 5) - 2) * cell * 0.045f
            for (k in 0 until 3) {
                val y = top + cell * (0.2f + k * 0.3f) + shift + cell * 0.02f * ((seed + k) % 3)
                stroke.color = Color.argb(12 + k * 4, 46, 28, 12)
                finishPath.reset()
                finishPath.moveTo(left + cell * 0.04f, y)
                finishPath.quadTo(
                    left + cell * 0.5f,
                    y + cell * 0.06f * (((seed + k) % 2) * 2 - 1),
                    left + cell * 0.96f,
                    y
                )
                canvas.drawPath(finishPath, stroke)
            }
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun drawMarble(canvas: Canvas) {
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = cell * 0.03f
        for (i in 0 until 7) {
            finishPath.reset()
            var x = ox + span * (0.05f + i * 0.16f)
            var y = oy
            finishPath.moveTo(x, y)
            var step = 0
            while (y < oy + span) {
                val nx = (x + cell * (0.35f * (((i + step) % 3) - 1))).coerceIn(ox, ox + span)
                val ny = y + cell * 0.85f
                finishPath.lineTo(nx, ny)
                x = nx
                y = ny
                step++
            }
            stroke.color = Color.argb(16 + (i % 3) * 6, 106, 118, 130)
            canvas.drawPath(finishPath, stroke)
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun drawGloss(canvas: Canvas) {
        paint.shader = LinearGradient(
            ox, oy, ox + span * 0.7f, oy + span,
            intArrayOf(Color.argb(46, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(26, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)
        paint.shader = null
    }

    private fun drawSquares(canvas: Canvas) {
        for (sq in 0..63) {
            val light = ((sq shr 3) + (sq and 7)) % 2 == 1
            paint.color = if (light) theme.light else theme.dark
            val l = squareLeft(sq)
            val t = squareTop(sq)
            canvas.drawRect(l, t, l + cell, t + cell, paint)
        }
    }

    private fun drawHighlights(canvas: Canvas, st: GameState) {
        if (lastFrom >= 0) {
            paint.color = theme.mark
            canvas.drawRect(squareLeft(lastFrom), squareTop(lastFrom), squareLeft(lastFrom) + cell, squareTop(lastFrom) + cell, paint)
            canvas.drawRect(squareLeft(lastTo), squareTop(lastTo), squareLeft(lastTo) + cell, squareTop(lastTo) + cell, paint)
        }

        if (st.inCheck(st.side)) {
            val ks = st.kingSquare(st.side)
            if (glowSquare != ks || glowCell != cell) {
                val gx = centerX(ks)
                val gy = centerY(ks)
                checkGlow.shader = RadialGradient(
                    gx, gy, cell * 0.72f,
                    intArrayOf(Color.argb(150, 238, 88, 60), Color.argb(0, 238, 88, 60)),
                    null, Shader.TileMode.CLAMP
                )
                glowSquare = ks
                glowCell = cell
            }
            canvas.drawCircle(centerX(ks), centerY(ks), cell * 0.72f, checkGlow)
        }

        if (selected >= 0) {
            val l = squareLeft(selected)
            val t = squareTop(selected)
            rect.set(l, t, l + cell, t + cell)
            paint.color = theme.mark
            canvas.drawRect(rect, paint)
            stroke.style = Paint.Style.STROKE
            stroke.strokeWidth = context.dp(2.4f)
            stroke.color = Palette.accent
            canvas.drawRect(l + context.dp(1.6f), t + context.dp(1.6f), l + cell - context.dp(1.6f), t + cell - context.dp(1.6f), stroke)
        }

        if (selected >= 0) {
            for (m in targetMoves) {
                val to = Mv.to(m)
                val cx = centerX(to)
                val cy = centerY(to)
                val occupied = st.board[to] != EMPTY || Mv.flag(m) == Mv.EN_PASSANT
                if (occupied) {
                    stroke.style = Paint.Style.STROKE
                    stroke.strokeWidth = cell * 0.075f
                    stroke.color = Color.argb(210, 242, 178, 74)
                    canvas.drawCircle(cx, cy, cell * 0.42f, stroke)
                } else {
                    paint.color = Color.argb(150, 30, 40, 34)
                    canvas.drawCircle(cx, cy, cell * 0.13f, paint)
                    paint.color = Color.argb(90, 242, 178, 74)
                    canvas.drawCircle(cx, cy, cell * 0.095f, paint)
                }
            }
        }
    }

    /** The player's own notes: plan (green) or threat (red) squares, and arrows between them. */
    private fun drawMarks(canvas: Canvas) {
        for (sq in 0..63) {
            val mark = markCells[sq]
            if (mark == 0) continue
            paint.color = if (mark == 1) PLAN_FILL else THREAT_FILL
            val l = squareLeft(sq)
            val t = squareTop(sq)
            canvas.drawRect(l, t, l + cell, t + cell, paint)
        }
        if (markArrows.isEmpty()) return

        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = cell * 0.10f
        val head = cell * 0.30f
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
        for (sq in 0..63) {
            val piece = st.board[sq]
            if (piece == EMPTY) continue
            if (animating && sq == animTo) continue
            if (dragging && sq == dragSq) continue
            if (selected == sq && dragging) continue
            PieceArt.draw(canvas, piece, centerX(sq), centerY(sq), cell * 0.96f)
        }
    }

    private fun drawPromotion(canvas: Canvas, st: GameState) {
        paint.color = Color.argb(175, 5, 9, 14)
        canvas.drawRect(ox, oy, ox + span, oy + span, paint)

        val pw = cell * 4.3f
        val ph = cell * 1.2f
        val px = ox + (span - pw) / 2f
        val py = oy + (span - ph) / 2f
        rect.set(px, py, px + pw, py + ph)

        paint.color = Palette.cardHi
        canvas.drawRoundRect(rect, ph * 0.3f, ph * 0.3f, paint)
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = context.dp(1.4f)
        stroke.color = Color.argb(140, 242, 178, 74)
        canvas.drawRoundRect(rect, ph * 0.3f, ph * 0.3f, stroke)

        promoRects.clear()
        val step = pw / 4f
        for (i in 0..3) {
            val left = px + step * i
            promoRects.add(RectF(left, py, left + step, py + ph))
            val m = promoOptions.getOrNull(i) ?: continue
            PieceArt.draw(canvas, Mv.promo(m) or st.side, left + step / 2f, py + ph / 2f, ph * 0.82f, 255, false)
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
                    dragX = event.x
                    dragY = event.y
                    if (!dragging && (abs(event.x - downX) > cell * 0.13f || abs(event.y - downY) > cell * 0.13f)) {
                        dragging = true
                    }
                    if (dragging) invalidate()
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
        val PLAN_FILL = Color.argb(90, 90, 210, 168)
        val THREAT_FILL = Color.argb(90, 238, 107, 77)
        val PLAN_LINE = Color.argb(225, 90, 210, 168)
        val THREAT_LINE = Color.argb(225, 238, 107, 77)
    }
}
