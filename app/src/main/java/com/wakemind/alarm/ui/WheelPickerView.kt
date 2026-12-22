package com.wakemind.alarm.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.wakemind.alarm.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Тёмный барабан выбора числа без разделительных полос.
 * Круговая прокрутка, инерция, примагничивание к значению,
 * лёгкий виброотклик при смене значения.
 */
class WheelPickerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onValueChanged: ((Int) -> Unit)? = null

    private var minValue = 0
    private var maxValue = 59
    private var count = 60
    private var labels: Array<String> = buildLabels(0, 59)

    // Непрерывная позиция в «элементах». Целое число = элемент по центру.
    private var scrollPos = 0f
    private var lastCenterIndex = 0

    private var animator: ValueAnimator? = null
    private var velocityTracker: VelocityTracker? = null

    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private var lastTickTime = 0L

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxVelocity =
        ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()

    private val colorActive =
        ContextCompat.getColor(context, R.color.text_primary)
    private val colorMuted =
        ContextCompat.getColor(context, R.color.text_muted)

    private val highlightRect = RectF()

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.wheel_highlight)
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        letterSpacing = -0.02f
        fontFeatureSettings = "tnum"
    }

    val value: Int
        get() = valueForIndex(scrollPos.roundToInt())

    init {
        isClickable = true
        isHapticFeedbackEnabled = true
    }

    fun setRange(min: Int, max: Int) {
        if (max < min) return

        minValue = min
        maxValue = max
        count = max - min + 1
        labels = buildLabels(min, max)

        scrollPos = 0f
        lastCenterIndex = 0
        invalidate()
    }

    /** Выбирает значение по кратчайшему пути вокруг круга. */
    fun selectValue(target: Int, animate: Boolean) {
        val wanted = target.coerceIn(minValue, maxValue) - minValue
        val current = scrollPos.roundToInt()

        var diff = Math.floorMod(wanted - current, count)
        if (diff > count / 2) {
            diff -= count
        }

        val targetIndex = current + diff

        if (animate && isAttachedToWindow) {
            animateTo(targetIndex.toFloat(), 420L)
        } else {
            animator?.cancel()
            scrollPos = targetIndex.toFloat()
            lastCenterIndex = targetIndex
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = (dp(96f)).toInt()
        val desiredHeight = (dp(240f)).toInt()

        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        if (w <= 0f || h <= 0f) return

        val itemH = itemHeight()
        val cx = w / 2f
        val cy = h / 2f

        highlightRect.set(
            dp(4f),
            cy - itemH / 2f + dp(2f),
            w - dp(4f),
            cy + itemH / 2f - dp(2f)
        )
        canvas.drawRoundRect(highlightRect, dp(18f), dp(18f), highlightPaint)

        textPaint.textSize = itemH * 0.78f

        val base = scrollPos.roundToInt()

        for (i in -3..3) {
            val index = base + i
            val delta = index - scrollPos
            val distance = abs(delta)

            if (distance > 2.7f) continue

            val y = cy + delta * itemH
            val scale = 1f - min(distance, 2f) * 0.15f
            val alpha = (255f * (1f - min(distance, 2.6f) / 3.0f))
                .toInt()
                .coerceIn(0, 255)
            val emphasis = 1f - min(distance, 1f)

            textPaint.color = blend(colorMuted, colorActive, emphasis)
            textPaint.alpha = alpha

            val metrics = textPaint.fontMetrics
            val baseline = y - (metrics.ascent + metrics.descent) / 2f

            canvas.save()
            canvas.scale(scale, scale, cx, y)
            canvas.drawText(labelFor(index), cx, baseline, textPaint)
            canvas.restore()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.cancel()
                parent?.requestDisallowInterceptTouchEvent(true)
                downY = event.y
                lastY = event.y
                dragging = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.y - downY) > touchSlop) {
                    dragging = true
                }

                if (dragging) {
                    val dy = event.y - lastY
                    lastY = event.y
                    moveTo(scrollPos - dy / itemHeight())
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val tracker = velocityTracker

                if (dragging && tracker != null) {
                    tracker.computeCurrentVelocity(1000, maxVelocity)
                    val itemsPerSecond = -tracker.yVelocity / itemHeight()
                    fling(itemsPerSecond)
                } else {
                    val offsetItems = (event.y - height / 2f) / itemHeight()
                    val target = (scrollPos + offsetItems).roundToInt()
                    animateTo(target.toFloat(), 280L)
                    performClick()
                }

                parent?.requestDisallowInterceptTouchEvent(false)
                releaseTracker()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                animateTo(scrollPos.roundToInt().toFloat(), 200L)
                parent?.requestDisallowInterceptTouchEvent(false)
                releaseTracker()
                return true
            }
        }

        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        releaseTracker()
        super.onDetachedFromWindow()
    }

    private fun fling(itemsPerSecond: Float) {
        val distance = (itemsPerSecond * 0.22f).coerceIn(-45f, 45f)
        val target = (scrollPos + distance).roundToInt()
        val travel = abs(target - scrollPos)
        val duration = (260f + travel * 30f).toLong().coerceIn(220L, 950L)

        animateTo(target.toFloat(), duration)
    }

    private fun animateTo(target: Float, duration: Long) {
        animator?.cancel()

        if (abs(target - scrollPos) < 0.001f) {
            moveTo(target)
            return
        }

        animator = ValueAnimator.ofFloat(scrollPos, target).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { animation ->
                moveTo(animation.animatedValue as Float)
            }
            start()
        }
    }

    private fun moveTo(position: Float) {
        scrollPos = position

        val center = position.roundToInt()

        if (center != lastCenterIndex) {
            lastCenterIndex = center
            tick()
            onValueChanged?.invoke(valueForIndex(center))
        }

        invalidate()
    }

    private fun tick() {
        val now = SystemClock.uptimeMillis()

        if (now - lastTickTime < 30L) return
        lastTickTime = now

        runCatching {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun releaseTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun itemHeight(): Float {
        return height.toFloat() / VISIBLE_ITEMS
    }

    private fun valueForIndex(index: Int): Int {
        return minValue + Math.floorMod(index, count)
    }

    private fun labelFor(index: Int): String {
        return labels[Math.floorMod(index, count)]
    }

    private fun buildLabels(min: Int, max: Int): Array<String> {
        return Array(max - min + 1) { offset ->
            String.format(Locale.ROOT, "%02d", min + offset)
        }
    }

    private fun blend(from: Int, to: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val inv = 1f - r

        val red = ((from shr 16 and 0xFF) * inv + (to shr 16 and 0xFF) * r)
            .toInt()
        val green = ((from shr 8 and 0xFF) * inv + (to shr 8 and 0xFF) * r)
            .toInt()
        val blue = ((from and 0xFF) * inv + (to and 0xFF) * r).toInt()

        return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun dp(value: Float): Float {
        return value * resources.displayMetrics.density
    }

    companion object {
        private const val VISIBLE_ITEMS = 5
    }
}
