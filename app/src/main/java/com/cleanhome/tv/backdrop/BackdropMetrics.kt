package com.cleanhome.tv.backdrop

import kotlin.math.pow

/**
 * Legibility numbers for a photo. Same formulas as tools/backdrops/prepare.py, so the preview sheets match the TV.
 */
object BackdropMetrics {
    /** Relative luminance (0..1) of an sRGB pixel. */
    fun luminance(argb: Int): Double {
        fun lin(c: Int): Double { val v = c / 255.0; return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin((argb shr 16) and 0xFF) + 0.7152 * lin((argb shr 8) and 0xFF) + 0.0722 * lin(argb and 0xFF)
    }

    /** Mean luminance of a region of [pixels] (w*h, row-major), region given as fractions x0,y0,x1,y1. */
    fun regionLuminance(pixels: IntArray, w: Int, h: Int, x0: Float, y0: Float, x1: Float, y1: Float): Double {
        val ax = (x0 * w).toInt(); val bx = (x1 * w).toInt().coerceAtMost(w)
        val ay = (y0 * h).toInt(); val by = (y1 * h).toInt().coerceAtMost(h)
        var sum = 0.0; var n = 0
        for (y in ay until by) for (x in ax until bx) { sum += luminance(pixels[y * w + x]); n++ }
        return if (n == 0) 0.0 else sum / n
    }

    /** Darkening (0..1) of the vignette behind white text. */
    fun scrim(lum: Double): Float = (0.18 + lum * 0.9).coerceIn(0.2, 0.62).toFloat()

    /** Dark tint (0..1) mixed into the glass so pale text stays readable over bright photos. */
    fun glassTint(lum: Double): Float = ((lum - 0.10) * 1.4).coerceIn(0.0, 0.42).toFloat()

    val CLOCK_REGION = floatArrayOf(0f, 0f, 0.38f, 0.28f)
    val ROWS_REGION = floatArrayOf(0f, 0.30f, 1f, 1f)
}
