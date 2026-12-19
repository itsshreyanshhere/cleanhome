package com.cleanhome.tv.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.util.TypedValue
import android.view.View

/**
 * The chip, in three centred tiers: the time, a thin divider that glows at its centre and tapers to nothing at both
 * ends, and one line ("Session 42m" or "Today 1h 15m"). Flat dark scrim, rounded corners, soft text shadow.
 *
 * No blur, no shaders beyond two static gradients, no RenderEffect, no animation: it redraws only when its text
 * changes (once a minute). Its width is set by the longer of the two lines, so it never jumps when they swap.
 * Sizes are in dp/sp at size M and match docs/mockup/overlay/chip.html.
 */
@SuppressLint("ViewConstructor")
class ChipView(context: Context, private val onError: (Throwable) -> Unit) : View(context) {
    private var content = ChipContent("", "", false, "")
    private var size = OverlaySize.M
    private val rect = RectF()

    private val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 0, 0, 0) } // ~55%
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) // Roboto Light, like the header clock
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var gradientWidth = -1f

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    init { applySize() }

    /** Returns true if anything changed (and a redraw was requested). */
    fun update(next: ChipContent, nextSize: OverlaySize): Boolean {
        if (next == content && nextSize == size) return false
        content = next
        size = nextSize
        applySize()
        requestLayout()
        invalidate()
        return true
    }

    private fun applySize() {
        val k = size.scale
        timePaint.textSize = sp(14f * k)
        detailPaint.textSize = sp(9f * k)
        val shadow = dp(2.5f * k)
        timePaint.setShadowLayer(shadow, 0f, dp(0.5f), Color.argb(140, 0, 0, 0))
        detailPaint.setShadowLayer(shadow, 0f, dp(0.5f), Color.argb(140, 0, 0, 0))
        detailPaint.color = if (content.highlight) YELLOW else Color.argb(209, 255, 255, 255) // ~82%
        gradientWidth = -1f
    }

    private val k get() = size.scale
    private val padTop get() = dp(4.5f * k)
    private val padBottom get() = dp(5f * k)
    private val padSide get() = dp(8f * k)
    private val ruleGapAbove get() = dp(2f * k)
    private val ruleHeight get() = dp(3f * k)
    private val ruleGapBelow get() = dp(2.5f * k)
    private val timeLine get() = timePaint.textSize * 1.1f
    private val detailLine get() = detailPaint.textSize * 1.15f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        try {
            val textW = maxOf(
                timePaint.measureText(content.time),
                detailPaint.measureText(content.detail),
                detailPaint.measureText(content.otherDetail),
            )
            val h = padTop + timeLine + ruleGapAbove + ruleHeight + ruleGapBelow + detailLine + padBottom
            setMeasuredDimension((textW + padSide * 2).toInt() + 1, h.toInt() + 1)
        } catch (t: Throwable) {
            setMeasuredDimension(1, 1)
            onError(t)
        }
    }

    override fun onDraw(canvas: Canvas) {
        try {
            val w = width.toFloat()
            val r = dp(9f * k)
            rect.set(0f, 0f, w, height.toFloat())
            canvas.drawRoundRect(rect, r, r, scrim)

            val cx = w / 2f
            // Time, vertically centred in its line box.
            val timeTop = padTop
            val tm = timePaint.fontMetrics
            canvas.drawText(content.time, cx, timeTop + (timeLine - (tm.descent - tm.ascent)) / 2f - tm.ascent, timePaint)

            // Divider: a lens spanning the text area, brightest at the centre, fading out at both ends.
            val ruleTop = timeTop + timeLine + ruleGapAbove
            val ruleMid = ruleTop + ruleHeight / 2f
            val left = padSide; val right = w - padSide
            if (gradientWidth != w) {
                haloPaint.shader = fade(left, right, 56)  // ~22%
                corePaint.shader = fade(left, right, 242) // ~95%
                gradientWidth = w
            }
            rect.set(left, ruleMid - ruleHeight / 2f, right, ruleMid + ruleHeight / 2f)
            canvas.drawOval(rect, haloPaint)
            val core = dp(1f * k)
            rect.set(left, ruleMid - core / 2f, right, ruleMid + core / 2f)
            canvas.drawOval(rect, corePaint)

            // Line 2, centred under the divider.
            val detailTop = ruleTop + ruleHeight + ruleGapBelow
            val dm = detailPaint.fontMetrics
            canvas.drawText(content.detail, cx, detailTop + (detailLine - (dm.descent - dm.ascent)) / 2f - dm.ascent, detailPaint)
        } catch (t: Throwable) {
            onError(t)
        }
    }

    private fun fade(left: Float, right: Float, alpha: Int) = LinearGradient(
        left, 0f, right, 0f,
        intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(alpha, 255, 255, 255), Color.argb(0, 255, 255, 255)),
        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
    )

    companion object {
        val YELLOW = Color.rgb(255, 212, 59)
    }
}
