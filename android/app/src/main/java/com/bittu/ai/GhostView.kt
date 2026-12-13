package com.bittu.ai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color
import android.view.View
import android.animation.ValueAnimator
import android.view.animation.AccelerateDecelerateInterpolator

class GhostView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var blink = false
    private var talking = false
    private var mouthScale = 1f

    private val blinkAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 180
        addUpdateListener {
            blink = it.animatedValue as Float > 0.5f
            invalidate()
        }
    }

    private val talkAnimator = ValueAnimator.ofFloat(0.5f, 1.5f).apply {
        duration = 260
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            mouthScale = it.animatedValue as Float
            invalidate()
        }
    }

    fun setTalking(value: Boolean) {
        talking = value
        if (value) talkAnimator.start() else talkAnimator.cancel()
        invalidate()
    }

    fun blinkOnce() {
        if (!blinkAnimator.isRunning) blinkAnimator.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        // Ghost body
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL

        val body = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            cubicTo(w * 0.15f, h * 0.08f, w * 0.08f, h * 0.38f, w * 0.12f, h * 0.68f)
            lineTo(w * 0.12f, h * 0.86f)
            lineTo(w * 0.30f, h * 0.76f)
            lineTo(w * 0.42f, h * 0.88f)
            lineTo(w * 0.55f, h * 0.76f)
            lineTo(w * 0.72f, h * 0.88f)
            lineTo(w * 0.88f, h * 0.72f)
            cubicTo(w * 0.95f, h * 0.35f, w * 0.82f, h * 0.08f, w * 0.5f, h * 0.08f)
            close()
        }
        canvas.drawPath(body, paint)

        // Eyes
        paint.color = Color.rgb(20, 20, 30)
        val eyeY = h * 0.43f
        val eyeRadius = w * 0.055f

        if (blink) {
            paint.strokeWidth = 5f
            paint.style = Paint.Style.STROKE
            canvas.drawLine(w * 0.32f, eyeY, w * 0.43f, eyeY, paint)
            canvas.drawLine(w * 0.57f, eyeY, w * 0.68f, eyeY, paint)
            paint.style = Paint.Style.FILL
        } else {
            canvas.drawCircle(w * 0.37f, eyeY, eyeRadius, paint)
            canvas.drawCircle(w * 0.63f, eyeY, eyeRadius, paint)
        }

        // Mouth
        paint.color = Color.rgb(30, 30, 40)
        if (talking) {
            canvas.drawOval(
                w * 0.44f, h * 0.54f,
                w * 0.56f, h * (0.54f + 0.10f * mouthScale),
                paint
            )
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            canvas.drawArc(
                w * 0.43f, h * 0.51f,
                w * 0.57f, h * 0.64f,
                15f, 150f, false, paint
            )
            paint.style = Paint.Style.FILL
        }
    }

    override fun onDetachedFromWindow() {
        blinkAnimator.cancel()
        talkAnimator.cancel()
        super.onDetachedFromWindow()
    }
}
