package com.example.gamerunner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class VirtualGamepadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(130, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 100, 181, 246)
        style = Paint.Style.FILL
    }

    private val editHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 255, 193, 7)
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val actionBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 30, 34, 43)
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }

    private var stickCenterX = 200f
    private var stickCenterY = 400f
    private var stickX = 200f
    private var stickY = 400f

    private var btnAX = 800f
    private var btnAY = 400f
    private var btnBX = 660f
    private var btnBY = 450f

    private var closeX = 900f
    private var closeY = 80f
    private var editX = 770f
    private var editY = 80f

    private var initialized = false
    private var isEditMode = false
    private var stickPointerId = -1
    private var draggingTarget: String? = null

    var onButtonPressed: ((String) -> Unit)? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!initialized && w > 0 && h > 0) {
            stickCenterX = 210f
            stickCenterY = h - 200f
            stickX = stickCenterX
            stickY = stickCenterY

            btnAX = w - 160f
            btnAY = h - 190f
            btnBX = w - 310f
            btnBY = h - 130f
            initialized = true
        }
        closeX = w - 80f
        closeY = 80f
        editX = w - 200f
        editY = 80f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Analog kiri
        canvas.drawCircle(stickCenterX, stickCenterY, 120f, if (isEditMode) editHighlightPaint else ringPaint)
        canvas.drawCircle(stickX, stickY, 52f, btnPaint)

        // Tombol A & B
        canvas.drawCircle(btnAX, btnAY, 58f, btnPaint)
        if (isEditMode) canvas.drawCircle(btnAX, btnAY, 62f, editHighlightPaint)
        canvas.drawText("A", btnAX, btnAY + 11f, textPaint)

        canvas.drawCircle(btnBX, btnBY, 58f, btnPaint)
        if (isEditMode) canvas.drawCircle(btnBX, btnBY, 62f, editHighlightPaint)
        canvas.drawText("B", btnBX, btnBY + 11f, textPaint)

        // Tombol Edit/Lock dan Tutup (X) di pojok kanan atas
        canvas.drawCircle(editX, editY, 44f, actionBgPaint)
        canvas.drawText(if (isEditMode) "Lock" else "Edit", editX, editY + 10f, textPaint)

        canvas.drawCircle(closeX, closeY, 44f, actionBgPaint)
        canvas.drawText("X", closeX, closeY + 10f, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val x = event.getX(idx)
        val y = event.getY(idx)

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (hypot(x - closeX, y - closeY) <= 52f) {
                isEditMode = false
                visibility = View.GONE
                return true
            }
            if (hypot(x - editX, y - editY) <= 52f) {
                isEditMode = !isEditMode
                invalidate()
                return true
            }

            if (isEditMode) {
                draggingTarget = when {
                    hypot(x - stickCenterX, y - stickCenterY) <= 130f -> "STICK"
                    hypot(x - btnAX, y - btnAY) <= 70f -> "A"
                    hypot(x - btnBX, y - btnBY) <= 70f -> "B"
                    else -> null
                }
                return draggingTarget != null
            }

            if (hypot(x - stickCenterX, y - stickCenterY) <= 130f && stickPointerId == -1) {
                stickPointerId = event.getPointerId(idx)
                updateStick(x, y)
                return true
            }
            if (hypot(x - btnAX, y - btnAY) <= 70f) {
                onButtonPressed?.invoke("A")
                return true
            }
            if (hypot(x - btnBX, y - btnBY) <= 70f) {
                onButtonPressed?.invoke("B")
                return true
            }
            // Sentuhan di luar tombol diteruskan ke tampilan di belakangnya (anti-stuck)
            return false
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (isEditMode && draggingTarget != null) {
                when (draggingTarget) {
                    "STICK" -> {
                        stickCenterX = event.x
                        stickCenterY = event.y
                        stickX = stickCenterX
                        stickY = stickCenterY
                    }
                    "A" -> {
                        btnAX = event.x
                        btnAY = event.y
                    }
                    "B" -> {
                        btnBX = event.x
                        btnBY = event.y
                    }
                }
                invalidate()
                return true
            }

            if (stickPointerId != -1) {
                val pIdx = event.findPointerIndex(stickPointerId)
                if (pIdx != -1) {
                    updateStick(event.getX(pIdx), event.getY(pIdx))
                    return true
                }
            }
            return false
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
            if (isEditMode) {
                draggingTarget = null
                return true
            }
            val pointerId = event.getPointerId(idx)
            if (pointerId == stickPointerId || action == MotionEvent.ACTION_CANCEL) {
                stickPointerId = -1
                stickX = stickCenterX
                stickY = stickCenterY
                invalidate()
                return true
            }
        }

        return false
    }

    private fun updateStick(x: Float, y: Float) {
        val dx = x - stickCenterX
        val dy = y - stickCenterY
        val dist = hypot(dx, dy)
        val maxR = 90f
        if (dist > maxR) {
            stickX = stickCenterX + (dx / dist) * maxR
            stickY = stickCenterY + (dy / dist) * maxR
        } else {
            stickX = x
            stickY = y
        }
        invalidate()
    }
}
