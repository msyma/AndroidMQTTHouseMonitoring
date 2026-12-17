package com.example.myhouse

import android.content.Context
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ScaleGestureDetector.SimpleOnScaleGestureListener
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.min

class ZoomImageView : AppCompatImageView {
    private val drawMatrix = Matrix()
    private lateinit var scaleDetector: ScaleGestureDetector

    private var baseScale = 1f
    private var currentScale = 1f

    private val last = PointF()
    private var mode = NONE

    constructor(context: Context) : super(context) {
        init(context)
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init(context)
    }

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(
        context,
        attrs,
        defStyleAttr
    ) {
        init(context)
    }

    private fun init(context: Context) {
        scaleDetector = ScaleGestureDetector(context, ScaleListener())
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        fitImageToView()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            fitImageToView()
        }
    }

    fun resetZoom() {
        fitImageToView()
    }

    private fun fitImageToView() {
        val d = drawable ?: return
        val viewWidth = (width - paddingLeft - paddingRight).toFloat()
        val viewHeight = (height - paddingTop - paddingBottom).toFloat()
        val drawableWidth = d.intrinsicWidth.toFloat()
        val drawableHeight = d.intrinsicHeight.toFloat()

        if (viewWidth <= 0f || viewHeight <= 0f || drawableWidth <= 0f || drawableHeight <= 0f) {
            return
        }

        baseScale = min(viewWidth / drawableWidth, viewHeight / drawableHeight)
        currentScale = baseScale

        val dx = (viewWidth - drawableWidth * baseScale) / 2f
        val dy = (viewHeight - drawableHeight * baseScale) / 2f

        drawMatrix.reset()
        drawMatrix.postScale(baseScale, baseScale)
        drawMatrix.postTranslate(dx, dy)
        imageMatrix = drawMatrix
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        val current = PointF(event.x, event.y)

        when (event.action and MotionEvent.ACTION_MASK) {
            MotionEvent.ACTION_DOWN -> {
                last.set(current)
                mode = DRAG
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                if (mode == DRAG && !scaleDetector.isInProgress) {
                    val dx = current.x - last.x
                    val dy = current.y - last.y
                    drawMatrix.postTranslate(dx, dy)
                    imageMatrix = drawMatrix
                    invalidate()
                }
                last.set(current)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                mode = ZOOM
            }

            MotionEvent.ACTION_POINTER_UP,
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                mode = NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private inner class ScaleListener : SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (currentScale <= 0f) return false

            val minScale = baseScale * MIN_ZOOM_FACTOR
            val maxScale = baseScale * MAX_ZOOM_FACTOR
            val targetScale = (currentScale * detector.scaleFactor).coerceIn(minScale, maxScale)
            val appliedFactor = targetScale / currentScale
            currentScale = targetScale

            drawMatrix.postScale(appliedFactor, appliedFactor, detector.focusX, detector.focusY)
            imageMatrix = drawMatrix
            invalidate()
            return true
        }
    }

    companion object {
        private const val NONE = 0
        private const val DRAG = 1
        private const val ZOOM = 2
        private const val MIN_ZOOM_FACTOR = 0.5f
        private const val MAX_ZOOM_FACTOR = 10.0f
    }
}