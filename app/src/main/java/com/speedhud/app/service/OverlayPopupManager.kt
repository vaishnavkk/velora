package com.speedhud.app.service

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.speedhud.app.MainActivity
import com.speedhud.app.data.model.DrivingHudState
import kotlin.math.abs

class OverlayPopupManager(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var popupView: HudPopupView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var isHiding: Boolean = false

    val isVisible: Boolean
        get() = popupView?.isAttachedToWindow == true && !isHiding

    fun update(state: DrivingHudState) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showOrUpdate(state)
        } else {
            mainHandler.post { showOrUpdate(state) }
        }
    }

    fun showOrUpdate(state: DrivingHudState) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { showOrUpdate(state) }
            return
        }
        runCatching {
            if (!Settings.canDrawOverlays(context)) {
                hide()
                return
            }

            val existing = popupView
            if (existing != null) {
                if (!existing.isAttachedToWindow) {
                    runCatching { windowManager.removeViewImmediate(existing) }
                    popupView = null
                    layoutParams = null
                    isHiding = false
                } else {
                    if (isHiding) {
                        isHiding = false
                        existing.animate().cancel()
                        existing.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(180L)
                            .setInterpolator(DecelerateInterpolator())
                            .withEndAction(null)
                            .start()
                    }
                    existing.updateState(state)
                    return
                }
            }

            val widthPx = dp(86f).toInt()
            val heightPx = dp(112f).toInt()
            val params = WindowManager.LayoutParams(
                widthPx,
                heightPx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(12f).toInt()
                y = dp(140f).toInt()
            }

            val view = HudPopupView(context).apply {
                alpha = 0f
                scaleX = 0.85f
                scaleY = 0.85f
                updateState(state)
                setOnTouchListener(createDragTouchListener(params, this))
            }

            windowManager.addView(view, params)
            popupView = view
            layoutParams = params
            isHiding = false
            view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    fun hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { hide() }
            return
        }
        runCatching {
            val view = popupView ?: return
            if (isHiding) return
            isHiding = true
            snapAnimator?.cancel()
            snapAnimator = null

            if (!view.isAttachedToWindow) {
                popupView = null
                layoutParams = null
                isHiding = false
                return
            }

            view.animate().cancel()
            view.animate()
                .alpha(0f)
                .scaleX(0.85f)
                .scaleY(0.85f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    runCatching {
                        if (popupView === view && isHiding) {
                            popupView = null
                            layoutParams = null
                            isHiding = false
                            if (view.isAttachedToWindow) {
                                windowManager.removeView(view)
                            }
                        }
                    }
                }
                .start()
        }
    }

    private fun createDragTouchListener(
        params: WindowManager.LayoutParams,
        view: View,
    ): View.OnTouchListener {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var dragging = false

        return View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    snapAnimator = null
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        openMainActivity()
                    } else if (dragging) {
                        snapToNearestEdge(view, params)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(view: View, params: WindowManager.LayoutParams) {
        runCatching {
            val metrics = context.resources.displayMetrics
            val marginPx = dp(12f).toInt()
            val viewWidth = if (view.width > 0) view.width else params.width
            val viewHeight = if (view.height > 0) view.height else params.height
            val maxX = (metrics.widthPixels - viewWidth - marginPx).coerceAtLeast(marginPx)
            val maxY = (metrics.heightPixels - viewHeight - dp(24f).toInt()).coerceAtLeast(marginPx)

            params.y = params.y.coerceIn(dp(24f).toInt(), maxY)
            val targetX = if (params.x + viewWidth / 2 < metrics.widthPixels / 2) marginPx else maxX

            snapAnimator?.cancel()
            snapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
                duration = 240L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    if (popupView === view && view.isAttachedToWindow) {
                        params.x = anim.animatedValue as Int
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                }
                start()
            }
        }
    }

    private fun openMainActivity() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        }
        runCatching { context.startActivity(intent) }
    }

    private fun dp(value: Float): Float = value * context.resources.displayMetrics.density

    private class HudPopupView(context: Context) : View(context) {
        private var currentState = DrivingHudState()

        private val density = context.resources.displayMetrics.density

        private fun sp(value: Float): Float = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            value,
            context.resources.displayMetrics,
        )

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0C0D12")
            style = Paint.Style.FILL
        }
        private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2F40")
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * density
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.5f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val limitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = sp(22f)
        }
        private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = sp(14f)
        }
        private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8E95A8")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = sp(11f)
        }
        private val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 2.5f * density
        }
        private val bangPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        private val pillRect = RectF()
        private val badgePath = Path()

        private val silverWhite = Color.parseColor("#F5F7FA")
        private val calmDimRing = Color.parseColor("#262B3A")
        private val signalCrimson = Color.parseColor("#FF2D2D")
        private val alertRed = Color.parseColor("#FF3B30")
        private val zoneAmber = Color.parseColor("#FF9F0A")

        fun updateState(state: DrivingHudState) {
            currentState = state
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = 1f * density
            val corner = 20f * density
            pillRect.set(pad, pad, w - pad, h - pad)

            canvas.drawRoundRect(pillRect, corner, corner, bgPaint)
            canvas.drawRoundRect(pillRect, corner, corner, pillStrokePaint)

            val cx = w / 2f
            val circleRadius = 27f * density
            val cy = 14f * density + circleRadius

            val limit = currentState.speedLimitKmh
            if (limit == null) {
                // Unknown street limit: show clean live speed inside a calm dim ring without fake limits
                ringPaint.shader = null
                ringPaint.color = calmDimRing
                canvas.drawCircle(cx, cy, circleRadius, ringPaint)

                limitPaint.color = Color.WHITE
                val speedValText = currentState.currentSpeedKmh.toString()
                val speedBaseline = cy - (limitPaint.descent() + limitPaint.ascent()) / 2f
                canvas.drawText(speedValText, cx, speedBaseline, limitPaint)

                val unitY = h - 14f * density
                canvas.drawText("km/h", cx, unitY, unitPaint)
                return
            }

            val inToleranceBuffer = !currentState.isOverspeeding && currentState.currentSpeedKmh > limit
            val ringColor = when {
                currentState.isOverspeeding -> signalCrimson
                currentState.isSpecialZone || inToleranceBuffer -> zoneAmber
                else -> silverWhite
            }
            ringPaint.shader = null
            ringPaint.color = ringColor
            canvas.drawCircle(cx, cy, circleRadius, ringPaint)

            limitPaint.color = when {
                currentState.isOverspeeding -> alertRed
                currentState.isSpecialZone || inToleranceBuffer -> zoneAmber
                else -> Color.WHITE
            }
            val limitBaseline = cy - (limitPaint.descent() + limitPaint.ascent()) / 2f
            canvas.drawText(limit.toString(), cx, limitBaseline, limitPaint)

            if (currentState.isOverspeeding || currentState.isSpecialZone) {
                val badgeColor = if (currentState.isOverspeeding) alertRed else zoneAmber
                drawWarningBadge(canvas, cx + circleRadius * 0.72f, cy + circleRadius * 0.72f, badgeColor)
            }

            val speedText = "${currentState.currentSpeedKmh} km/h"
            val speedY = h - 14f * density
            canvas.drawText(speedText, cx, speedY, speedPaint)
        }

        private fun drawWarningBadge(canvas: Canvas, bx: Float, by: Float, color: Int) {
            val r = 8.5f * density
            badgePath.reset()
            badgePath.moveTo(bx, by - r)
            badgePath.lineTo(bx + r * 0.92f, by + r * 0.78f)
            badgePath.lineTo(bx - r * 0.92f, by + r * 0.78f)
            badgePath.close()

            badgeFillPaint.color = color
            badgeStrokePaint.color = color
            canvas.drawPath(badgePath, badgeFillPaint)
            canvas.drawPath(badgePath, badgeStrokePaint)

            val barHalfW = 1.0f * density
            canvas.drawRect(bx - barHalfW, by - r * 0.42f, bx + barHalfW, by + r * 0.20f, bangPaint)
            canvas.drawCircle(bx, by + r * 0.46f, 1.15f * density, bangPaint)
        }
    }
}
