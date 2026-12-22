package com.wakemind.alarm.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.wakemind.alarm.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Кольцо недельного баланса сна: градиентная дуга, круглые концы,
 * значение и подпись по центру, плавная анимация заполнения.
 */
class SleepRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var targetProgress = 0f
    private var shownProgress = 0f

    private var startColor = ContextCompat.getColor(context, R.color.accent_start)
    private var endColor = ContextCompat.getColor(context, R.color.accent_end)

    private var centerValue = "—"
    private var centerLabel = ""

    private var animator: ValueAnimator? = null

    private val oval = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.card_stroke)
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        letterSpacing = -0.03f
        color = ContextCompat.getColor(context, R.color.text_primary)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.text_secondary)
    }

    fun setData(
        progress: Float,
        value: String,
        label: String,
        gradientStart: Int,
        gradientEnd: Int,
        animate: Boolean = true
    ) {
        targetProgress = progress.coerceIn(0f, 1f)
        centerValue = value
        centerLabel = label
        startColor = gradientStart
        endColor = gradientEnd

        animator?.cancel()

        if (animate && isAttachedToWindow) {
            animator = ValueAnimator.ofFloat(shownProgress, targetProgress)
                .apply {
                    duration = 900L
                    interpolator = DecelerateInterpolator(1.8f)
                    addUpdateListener { animation ->
                        shownProgress = animation.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
        } else {
            shownProgress = targetProgress
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = (150f * resources.displayMetrics.density).toInt()

        setMeasuredDimension(
            resolveSize(desired, widthMeasureSpec),
            resolveSize(desired, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val size = min(width, height).toFloat()

        if (size <= 0f) return

        val cx = width / 2f
        val cy = height / 2f
        val stroke = size * 0.10f
        val radius = (size - stroke) / 2f - 2f

        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.strokeWidth = stroke
        canvas.drawArc(oval, 0f, 360f, false, trackPaint)

        val progress = shownProgress.coerceIn(0f, 1f)

        if (progress > 0.004f) {
            val sweep = 360f * progress

            arcPaint.strokeWidth = stroke
            arcPaint.shader = SweepGradient(
                cx,
                cy,
                intArrayOf(startColor, endColor, endColor),
                floatArrayOf(0f, progress, 1f)
            )

            canvas.save()
            canvas.rotate(-90f, cx, cy)
            canvas.drawArc(oval, 0f, sweep, false, arcPaint)
            canvas.restore()

            val angle = Math.toRadians((sweep - 90f).toDouble())
            val knobX = cx + radius * cos(angle).toFloat()
            val knobY = cy + radius * sin(angle).toFloat()

            canvas.drawCircle(knobX, knobY, stroke * 0.2f, knobPaint)
        }

        drawCenterText(canvas, cx, cy, size, stroke)
    }

    private fun drawCenterText(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        stroke: Float
    ) {
        val innerWidth = (size - stroke * 2f) * 0.78f

        var valueSize = size * 0.21f
        valuePaint.textSize = valueSize

        while (valuePaint.measureText(centerValue) > innerWidth &&
            valueSize > size * 0.08f
        ) {
            valueSize -= 1f
            valuePaint.textSize = valueSize
        }

        val valueMetrics = valuePaint.fontMetrics
        val valueBaseline = if (centerLabel.isEmpty()) {
            cy - (valueMetrics.ascent + valueMetrics.descent) / 2f
        } else {
            cy - size * 0.02f
        }

        canvas.drawText(centerValue, cx, valueBaseline, valuePaint)

        if (centerLabel.isNotEmpty()) {
            var labelSize = size * 0.082f
            labelPaint.textSize = labelSize

            while (labelPaint.measureText(centerLabel) > innerWidth &&
                labelSize > size * 0.05f
            ) {
                labelSize -= 1f
                labelPaint.textSize = labelSize
            }

            canvas.drawText(
                centerLabel,
                cx,
                cy + size * 0.13f,
                labelPaint
            )
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
