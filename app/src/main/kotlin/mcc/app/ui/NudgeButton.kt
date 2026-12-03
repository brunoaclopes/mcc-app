package mcc.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

/**
 * Round − / + button for stepping a value: it acts as soon as it is pressed and repeats while held, faster after a
 * few repeats, so a big change is one press and hold instead of many taps.
 */
class NudgeButton(context: Context, private val plus: Boolean) : View(context) {
    var onNudge: (() -> Unit)? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var repeats = 0
    private val repeat = object : Runnable {
        override fun run() {
            if (!isEnabled) return
            repeats++
            onNudge?.invoke()
            postDelayed(this, if (repeats < 6) 170L else 90L)
        }
    }

    init { isClickable = true; isFocusable = false }

    /** Ends a hold early (a limit was reached). */
    fun stopRepeat() { removeCallbacks(repeat) }

    override fun setEnabled(enabled: Boolean) {
        if (enabled == isEnabled) return
        super.setEnabled(enabled)
        if (!enabled) { stopRepeat(); animate().scaleX(1f).scaleY(1f).setDuration(100).start() }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f - T.dpf(1f)
        paint.style = Paint.Style.FILL; paint.shader = null
        paint.color = if (isEnabled) T.BTN_GLASS else T.withAlpha(T.BTN_GLASS, 0x40)
        c.drawCircle(cx, cy, r, paint)
        if (isEnabled) {
            paint.color = android.graphics.Color.WHITE
            paint.shader = LinearGradient(0f, cy - r, 0f, cy + r, 0x1EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = T.dpf(1f)
            paint.shader = LinearGradient(0f, cy - r, 0f, cy + r, T.RIM_TOP, T.RIM_BOTTOM, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r - T.dpf(0.5f), paint)
            paint.shader = null
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = T.dpf(3f)
        paint.color = if (isEnabled) T.TEXT else T.TEXT_3
        val arm = r * 0.36f
        c.drawLine(cx - arm, cy, cx + arm, cy, paint)
        if (plus) c.drawLine(cx, cy - arm, cx, cy + arm, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled && e.actionMasked == MotionEvent.ACTION_DOWN) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start()
                repeats = 0
                onNudge?.invoke()
                postDelayed(repeat, 450)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                stopRepeat()
                animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
