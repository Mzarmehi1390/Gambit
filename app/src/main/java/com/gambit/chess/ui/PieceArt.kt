package com.gambit.chess.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.gambit.chess.game.BISHOP
import com.gambit.chess.game.EMPTY
import com.gambit.chess.game.KING
import com.gambit.chess.game.KNIGHT
import com.gambit.chess.game.PAWN
import com.gambit.chess.game.QUEEN
import com.gambit.chess.game.ROOK
import com.gambit.chess.game.WHITE
import com.gambit.chess.game.colorOf
import com.gambit.chess.game.typeOf

object PieceArt {

    private val mainCache = HashMap<Int, Path>()
    private val detailCache = HashMap<Int, Path>()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.4f
        strokeJoin = Paint.Join.ROUND
    }
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f
        strokeCap = Paint.Cap.ROUND
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val whiteShader = LinearGradient(
        0f, 4f, 0f, 92f,
        Color.parseColor("#FFFDF6"), Color.parseColor("#D9C7A4"), Shader.TileMode.CLAMP
    )
    private val darkShader = LinearGradient(
        0f, 4f, 0f, 92f,
        Color.parseColor("#3D4E61"), Color.parseColor("#111923"), Shader.TileMode.CLAMP
    )

    fun mainPath(type: Int): Path {
        val cached = mainCache[type]
        if (cached != null) return cached
        val p = build(type)
        mainCache[type] = p
        return p
    }

    fun detailPath(type: Int): Path {
        val cached = detailCache[type]
        if (cached != null) return cached
        val p = buildDetail(type)
        detailCache[type] = p
        return p
    }

    fun draw(c: Canvas, piece: Int, cx: Float, cy: Float, size: Float, alpha: Int = 255, withShadow: Boolean = true) {
        if (piece == EMPTY) return
        val white = colorOf(piece) == WHITE
        val type = typeOf(piece)
        val path = mainPath(type)

        c.save()
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(size / 100f, size / 100f)

        if (withShadow) {
            c.save()
            c.translate(0f, 2.6f)
            shadowPaint.color = Color.argb((alpha * 0.30f).toInt(), 0, 0, 0)
            c.drawPath(path, shadowPaint)
            c.restore()
        }

        fillPaint.shader = if (white) whiteShader else darkShader
        fillPaint.alpha = alpha
        c.drawPath(path, fillPaint)

        outlinePaint.color = if (white) Color.parseColor("#2B2118") else Color.parseColor("#05080D")
        outlinePaint.alpha = alpha
        c.drawPath(path, outlinePaint)

        detailPaint.color = if (white) Color.parseColor("#7A6446") else Color.parseColor("#7E93A6")
        detailPaint.alpha = (alpha * 0.55f).toInt()
        c.drawPath(detailPath(type), detailPaint)

        if (type == KNIGHT) {
            eyePaint.color = if (white) Color.parseColor("#2B2118") else Color.parseColor("#A9BCCC")
            eyePaint.alpha = alpha
            c.drawCircle(45.5f, 35.5f, 2.7f, eyePaint)
        }

        c.restore()
    }

    private fun base(p: Path, l: Float, r: Float) {
        p.addRoundRect(RectF(l, 80f, r, 92f), 5f, 5f, Path.Direction.CW)
    }

    private fun build(type: Int): Path {
        val p = Path()
        when (type) {
            PAWN -> {
                base(p, 26f, 74f)
                p.addRoundRect(RectF(34f, 40f, 66f, 50f), 5f, 5f, Path.Direction.CW)
                p.moveTo(39f, 46f)
                p.quadTo(32f, 60f, 33f, 80f)
                p.lineTo(67f, 80f)
                p.quadTo(68f, 60f, 61f, 46f)
                p.close()
                p.addOval(RectF(38f, 15f, 62f, 39f), Path.Direction.CW)
            }
            KNIGHT -> {
                base(p, 22f, 78f)
                p.moveTo(38f, 80f)
                p.lineTo(35f, 64f)
                p.quadTo(32f, 54f, 38f, 47f)
                p.lineTo(28f, 43f)
                p.quadTo(23f, 36f, 33f, 31f)
                p.lineTo(44f, 27f)
                p.lineTo(47f, 13f)
                p.lineTo(57f, 25f)
                p.quadTo(66f, 33f, 65f, 50f)
                p.quadTo(64f, 66f, 69f, 80f)
                p.close()
            }
            BISHOP -> {
                base(p, 25f, 75f)
                p.addRoundRect(RectF(34f, 40f, 66f, 51f), 6f, 6f, Path.Direction.CW)
                p.moveTo(41f, 46f)
                p.quadTo(34f, 62f, 36f, 80f)
                p.lineTo(64f, 80f)
                p.quadTo(66f, 62f, 59f, 46f)
                p.close()
                p.moveTo(50f, 12f)
                p.quadTo(66f, 26f, 62f, 40f)
                p.quadTo(56f, 46f, 50f, 46f)
                p.quadTo(44f, 46f, 38f, 40f)
                p.quadTo(34f, 26f, 50f, 12f)
                p.close()
                p.addOval(RectF(45f, 4f, 55f, 14f), Path.Direction.CW)
            }
            ROOK -> {
                base(p, 24f, 76f)
                p.moveTo(32f, 40f)
                p.lineTo(68f, 40f)
                p.lineTo(64f, 54f)
                p.lineTo(64f, 80f)
                p.lineTo(36f, 80f)
                p.lineTo(36f, 54f)
                p.close()
                p.moveTo(26f, 22f)
                p.lineTo(36f, 22f)
                p.lineTo(36f, 30f)
                p.lineTo(44f, 30f)
                p.lineTo(44f, 22f)
                p.lineTo(56f, 22f)
                p.lineTo(56f, 30f)
                p.lineTo(64f, 30f)
                p.lineTo(64f, 22f)
                p.lineTo(74f, 22f)
                p.lineTo(74f, 40f)
                p.lineTo(26f, 40f)
                p.close()
            }
            QUEEN -> {
                base(p, 23f, 77f)
                p.addRoundRect(RectF(32f, 40f, 68f, 51f), 6f, 6f, Path.Direction.CW)
                p.moveTo(39f, 46f)
                p.quadTo(33f, 62f, 35f, 80f)
                p.lineTo(65f, 80f)
                p.quadTo(67f, 62f, 61f, 46f)
                p.close()
                p.moveTo(34f, 42f)
                p.lineTo(26f, 20f)
                p.lineTo(36f, 33f)
                p.lineTo(42f, 13f)
                p.lineTo(47f, 33f)
                p.lineTo(50f, 9f)
                p.lineTo(53f, 33f)
                p.lineTo(58f, 13f)
                p.lineTo(64f, 33f)
                p.lineTo(74f, 20f)
                p.lineTo(66f, 42f)
                p.close()
                p.addOval(RectF(22f, 16f, 30f, 24f), Path.Direction.CW)
                p.addOval(RectF(38f, 9f, 46f, 17f), Path.Direction.CW)
                p.addOval(RectF(46f, 5f, 54f, 13f), Path.Direction.CW)
                p.addOval(RectF(54f, 9f, 62f, 17f), Path.Direction.CW)
                p.addOval(RectF(70f, 16f, 78f, 24f), Path.Direction.CW)
            }
            KING -> {
                base(p, 23f, 77f)
                p.addRoundRect(RectF(32f, 40f, 68f, 51f), 6f, 6f, Path.Direction.CW)
                p.moveTo(39f, 46f)
                p.quadTo(33f, 62f, 35f, 80f)
                p.lineTo(65f, 80f)
                p.quadTo(67f, 62f, 61f, 46f)
                p.close()
                p.moveTo(34f, 42f)
                p.lineTo(34f, 24f)
                p.quadTo(50f, 17f, 66f, 24f)
                p.lineTo(66f, 42f)
                p.close()
                p.addRoundRect(RectF(46.4f, 2f, 53.6f, 20f), 2.4f, 2.4f, Path.Direction.CW)
                p.addRoundRect(RectF(41f, 6.4f, 59f, 13.2f), 2.4f, 2.4f, Path.Direction.CW)
            }
        }
        return p
    }

    private fun buildDetail(type: Int): Path {
        val p = Path()
        when (type) {
            PAWN -> {
                p.moveTo(38f, 52f)
                p.quadTo(50f, 57f, 62f, 52f)
            }
            KNIGHT -> {
                p.moveTo(57f, 25f)
                p.lineTo(62f, 58f)
            }
            BISHOP -> {
                p.moveTo(50f, 22f)
                p.lineTo(50f, 34f)
            }
            ROOK -> {
                p.moveTo(36f, 56f)
                p.lineTo(64f, 56f)
                p.moveTo(36f, 72f)
                p.lineTo(64f, 72f)
            }
            QUEEN -> {
                p.moveTo(38f, 44f)
                p.lineTo(62f, 44f)
            }
            KING -> {
                p.moveTo(38f, 44f)
                p.lineTo(62f, 44f)
            }
        }
        return p
    }
}
