package com.sitedeck.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * TV virtual mouse pointer. D-Pad moves (x, y); MainActivity dispatches a real
 * touch tap to the WebView at these coordinates on OK/Center.
 */
class TvCursorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var cursorX = 160f
        private set
    var cursorY = 160f
        private set

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.WHITE
        setShadowLayer(6f, 0f, 0f, Color.argb(120, 0, 0, 0))
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(230, 255, 255, 255)
    }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.argb(200, 0, 200, 255)
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isFocusable = false
        isClickable = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0 && oldh == 0) {
            cursorX = w / 2f
            cursorY = h / 2f
        }
        clamp()
    }

    fun move(dx: Float, dy: Float) {
        cursorX += dx
        cursorY += dy
        clamp()
        invalidate()
    }

    fun center() {
        cursorX = width / 2f
        cursorY = height / 2f
        invalidate()
    }

    private fun clamp() {
        if (width <= 0 || height <= 0) return
        cursorX = cursorX.coerceIn(6f, (width - 6).toFloat())
        cursorY = cursorY.coerceIn(6f, (height - 6).toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = min(18f, min(width, height) / 12f).coerceAtLeast(12f)
        canvas.drawCircle(cursorX, cursorY, r, ringPaint)
        canvas.drawCircle(cursorX, cursorY, 3.5f, dotPaint)
        canvas.drawLine(cursorX - r * 1.9f, cursorY, cursorX - r * 1.2f, cursorY, crossPaint)
        canvas.drawLine(cursorX + r * 1.2f, cursorY, cursorX + r * 1.9f, cursorY, crossPaint)
        canvas.drawLine(cursorX, cursorY - r * 1.9f, cursorX, cursorY - r * 1.2f, crossPaint)
        canvas.drawLine(cursorX, cursorY + r * 1.2f, cursorX, cursorY + r * 1.9f, crossPaint)
    }
}
