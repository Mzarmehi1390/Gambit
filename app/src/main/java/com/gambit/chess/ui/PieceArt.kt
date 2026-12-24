package com.gambit.chess.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.gambit.chess.R
import com.gambit.chess.game.BLACK
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.colorOf
import com.gambit.chess.game.typeOf

/**
 * Renders the Staunton piece set (Cburnett, CC BY-SA 3.0) shipped as vector drawables.
 *
 * Each piece is rasterised once into a high resolution square bitmap:
 * the vector is tinted to its material with extra light/dark contrast, lifted with rich
 * upper-left light and a lower-right shade, and wrapped in a bold outline so it reads on
 * every square. Afterwards the bitmap is only scaled, so a board redraw never re-rasterises
 * vector paths. A soft elliptical drop shadow is drawn underneath when asked for, on the
 * board and while a piece is dragged.
 *
 * All twelve pieces are built on one background thread as soon as the app starts, so the
 * first move only ever scales finished bitmaps instead of rasterising vectors on the frame.
 */
object PieceArt {

    private const val CANON = 384
    private const val INSET = 2

    private var resources: Resources? = null
    private val lock = Any()
    private val buildLock = Any()
    private var generation = 0
    private var preparing = false
    private var pendingAgain = false

    private val whiteIds = intArrayOf(
        0,
        R.drawable.piece_wp,
        R.drawable.piece_wn,
        R.drawable.piece_wb,
        R.drawable.piece_wr,
        R.drawable.piece_wq,
        R.drawable.piece_wk
    )

    private val blackIds = intArrayOf(
        0,
        R.drawable.piece_bp,
        R.drawable.piece_bn,
        R.drawable.piece_bb,
        R.drawable.piece_br,
        R.drawable.piece_bq,
        R.drawable.piece_bk
    )

    private val bitmaps = HashMap<Int, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private val shadowDst = RectF()
    private var shadowBitmap: Bitmap? = null

    /** The current piece rendering: [PieceStyles.CLASSIC] or [PieceStyles.SOFT]. */
    var style: Int = PieceStyles.CLASSIC
        set(value) {
            if (field == value) return
            field = value
            dropAndPrepare()
        }

    /** The finish the pieces are made of; it tints the drawing of both sides. */
    var material: Material = Material.WOOD
        set(value) {
            if (field == value) return
            field = value
            dropAndPrepare()
        }

    fun attach(context: Context) {
        val res = context.applicationContext.resources
        synchronized(lock) {
            if (resources == null) resources = res
        }
        schedulePrepare()
    }

    private fun dropAndPrepare() {
        synchronized(lock) {
            generation++
            bitmaps.clear()
        }
        schedulePrepare()
    }

    /**
     * Builds every piece off the main thread. A new style or material bumps the generation
     * while a pass is running and the loop simply starts the next pass with the new look.
     */
    private fun schedulePrepare() {
        synchronized(lock) {
            if (resources == null) return
            if (preparing) {
                pendingAgain = true
                return
            }
            preparing = true
            pendingAgain = false
        }
        Thread({ prepareLoop() }, "gambit-pieces").apply { isDaemon = true }.start()
    }

    private fun prepareLoop() {
        try {
            while (true) {
                var res: Resources? = null
                var gen = 0
                var styleSnap = 0
                var matSnap = Material.WOOD
                synchronized(lock) {
                    res = resources
                    gen = generation
                    styleSnap = style
                    matSnap = material
                    pendingAgain = false
                }
                val r = res
                if (r != null) {
                    for (type in 1..6) {
                        buildInto(type, r, gen, styleSnap, matSnap)
                        buildInto(BLACK or type, r, gen, styleSnap, matSnap)
                    }
                }
                synchronized(lock) {
                    if (generation == gen && !pendingAgain) {
                        preparing = false
                        return
                    }
                }
            }
        } catch (t: Throwable) {
            synchronized(lock) { preparing = false }
        }
    }

    private fun buildInto(piece: Int, res: Resources, gen: Int, styleSnap: Int, matSnap: Material) {
        synchronized(lock) { if (bitmaps.containsKey(piece)) return }
        val bmp = buildBitmap(piece, res, styleSnap, matSnap) ?: return
        synchronized(lock) {
            if (generation == gen && !bitmaps.containsKey(piece)) {
                bitmaps[piece] = bmp
            } else {
                bmp.recycle()
            }
        }
    }

    fun draw(
        canvas: Canvas,
        piece: Int,
        cx: Float,
        cy: Float,
        size: Float,
        alpha: Int = 255,
        withShadow: Boolean = true
    ) {
        if (piece == EMPTY || size <= 0f) return
        if (withShadow) {
            drawShadow(canvas, cx, cy + size * 0.40f, size * 0.64f, size * 0.16f, 108)
        }
        val bitmap = bitmapFor(piece) ?: return
        val half = size / 2f
        dst.set(cx - half, cy - half, cx + half, cy + half)
        paint.alpha = alpha
        canvas.drawBitmap(bitmap, null, dst, paint)
    }

    /**
     * A soft elliptical drop shadow under a piece. The bitmap behind it is a radial
     * falloff, so nothing here needs a blur filter and it stays cheap on every device.
     */
    fun drawShadow(canvas: Canvas, cx: Float, cy: Float, width: Float, height: Float, alpha: Int) {
        if (width <= 0f || height <= 0f || alpha <= 0) return
        val shadow = shadowBitmap() ?: return
        shadowDst.set(cx - width / 2f, cy - height / 2f, cx + width / 2f, cy + height / 2f)
        shadowPaint.alpha = alpha.coerceIn(0, 255)
        canvas.drawBitmap(shadow, null, shadowDst, shadowPaint)
    }

    fun preload(types: IntArray) {
        for (p in types) bitmapFor(p)
    }

    private fun shadowBitmap(): Bitmap? {
        shadowBitmap?.let { return it }
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            size / 2f, size / 2f, size / 2f,
            intArrayOf(Color.argb(255, 0, 0, 0), Color.argb(168, 0, 0, 0), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(size / 2f, size / 2f, size / 2f, p)
        shadowBitmap = bmp
        return bmp
    }

    /**
     * The colour filter for one piece: the soft style lifts the blacks, the material
     * tints each side towards its own colour. Composed into one matrix, applied once when
     * the piece is rasterised.
     */
    private fun filterFor(piece: Int, styleSnap: Int, matSnap: Material): ColorFilter {
        val soft = styleSnap == PieceStyles.SOFT
        val light = colorOf(piece) == WHITE

        val gain: FloatArray
        val bias: FloatArray
        if (light) {
            val base = matSnap.lightChannels()
            gain = floatArrayOf(
                base[0] + (1f - base[0]) * 0.22f,
                base[1] + (1f - base[1]) * 0.22f,
                base[2] + (1f - base[2]) * 0.22f
            )
            bias = floatArrayOf(0f, 0f, 0f)
        } else {
            gain = floatArrayOf(0.66f, 0.66f, 0.66f)
            val dark = matSnap.darkChannels()
            bias = floatArrayOf(dark[0] * 0.62f, dark[1] * 0.62f, dark[2] * 0.62f)
        }

        val s = if (soft) 0.7725f else 1f
        val lift = if (soft) 58f else 0f
        return ColorMatrixColorFilter(
            floatArrayOf(
                s * gain[0], 0f, 0f, 0f, lift * gain[0] + bias[0],
                0f, s * gain[1], 0f, 0f, lift * gain[1] + bias[1],
                0f, 0f, s * gain[2], 0f, lift * gain[2] + bias[2],
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun bitmapFor(piece: Int): Bitmap? {
        while (true) {
            var res: Resources? = null
            var gen = 0
            var styleSnap = 0
            var matSnap = Material.WOOD
            synchronized(lock) {
                bitmaps[piece]?.let { return it }
                val r = resources ?: return null
                res = r
                gen = generation
                styleSnap = style
                matSnap = material
            }
            val r = res ?: return null
            val bmp = buildBitmap(piece, r, styleSnap, matSnap) ?: return null
            synchronized(lock) {
                val existing = bitmaps[piece]
                if (existing != null) {
                    bmp.recycle()
                    return existing
                }
                if (generation == gen) {
                    bitmaps[piece] = bmp
                    return bmp
                }
            }
            bmp.recycle()
        }
    }

    private fun buildBitmap(piece: Int, res: Resources, styleSnap: Int, matSnap: Material): Bitmap? =
        synchronized(buildLock) { buildBitmapLocked(piece, res, styleSnap, matSnap) }

    private fun buildBitmapLocked(piece: Int, res: Resources, styleSnap: Int, matSnap: Material): Bitmap? {
        val type = typeOf(piece)
        if (type < 1 || type > 6) return null
        val id = if (colorOf(piece) == WHITE) whiteIds[type] else blackIds[type]
        val drawable = try {
            res.getDrawable(id, null)
        } catch (t: Throwable) {
            null
        } ?: return null

        val raw = Bitmap.createBitmap(CANON, CANON, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(raw)
        drawable.setBounds(INSET, INSET, CANON - INSET, CANON - INSET)
        drawable.draw(canvas)

        val light = colorOf(piece) == WHITE
        val shade = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // The material and the soft style tint the piece.
        val tinted = Bitmap.createBitmap(CANON, CANON, Bitmap.Config.ARGB_8888)
        shade.colorFilter = filterFor(piece, styleSnap, matSnap)
        Canvas(tinted).drawBitmap(raw, 0f, 0f, shade)
        shade.colorFilter = null

        // Soft gradient shading: warm light from the upper left, shade down to the right.
        val sh = Canvas(tinted)
        shade.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        shade.shader = LinearGradient(
            0f, 0f, CANON.toFloat(), CANON.toFloat(),
            intArrayOf(
                Color.argb(if (light) 74 else 98, 255, 250, 238),
                Color.argb(0, 255, 255, 255),
                Color.argb(if (light) 116 else 104, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        sh.drawRect(0f, 0f, CANON.toFloat(), CANON.toFloat(), shade)
        shade.shader = RadialGradient(
            CANON * 0.32f, CANON * 0.26f, CANON * 0.46f,
            intArrayOf(Color.argb(if (light) 58 else 90, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        sh.drawRect(0f, 0f, CANON.toFloat(), CANON.toFloat(), shade)
        shade.shader = null
        shade.xfermode = null

        // A refined outline around the silhouette: natural wood pieces get a quiet warm
        // line, while the other finishes keep the stronger contrast line.
        val wood = matSnap == Material.WOOD
        val outlineColor = when {
            light && wood -> Color.argb(205, 48, 34, 22)
            light -> Color.argb(240, 14, 11, 8)
            wood -> Color.argb(175, 224, 202, 166)
            else -> Color.argb(225, 252, 246, 232)
        }
        val outline = Bitmap.createBitmap(CANON, CANON, Bitmap.Config.ARGB_8888)
        val oc = Canvas(outline)
        oc.drawBitmap(raw, 0f, 0f, null)
        val tint = Paint()
        tint.color = outlineColor
        tint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        oc.drawRect(0f, 0f, CANON.toFloat(), CANON.toFloat(), tint)
        raw.recycle()

        val finalBitmap = Bitmap.createBitmap(CANON, CANON, Bitmap.Config.ARGB_8888)
        val fc = Canvas(finalBitmap)
        val line = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val off = CANON / if (wood) 88f else 72f
        for (i in 0 until 16) {
            val a = Math.PI * 2.0 * i / 16.0
            fc.drawBitmap(
                outline,
                (Math.cos(a) * off).toFloat(),
                (Math.sin(a) * off).toFloat(),
                line
            )
        }
        // A touch more weight under the base, like a real ink line.
        fc.drawBitmap(outline, 0f, off * 0.7f, line)
        fc.drawBitmap(outline, 0f, off * 1.15f, line)
        fc.drawBitmap(tinted, 0f, 0f, line)
        outline.recycle()
        tinted.recycle()

        return finalBitmap
    }
}
