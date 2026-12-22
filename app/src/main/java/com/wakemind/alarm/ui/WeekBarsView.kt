package com.wakemind.alarm.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.wakemind.alarm.R
import java.util.Locale
import kotlin.math.min

/**
 * Столбики сна по дням недели Пн–Вс.
 * Цвет столбика: зелёный — норма, оранжевый — лёгкий недосып,
 * красный — мало сна. Пунктир — норма сна по возрасту.
 */
class WeekBarsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dayLabels = arrayOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    private var minutes = LongArray(7)
    private var normMinutes = 450L
    private var todayIndex = 0

    private var growth = 1f
    private var hasData = false
    private var animator: ValueAnimator? = null

    private val trackRect = RectF()
    private val fillRect = RectF()

    private val colorSuccess = ContextCompat.getColor(context, R.color.success)
    private val colorWarning = ContextCompat.getColor(context, R.color.warning)
    private val colorError = ContextCompat.getColor(context, R.color.error)
    private val colorAccent = ContextCompat.getColor(context, R.color.primary)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.card_stroke)
        alpha = 150
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val normPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = ContextCompat.getColor(context, R.color.text_muted)
        pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(
                6f * resources.displayMetrics.density,
                5f * resources.displayMetrics.density
            ),
            0f
        )
    }

    private val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 12f * resources.displayMetrics.scaledDensity
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.scaledDensity
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    /**
     * @param dayMinutes 7 значений, индекс 0 = понедельник
     * @param norm норма сна в минутах
     * @param today индекс сегодняшнего дня (0..6)
     */
    fun setData(dayMinutes: LongArray, norm: Long, today: Int, animate: Boolean = true) {
        val data = LongArray(7)
        for (i in 0 until min(7, dayMinutes.size)) {
            data[i] = dayMinutes[i]
        }

        val newNorm = if (norm > 0L) norm else 450L
        val changed = !hasData ||
            !data.contentEquals(minutes) ||
            newNorm != normMinutes

        hasData = true
        minutes = data
        normMinutes = newNorm
        todayIndex = today.coerceIn(0, 6)

        if (!changed) {
            invalidate()
            return
        }

        animator?.cancel()

        if (animate && isAttachedToWindow) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 700L
                interpolator = DecelerateInterpolator(1.8f)
                addUpdateListener { animation ->
                    growth = animation.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            growth = 1f
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = (170f * resources.displayMetrics.density).toInt()

        setMeasuredDimension(
            resolveSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(desired, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()

        if (w <= 0f || h <= 0f) return

        val topPad = 20f * density
        val bottomPad = 26f * density
        val chartTop = topPad
        val chartBottom = h - bottomPad
        val chartHeight = chartBottom - chartTop

        if (chartHeight <= 0f) return

        val colWidth = w / 7f
        val barWidth = min(colWidth * 0.56f, 30f * density)
        val radius = barWidth / 2f
        val scaleMax = normMinutes * 1.35f

        // Линия нормы
        val normY = chartBottom - chartHeight * (normMinutes / scaleMax)
        canvas.drawLine(0f, normY, w, normY, normPaint)

        for (i in 0 until 7) {
            val cx = colWidth * i + colWidth / 2f
            val left = cx - barWidth / 2f
            val right = cx + barWidth / 2f

            trackRect.set(left, chartTop, right, chartBottom)
            canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

            val value = minutes[i]
            val isFuture = i > todayIndex

            if (value > 0L && !isFuture) {
                val ratio = (value / scaleMax).coerceIn(0f, 1f)
                val fillHeight = (chartHeight * ratio * growth)
                    .coerceAtLeast(barWidth * growth)

                fillRect.set(left, chartBottom - fillHeight, right, chartBottom)

                barPaint.color = colorFor(value)
                canvas.drawRoundRect(fillRect, radius, radius, barPaint)

                valuePaint.color = ContextCompat.getColor(
                    context,
                    R.color.text_secondary
                )
                valuePaint.alpha = (255f * growth).toInt().coerceIn(0, 255)

                canvas.drawText(
                    formatHours(value),
                    cx,
                    fillRect.top - 6f * density,
                    valuePaint
                )
            }

            val isToday = i == todayIndex

            dayPaint.color = when {
                isToday -> colorAccent
                isFuture -> ContextCompat.getColor(context, R.color.card_stroke)
                else -> ContextCompat.getColor(context, R.color.text_muted)
            }

            canvas.drawText(
                dayLabels[i],
                cx,
                h - 6f * density,
                dayPaint
            )
        }
    }

    private fun colorFor(value: Long): Int {
        val ratio = value.toFloat() / normMinutes.toFloat()

        return when {
            ratio >= 0.95f -> colorSuccess
            ratio >= 0.80f -> colorWarning
            else -> colorError
        }
    }

    private fun formatHours(value: Long): String {
        return if (value % 60L == 0L) {
            (value / 60L).toString()
        } else {
            String.format(Locale.ROOT, "%.1f", value / 60.0)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
