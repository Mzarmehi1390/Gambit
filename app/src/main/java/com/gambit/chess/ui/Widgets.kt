package com.gambit.chess.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.TYPE_VALUES
import kotlin.math.min

class BackdropView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        paint.shader = LinearGradient(
            0f, 0f, width * 0.4f, height.toFloat(),
            Palette.bg2, Palette.bg, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        glow.shader = RadialGradient(
            width * 0.82f, height * 0.06f, width * 0.75f,
            intArrayOf(Color.argb(38, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)

        glow.shader = RadialGradient(
            width * 0.05f, height * 0.92f, width * 0.8f,
            intArrayOf(Color.argb(30, 90, 210, 168), Color.argb(0, 90, 210, 168)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)
    }
}

class AvatarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var initial: String = "?"
        set(value) {
            field = value
            invalidate()
        }
    var ringColor: Int = Palette.accent
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            Color.parseColor("#243244"), Color.parseColor("#131B26"), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = context.dp(1.6f)
        paint.color = ringColor
        canvas.drawCircle(cx, cy, r - paint.strokeWidth / 2f, paint)

        textPaint.textSize = r * 0.82f
        textPaint.color = Palette.text
        val y = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initial, cx, y, textPaint)
    }
}

class CapturedRow @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var pieces: List<Int> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var advantage: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    override fun onDraw(canvas: Canvas) {
        if (pieces.isEmpty() && advantage == 0) return
        val h = height.toFloat()
        val size = h * 1.15f
        val cy = h * 0.55f
        var x = 0f
        for (p in pieces) {
            PieceArt.draw(canvas, p, x + size / 2f, cy, size, 255, false)
            x += size * 0.46f
        }
        if (advantage > 0) {
            textPaint.textSize = h * 0.52f
            textPaint.color = Palette.mint
            val y = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText("+$advantage", x + context.dp(4f), y, textPaint)
        }
    }
}

class IconButton(
    context: Context,
    private val kind: Int,
    private val tint: Int = Palette.text,
    private val filled: Boolean = false
) : View(context) {

    companion object {
        const val NEW = 0
        const val UNDO = 1
        const val HINT = 2
        const val FLIP = 3
        const val FLAG = 4
    }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tint
    }
    private val iconStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tint
    }
    private val path = Path()
    private val stroked = kind == UNDO || kind == HINT

    init {
        isClickable = true
        isFocusable = true
        buildPath()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        invalidate()
    }

    private fun buildPath() {
        when (kind) {
            NEW -> {
                path.addRoundRect(RectF(10.4f, 3.8f, 13.6f, 20.2f), 1.6f, 1.6f, Path.Direction.CW)
                path.addRoundRect(RectF(3.8f, 10.4f, 20.2f, 13.6f), 1.6f, 1.6f, Path.Direction.CW)
            }
            UNDO -> {
                path.addArc(RectF(4.5f, 4.5f, 19.5f, 19.5f), 130f, 265f)
                path.moveTo(6.9f, 2.6f)
                path.lineTo(3.2f, 8.2f)
                path.lineTo(10.4f, 8.2f)
                path.close()
            }
            HINT -> {
                path.addCircle(12f, 9.4f, 5.4f, Path.Direction.CW)
                path.moveTo(9.7f, 14.2f)
                path.lineTo(9.7f, 17.4f)
                path.moveTo(14.3f, 14.2f)
                path.lineTo(14.3f, 17.4f)
                path.moveTo(9.9f, 20.2f)
                path.lineTo(14.1f, 20.2f)
            }
            FLIP -> {
                path.moveTo(12f, 3.4f)
                path.lineTo(16.6f, 10.4f)
                path.lineTo(7.4f, 10.4f)
                path.close()
                path.moveTo(12f, 20.6f)
                path.lineTo(7.4f, 13.6f)
                path.lineTo(16.6f, 13.6f)
                path.close()
            }
            FLAG -> {
                path.addRoundRect(RectF(6.2f, 3f, 8.1f, 21f), 1f, 1f, Path.Direction.CW)
                path.moveTo(8.1f, 4.2f)
                path.lineTo(18.6f, 7.8f)
                path.lineTo(8.1f, 11.4f)
                path.close()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        val a = if (isEnabled) 1f else 0.32f

        bg.style = Paint.Style.FILL
        if (filled) {
            bg.color = Palette.accent
            bg.alpha = if (isPressed) 215 else 255
            canvas.drawCircle(cx, cy, r, bg)
            iconFill.color = tint
            iconStroke.color = tint
        } else {
            bg.color = if (isPressed) Palette.cardHi else Palette.card
            bg.alpha = 255
            canvas.drawCircle(cx, cy, r, bg)
            bg.style = Paint.Style.STROKE
            bg.strokeWidth = context.dp(1f)
            bg.color = if (isPressed) Palette.accent else Palette.line
            canvas.drawCircle(cx, cy, r - bg.strokeWidth / 2f, bg)
            iconFill.color = tint
            iconStroke.color = tint
        }

        iconFill.alpha = (255 * a).toInt()
        iconStroke.alpha = (255 * a).toInt()

        val box = r * 1.06f
        canvas.save()
        canvas.translate(cx - box / 2f, cy - box / 2f)
        canvas.scale(box / 24f, box / 24f)
        if (stroked) canvas.drawPath(path, iconStroke) else canvas.drawPath(path, iconFill)
        canvas.restore()
    }
}

fun materialAdvantageFrom(pieces: List<Int>): Int {
    var s = 0
    for (p in pieces) if (p != EMPTY) s += TYPE_VALUES[p and 7]
    return s
}
