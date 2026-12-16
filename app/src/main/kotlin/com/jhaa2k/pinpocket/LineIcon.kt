package com.jhaa2k.pinpocket

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** Small stroke icons drawn on the same 24-point grid, independent of fonts. */
internal class LineIcon(private val kind: String, color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 1.65f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val save = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
        fun line(vararg points: Int) {
            val path = Path()
            path.moveTo(points[0].toFloat(), points[1].toFloat())
            for (n in 2 until points.size step 2) path.lineTo(points[n].toFloat(), points[n + 1].toFloat())
            canvas.drawPath(path, paint)
        }
        fun circle(x: Float, y: Float, r: Float) = canvas.drawCircle(x, y, r, paint)
        fun box(l: Float, t: Float, r: Float, b: Float) = canvas.drawRoundRect(l, t, r, b, 2f, 2f, paint)
        when (kind) {
            "play" -> line(8,5,19,12,8,19,8,5)
            "close" -> { line(6,6,18,18); line(18,6,6,18) }
            "home" -> { line(3,11,12,4,21,11); line(5,10,5,20,10,20,10,15,14,15,14,20,19,20,19,10) }
            "download" -> { line(12,4,12,15); line(8,11,12,15,16,11); line(4,16,4,20,20,20,20,16) }
            "bookmark" -> line(6,4,18,4,18,20,12,16,6,20,6,4)
            "settings" -> {
                circle(12f,12f,3f)
                line(9,3,15,3,16,6,19,7,21,11,20,14,19,17,16,18,15,21,9,21,8,18,5,17,3,13,4,10,5,7,8,6,9,3)
            }
            "paste" -> { line(8,5,5,5,5,21,19,21,19,5,16,5); box(8f,3f,16f,7f); line(8,12,16,12); line(8,16,14,16) }
            "file" -> { line(6,3,14,3,19,8,19,21,6,21,6,3); line(14,3,14,8,19,8); line(9,16,11,13,15,17) }
            "open" -> { line(10,5,5,5,5,19,19,19,19,14); line(13,5,19,5,19,11); line(11,13,19,5) }
            "copy" -> { box(8f,8f,20f,20f); line(5,16,4,16,4,4,16,4,16,5) }
            "share" -> { circle(6f,12f,2.5f); circle(18f,5f,2.5f); circle(18f,19f,2.5f); line(8,11,16,6); line(8,13,16,18) }
            "retry" -> { canvas.drawArc(4f,4f,20f,20f, -65f, 305f, false, paint); line(4,5,4,10,9,10) }
            "trash" -> { line(4,6,20,6); line(9,6,9,3,15,3,15,6); line(6,6,7,21,17,21,18,6); line(10,10,10,17); line(14,10,14,17) }
            "theme" -> {
                val moon = Path().apply {
                    moveTo(19f, 15f)
                    cubicTo(17f,23f,4f,22f,4f,12f)
                    cubicTo(4f,7f,7f,4f,12f,3f)
                    cubicTo(9f,11f,14f,16f,19f,15f)
                    close()
                }
                canvas.drawPath(moon, paint)
            }
        }
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Drawable opacity is a legacy API")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
