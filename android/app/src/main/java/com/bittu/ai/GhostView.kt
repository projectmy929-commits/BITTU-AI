
package com.bittu.ai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

class GhostView(context: Context) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF5F8FF.toInt()
        style = Paint.Style.FILL
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF26354A.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF172337.toInt()
        style = Paint.Style.FILL
    }

    private var talking = false
    private var eyesClosed = false
    private var blinkVersion = 0

    init {
        contentDescription = "BITTU Ghost Assistant"
        isClickable = true
    }

    fun setTalking(isTalking: Boolean) {
        if (talking != isTalking) {
            talking = isTalking
            invalidate()
        }
    }

    fun blinkOnce() {
        val thisBlink = ++blinkVersion
        eyesClosed = true
        invalidate()

        postDelayed({
            if (thisBlink == blinkVersion) {
                eyesClosed = false
                invalidate()
            }
        }, 180L)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val saveCount = canvas.save()
        val side = minOf(width, height).toFloat()

        if (side <= 0f) {
            canvas.restoreToCount(saveCount)
            return
        }

        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(side / 100f, side / 100f)

        val body = Path().apply {
            moveTo(18f, 82f)
            lineTo(18f, 43f)
            cubicTo(18f, 22f, 32f, 9f, 50f, 9f)
            cubicTo(68f, 9f, 82f, 22f, 82f, 43f)
            lineTo(82f, 82f)
            cubicTo(74f, 76f, 68f, 76f, 60f, 82f)
            cubicTo(53f, 88f, 47f, 88f, 40f, 82f)
            cubicTo(32f, 76f, 26f, 76f, 18f, 82f)
            close()
        }

        canvas.drawPath(body, fillPaint)
        canvas.drawPath(body, outlinePaint)

        if (eyesClosed) {
            val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF172337.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                strokeCap = Paint.Cap.ROUND
            }

            canvas.drawLine(34f, 43f, 43f, 43f, eyePaint)
            canvas.drawLine(57f, 43f, 66f, 43f, eyePaint)
        } else {
            canvas.drawOval(RectF(34f, 36f, 43f, 49f), facePaint)
            canvas.drawOval(RectF(57f, 36f, 66f, 49f), facePaint)
        }

        if (talking) {
            canvas.drawOval(
                RectF(45f, 55f, 55f, 67f),
                facePaint
            )
        } else {
            val smilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF172337.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                strokeCap = Paint.Cap.ROUND
            }

            val smile = Path().apply {
                moveTo(43f, 58f)
                cubicTo(47f, 64f, 53f, 64f, 57f, 58f)
            }

            canvas.drawPath(smile, smilePaint)
        }

        canvas.restoreToCount(saveCount)
    }
}
