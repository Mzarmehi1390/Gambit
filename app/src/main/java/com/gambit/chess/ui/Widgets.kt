package com.gambit.chess.ui

import android.animation.ValueAnimator
import android.content.Context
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
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import com.gambit.chess.R
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.TYPE_VALUES
import kotlin.math.abs
import kotlin.math.min

class BackdropView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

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

    /** The slow parallax: the two glows drift against each other behind the content. */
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
                // A drift this slow does not need a redraw every frame: about a dozen a
                // second stays smooth and leaves the frame budget to the content.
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
        if (width == 0 || height == 0) return
        paint.shader = LinearGradient(
            0f, 0f, width * 0.4f, height.toFloat(),
            Palette.bg2, Palette.bg, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        // The glows sway in opposite directions: a quiet parallax behind the content.
        val t = drift * 2f - 1f
        val sway = t * width * 0.04f
        val lift = t * height * 0.02f

        glow.shader = RadialGradient(
            width * 0.82f - sway, height * 0.06f + lift, width * 0.75f,
            intArrayOf(Color.argb(38, 242, 178, 74), Color.argb(0, 242, 178, 74)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)

        glow.shader = RadialGradient(
            width * 0.05f + sway, height * 0.92f - lift, width * 0.8f,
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
        val size = h * 1.28f
        val cy = h * 0.54f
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
    iconRes: Int,
    tint: Int = Palette.text,
    filled: Boolean = false
) : View(context) {

    private var tintValue = tint
    private var filledValue = filled
    private var iconResValue = iconRes

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private var icon: Drawable? = load(iconRes, tint)
    private val bounds = Rect()

    private fun load(res: Int, color: Int): Drawable? =
        context.getDrawable(res)?.mutate()?.also { it.setTint(color) }

    /** Re-tints the icon in place: the 2D/3D switch uses it to show which view is live. */
    fun setTint(color: Int) {
        if (tintValue == color) return
        tintValue = color
        icon?.setTint(color)
        invalidate()
    }

    /** Swaps the icon in place: the pause button shows Resume while the game is paused. */
    fun setIcon(res: Int) {
        if (iconResValue == res) return
        iconResValue = res
        icon = load(res, tintValue)
        invalidate()
    }

    /** Switches between the quiet circle and the filled accent one. */
    fun setFilled(value: Boolean) {
        if (filledValue == value) return
        filledValue = value
        invalidate()
    }

    init {
        isClickable = true
        isFocusable = true
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (isEnabled) Motion.dip(this)
            MotionEvent.ACTION_UP -> {
                if (isEnabled) {
                    Motion.release(this)
                    Motion.tap(this)
                } else {
                    Motion.release(this)
                }
            }
            MotionEvent.ACTION_CANCEL -> Motion.release(this)
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        val a = if (isEnabled) 1f else 0.32f

        bg.style = Paint.Style.FILL
        if (filledValue) {
            bg.color = Palette.accent
            bg.alpha = if (isPressed) 215 else 255
            canvas.drawCircle(cx, cy, r, bg)
        } else {
            bg.color = if (isPressed) Palette.cardHi else Palette.card
            bg.alpha = 255
            canvas.drawCircle(cx, cy, r, bg)
            bg.style = Paint.Style.STROKE
            bg.strokeWidth = context.dp(1f)
            bg.color = if (isPressed) Palette.accent else Palette.line
            canvas.drawCircle(cx, cy, r - bg.strokeWidth / 2f, bg)
        }

        val d = icon ?: return
        val box = (r * 1.12f).toInt()
        bounds.set(
            (cx - box / 2f).toInt(),
            (cy - box / 2f).toInt(),
            (cx + box / 2f).toInt(),
            (cy + box / 2f).toInt()
        )
        d.setBounds(bounds)
        d.alpha = (255 * a).toInt()
        d.draw(canvas)
    }
}

fun materialAdvantageFrom(pieces: List<Int>): Int {
    var s = 0
    for (p in pieces) if (p != EMPTY) s += TYPE_VALUES[p and 7]
    return s
}

/** The evaluation bar of the game review: white on the left, black on the right. */
class EvalBarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var percent: Int = 50
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var caption: String = "0.0"
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val rect = RectF()
    private val clip = android.graphics.Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        clip.reset()
        clip.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)

        paint.color = Palette.cardHi
        canvas.drawRoundRect(rect, r, r, paint)

        val split = w * percent / 100f
        canvas.save()
        canvas.clipPath(clip)
        paint.color = Palette.text
        canvas.drawRect(0f, 0f, split, h, paint)
        canvas.restore()

        textPaint.textSize = h * 0.50f
        textPaint.color = if (percent > 46) Palette.bg else Palette.text
        val y = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(caption, w / 2f, y, textPaint)
    }
}
