package com.example.gamerunner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class VirtualGamepadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 100, 181, 246)
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 34f
        textAlign = Paint.Align.CENTER
    }

    private var stickX = 0f
    private var stickY = 0f
    private var stickCenterX = 200f
    private var stickCenterY = 0f

    var onButtonPressed: ((String) -> Unit)? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        stickCenterX = 200f
        stickCenterY = h - 200f
        stickX = stickCenterX
        stickY = stickCenterY
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Analog kiri
        canvas.drawCircle(stickCenterX, stickCenterY, 120f, ringPaint)
        canvas.drawCircle(stickX, stickY, 52f, btnPaint)

        // Tombol aksi kanan (A dan B)
        val btnAX = width - 170f
        val btnAY = height - 180f
        val btnBX = width - 310f
        val btnBY = height - 130f

        canvas.drawCircle(btnAX, btnAY, 58f, btnPaint)
        canvas.drawText("A", btnAX, btnAY + 12f, textPaint)

        canvas.drawCircle(btnBX, btnBY, 58f, btnPaint)
        canvas.drawText("B", btnBX, btnBY + 12f, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (event.x < width / 2f) {
                    val dx = event.x - stickCenterX
                    val dy = event.y - stickCenterY
                    val dist = kotlin.math.hypot(dx, dy)
                    val maxR = 90f
                    if (dist > maxR) {
                        stickX = stickCenterX + (dx / dist) * maxR
                        stickY = stickCenterY + (dy / dist) * maxR
                    } else {
                        stickX = event.x
                        stickY = event.y
                    }
                    invalidate()
                } else if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val btnAX = width - 170f
                    val btnAY = height - 180f
                    if (kotlin.math.hypot(event.x - btnAX, event.y - btnAY) <= 65f) {
                        onButtonPressed?.invoke("A")
                    } else {
                        onButtonPressed?.invoke("B")
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                stickX = stickCenterX
                stickY = stickCenterY
                invalidate()
            }
        }
        return true
    }
}
