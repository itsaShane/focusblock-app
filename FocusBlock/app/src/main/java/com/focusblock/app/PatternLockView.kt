package com.focusblock.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat

class PatternLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onPatternComplete: ((List<Int>) -> Unit)? = null
    var minLength: Int = 4

    private val selected = mutableListOf<Int>()
    private var currentX = 0f
    private var currentY = 0f
    private var drawing = false
    private var error = false
    private val handler = Handler(Looper.getMainLooper())
    private var pendingReset: Runnable? = null

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.pattern_dot)
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        strokeCap = Paint.Cap.ROUND
    }

    private fun gridSize(): Float = minOf(width, height).toFloat()

    private fun cellCenter(index: Int): Pair<Float, Float> {
        val size = gridSize()
        val cell = size / 3f
        val offX = (width - size) / 2f
        val offY = (height - size) / 2f
        val col = index % 3
        val row = index / 3
        return Pair(offX + cell * (col + 0.5f), offY + cell * (row + 0.5f))
    }

    private fun cellAt(x: Float, y: Float): Int {
        val size = gridSize()
        val offX = (width - size) / 2f
        val offY = (height - size) / 2f
        if (x < offX || x > offX + size || y < offY || y > offY + size) return -1
        val cell = size / 3f
        val col = ((x - offX) / cell).toInt()
        val row = ((y - offY) / cell).toInt()
        if (col !in 0..2 || row !in 0..2) return -1
        return row * 3 + col
    }

    private fun addCell(index: Int) {
        if (index >= 0 && !selected.contains(index)) {
            selected.add(index)
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                pendingReset?.let { handler.removeCallbacks(it) }
                pendingReset = null
                reset()
                drawing = true
                error = false
                currentX = event.x
                currentY = event.y
                addCell(cellAt(event.x, event.y))
            }
            MotionEvent.ACTION_MOVE -> {
                currentX = event.x
                currentY = event.y
                addCell(cellAt(event.x, event.y))
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                drawing = false
                val pattern = selected.toList()
                if (pattern.size >= minLength) {
                    onPatternComplete?.invoke(pattern)
                } else if (pattern.isNotEmpty()) {
                    showError()
                    clearWithDelay(600)
                }
                invalidate()
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                drawing = false
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cell = gridSize() / 3f
        val dotRadius = cell * 0.12f
        val selectedRadius = cell * 0.22f
        val color = ContextCompat.getColor(
            context,
            if (error) R.color.accent else R.color.primary
        )
        selectedPaint.color = color
        linePaint.color = color

        for (i in 0 until 9) {
            val (cx, cy) = cellCenter(i)
            canvas.drawCircle(cx, cy, dotRadius, dotPaint)
        }
        for (i in selected.indices) {
            val (cx, cy) = cellCenter(selected[i])
            canvas.drawCircle(cx, cy, selectedRadius, selectedPaint)
        }
        if (selected.size > 1) {
            for (i in 0 until selected.size - 1) {
                val (x1, y1) = cellCenter(selected[i])
                val (x2, y2) = cellCenter(selected[i + 1])
                canvas.drawLine(x1, y1, x2, y2, linePaint)
            }
        }
        if (drawing && selected.isNotEmpty()) {
            val (lx, ly) = cellCenter(selected.last())
            canvas.drawLine(lx, ly, currentX, currentY, linePaint)
        }
    }

    fun reset() {
        selected.clear()
        drawing = false
        invalidate()
    }

    fun clearWithDelay(ms: Long) {
        pendingReset?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            error = false
            reset()
        }
        pendingReset = r
        handler.postDelayed(r, ms)
    }

    fun showError() {
        error = true
        invalidate()
    }
}
