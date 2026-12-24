package com.speedhud.app.service

import android.animation.ArgbEvaluator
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

internal data class PopupRenderKey(
    val limitKmh: Int?,
    val isOverspeeding: Boolean,
    val isSchoolZoneAhead: Boolean,
    val inBuffer: Boolean,
    val showSpeedInPopup: Boolean,
    val displayedSpeedKmh: Int?,
) {
    companion object {
        fun from(state: DrivingHudState, showSpeedInPopup: Boolean): PopupRenderKey {
            val limit = state.speedLimitKmh
            val inBuffer = limit != null && !state.isOverspeeding && state.currentSpeedKmh > limit
            return PopupRenderKey(
                limitKmh = limit,
                isOverspeeding = state.isOverspeeding,
                isSchoolZoneAhead = state.isSchoolZoneAhead,
                inBuffer = inBuffer,
                showSpeedInPopup = showSpeedInPopup,
                displayedSpeedKmh = if (showSpeedInPopup) state.currentSpeedKmh else null,
            )
        }
    }
}

/**
 * Pure single-instance attachment state machine so tests can verify duplicate-view prevention
 * without requiring an Android WindowManager.
 */
internal class SinglePopupAttachmentGuard {
    var activeCount: Int = 0
        private set

    /**
     * Returns true if a new overlay view must be added via addView, false if an existing view
     * should simply be updated in place. Never permits > 1 attached view.
     */
    fun onShowOrUpdate(isCurrentlyAttached: Boolean): Boolean {
        if (activeCount > 0 && isCurrentlyAttached) {
            return false
        }
        activeCount = 1
        return true
    }

    fun onHideOrDestroy() {
        activeCount = 0
    }
}

object OverlayPopupManager {

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private val attachmentGuard = SinglePopupAttachmentGuard()

    @Volatile
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var attachedShowSpeed: Boolean? = null

    fun showOrUpdate(
        context: Context,
        state: DrivingHudState,
        showSpeedInPopup: Boolean = state.showSpeedInPopup,
    ) {
        val appContext = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { showOrUpdate(appContext, state, showSpeedInPopup) }
            return
        }

        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching {
            if (!Settings.canDrawOverlays(appContext)) {
                hideInternal(wm)
                return
            }

            val existing = overlayView as? HudPopupView
            if (existing != null && !existing.isDismissed) {
                attachmentGuard.onShowOrUpdate(isCurrentlyAttached = true)
                existing.animate().cancel()
                existing.alpha = 1f
                existing.scaleX = 1f
                existing.scaleY = 1f

                val params = layoutParams
                if (params != null && attachedShowSpeed != showSpeedInPopup) {
                    params.width = dp(appContext, if (showSpeedInPopup) PILL_WIDTH_DP else BADGE_SIZE_DP).toInt()
                    params.height = dp(appContext, if (showSpeedInPopup) PILL_HEIGHT_DP else BADGE_SIZE_DP).toInt()
                    attachedShowSpeed = showSpeedInPopup
                    wm.updateViewLayout(existing, params)
                }
                existing.updateState(state, showSpeedInPopup)
                return
            }

            if (existing != null) {
                snapAnimator?.cancel()
                snapAnimator = null
                runCatching { wm.removeViewImmediate(existing) }
                overlayView = null
                layoutParams = null
                attachedShowSpeed = null
            }

            val widthPx = dp(appContext, if (showSpeedInPopup) PILL_WIDTH_DP else BADGE_SIZE_DP).toInt()
            val heightPx = dp(appContext, if (showSpeedInPopup) PILL_HEIGHT_DP else BADGE_SIZE_DP).toInt()
            val params = WindowManager.LayoutParams(
                widthPx,
                heightPx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(appContext, 12f).toInt()
                y = dp(appContext, 140f).toInt()
            }

            val view = HudPopupView(appContext).apply {
                alpha = 0f
                scaleX = 0.85f
                scaleY = 0.85f
                updateState(state, showSpeedInPopup)
                setOnTouchListener(createDragTouchListener(appContext, wm, params, this))
            }

            wm.addView(view, params)
            attachmentGuard.onShowOrUpdate(isCurrentlyAttached = false)
            overlayView = view
            layoutParams = params
            attachedShowSpeed = showSpeedInPopup
            view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }.onFailure {
            attachmentGuard.onHideOrDestroy()
            overlayView = null
            layoutParams = null
            attachedShowSpeed = null
        }
    }

    fun hide(context: Context? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { hide(context) }
            return
        }
        val wm = context?.applicationContext?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: overlayView?.context?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        hideInternal(wm)
    }

    fun destroy(context: Context? = null) {
        mainHandler.removeCallbacksAndMessages(null)
        hide(context)
    }

    private fun hideInternal(wm: WindowManager?) {
        snapAnimator?.cancel()
        snapAnimator = null
        val view = overlayView as? HudPopupView
        overlayView = null
        layoutParams = null
        attachedShowSpeed = null
        attachmentGuard.onHideOrDestroy()
        if (view != null) {
            view.isDismissed = true
            runCatching {
                view.animate().cancel()
                wm?.removeViewImmediate(view)
            }
        }
    }

    private fun createDragTouchListener(
        appContext: Context,
        wm: WindowManager,
        params: WindowManager.LayoutParams,
        view: View,
    ): View.OnTouchListener {
        val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop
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
                        if (!Settings.canDrawOverlays(appContext)) {
                            hideInternal(wm)
                            return@OnTouchListener true
                        }
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        try {
                            wm.updateViewLayout(view, params)
                        } catch (_: SecurityException) {
                            hideInternal(wm)
                        } catch (_: WindowManager.BadTokenException) {
                            hideInternal(wm)
                        } catch (_: Throwable) {
                            hideInternal(wm)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        openMainActivity(appContext)
                    } else if (dragging) {
                        snapToNearestEdge(appContext, wm, view, params)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(
        appContext: Context,
        wm: WindowManager,
        view: View,
        params: WindowManager.LayoutParams,
    ) {
        runCatching {
            val metrics = appContext.resources.displayMetrics
            val marginPx = dp(appContext, 12f).toInt()
            val viewWidth = if (view.width > 0) view.width else params.width
            val viewHeight = if (view.height > 0) view.height else params.height
            val maxX = (metrics.widthPixels - viewWidth - marginPx).coerceAtLeast(marginPx)
            val maxY = (metrics.heightPixels - viewHeight - dp(appContext, 24f).toInt()).coerceAtLeast(marginPx)

            params.y = params.y.coerceIn(dp(appContext, 24f).toInt(), maxY)
            val targetX = if (params.x + viewWidth / 2 < metrics.widthPixels / 2) marginPx else maxX

            snapAnimator?.cancel()
            snapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
                duration = 240L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    if (overlayView === view && view.isAttachedToWindow) {
                        if (!Settings.canDrawOverlays(appContext)) {
                            hideInternal(wm)
                            return@addUpdateListener
                        }
                        params.x = anim.animatedValue as Int
                        try {
                            wm.updateViewLayout(view, params)
                        } catch (_: SecurityException) {
                            hideInternal(wm)
                        } catch (_: WindowManager.BadTokenException) {
                            hideInternal(wm)
                        } catch (_: Throwable) {
                            hideInternal(wm)
                        }
                    }
                }
                start()
            }
        }
    }

    private fun openMainActivity(appContext: Context) {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        }
        runCatching { appContext.startActivity(intent) }
    }

    private fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    private const val BADGE_SIZE_DP = 64f
    private const val PILL_WIDTH_DP = 68f
    private const val PILL_HEIGHT_DP = 94f

    private class HudPopupView(context: Context) : View(context) {
        @Volatile
        var isDismissed: Boolean = false
        private var currentState = DrivingHudState()
        private var showSpeedInPopup = false
        private var lastRenderKey: PopupRenderKey? = null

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
            strokeWidth = 1.0f * density
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.2f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val noLimitRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3A4052")
            style = Paint.Style.STROKE
            strokeWidth = 3.5f * density
        }
        private val noLimitSlashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8A92A6")
            style = Paint.Style.STROKE
            strokeWidth = 2.0f * density
            strokeCap = Paint.Cap.BUTT
        }
        private val limitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = sp(19f)
        }
        private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = sp(12.5f)
        }
        private val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 2.0f * density
        }
        private val bangPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        private val pillRect = RectF()
        private val innerClipPath = Path()
        private val badgePath = Path()

        private val silverWhite = Color.parseColor("#F5F7FA")
        private val signalCrimson = Color.parseColor("#FF2D2D")
        private val zoneAmber = Color.parseColor("#FF9F0A")
        private val schoolYellow = Color.parseColor("#FFD60A")

        private var displayedRingColor: Int = silverWhite
        private var targetRingColor: Int = silverWhite
        private var colorAnimator: ValueAnimator? = null

        fun updateState(state: DrivingHudState, showSpeed: Boolean) {
            val nextKey = PopupRenderKey.from(state, showSpeed)
            if (nextKey == lastRenderKey && colorAnimator?.isRunning != true) {
                return
            }
            lastRenderKey = nextKey
            currentState = state
            showSpeedInPopup = showSpeed

            val limit = nextKey.limitKmh
            if (limit != null) {
                val nextColor = when {
                    nextKey.isOverspeeding -> signalCrimson
                    nextKey.isSchoolZoneAhead -> schoolYellow
                    nextKey.inBuffer -> zoneAmber
                    else -> silverWhite
                }
                if (nextColor != targetRingColor) {
                    val fromColor = displayedRingColor
                    targetRingColor = nextColor
                    colorAnimator?.cancel()
                    if (isAttachedToWindow) {
                        colorAnimator = ValueAnimator.ofObject(ArgbEvaluator(), fromColor, nextColor).apply {
                            duration = 320L
                            addUpdateListener { anim ->
                                displayedRingColor = anim.animatedValue as Int
                                invalidate()
                            }
                            start()
                        }
                    } else {
                        displayedRingColor = nextColor
                    }
                }
            } else {
                colorAnimator?.cancel()
            }
            invalidate()
        }

        override fun onDetachedFromWindow() {
            colorAnimator?.cancel()
            colorAnimator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f

            if (showSpeedInPopup) {
                val inset = 1.0f * density
                val corner = 22f * density
                pillRect.set(inset, inset, w - inset, h - inset)
                canvas.drawRoundRect(pillRect, corner, corner, bgPaint)
                canvas.drawRoundRect(pillRect, corner, corner, pillStrokePaint)
            } else {
                val outerRadius = (minOf(w, h) / 2f) - 1.0f * density
                canvas.drawCircle(cx, h / 2f, outerRadius, bgPaint)
                canvas.drawCircle(cx, h / 2f, outerRadius, pillStrokePaint)
            }

            val ringCenterY = if (showSpeedInPopup) 34f * density else h / 2f
            val limit = currentState.speedLimitKmh
            if (limit == null) {
                val noLimitR = if (showSpeedInPopup) 20.5f * density else 21.5f * density
                canvas.drawCircle(cx, ringCenterY, noLimitR, noLimitRingPaint)

                val innerRadius = (noLimitR - noLimitRingPaint.strokeWidth / 2f - 1.5f * density).coerceAtLeast(4f)
                innerClipPath.reset()
                innerClipPath.addCircle(cx, ringCenterY, innerRadius, Path.Direction.CW)

                canvas.save()
                canvas.clipPath(innerClipPath)
                val span = innerRadius * 1.6f
                val step = 4.4f * density
                for (i in -1..1) {
                    val off = i * step * 0.7071f
                    canvas.drawLine(
                        cx - span + off,
                        ringCenterY + span + off,
                        cx + span + off,
                        ringCenterY - span + off,
                        noLimitSlashPaint,
                    )
                }
                canvas.restore()
            } else {
                val circleRadius = if (showSpeedInPopup) 21.0f * density else 22.5f * density
                ringPaint.color = displayedRingColor
                canvas.drawCircle(cx, ringCenterY, circleRadius, ringPaint)

                val inToleranceBuffer = !currentState.isOverspeeding && currentState.currentSpeedKmh > limit
                limitPaint.color = when {
                    currentState.isOverspeeding -> signalCrimson
                    currentState.isSchoolZoneAhead -> schoolYellow
                    inToleranceBuffer -> zoneAmber
                    else -> silverWhite
                }
                limitPaint.textSize = sp(if (showSpeedInPopup) 18f else 19f)
                val limitBaseline = ringCenterY - (limitPaint.descent() + limitPaint.ascent()) / 2f
                canvas.drawText(limit.toString(), cx, limitBaseline, limitPaint)

                if (currentState.isOverspeeding) {
                    drawWarningBadge(canvas, cx + circleRadius * 0.70f, ringCenterY + circleRadius * 0.70f, signalCrimson)
                }
            }

            if (showSpeedInPopup) {
                val speedText = "${currentState.currentSpeedKmh} km/h"
                val speedCenterY = 76f * density
                val speedBaseline = speedCenterY - (speedPaint.descent() + speedPaint.ascent()) / 2f
                canvas.drawText(speedText, cx, speedBaseline, speedPaint)
            }
        }

        private fun drawWarningBadge(canvas: Canvas, bx: Float, by: Float, color: Int) {
            val r = 6.5f * density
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
