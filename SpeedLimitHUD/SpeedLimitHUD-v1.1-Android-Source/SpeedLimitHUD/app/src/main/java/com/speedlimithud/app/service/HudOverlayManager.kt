package com.speedlimithud.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.*
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.speedlimithud.app.R
import com.speedlimithud.app.data.local.PreferencesManager
import com.speedlimithud.app.domain.model.HudConfig
import com.speedlimithud.app.domain.model.HudUiState
import com.speedlimithud.app.domain.model.SpeedAlertState
import kotlin.math.roundToInt

/**
 * Manages the draggable, resizable, semi-transparent floating HUD window
 * rendered above Google Maps and other apps using SYSTEM_ALERT_WINDOW.
 */
class HudOverlayManager(
    private val context: Context,
    private val preferences: PreferencesManager,
    private val onCloseClicked: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentConfig: HudConfig = preferences.loadConfig()

    private var signContainer: View? = null
    private var tvSpeedLimit: TextView? = null
    private var tvUnitLabel: TextView? = null
    private var tvCurrentSpeed: TextView? = null
    private var tvConfidence: TextView? = null
    private var expandedPanel: LinearLayout? = null
    private var controlsRow: LinearLayout? = null
    private var btnMinimize: ImageButton? = null
    private var btnResize: ImageButton? = null
    private var btnClose: ImageButton? = null

    val isShowing: Boolean
        get() = rootView != null

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    fun show(): Boolean {
        if (rootView != null) return true
        if (!Settings.canDrawOverlays(context)) return false

        currentConfig = preferences.loadConfig()
        val themedContext = ContextThemeWrapper(context, R.style.Theme_SpeedLimitHUD)
        val view = try {
            LayoutInflater.from(themedContext).inflate(R.layout.layout_hud_overlay, null)
        } catch (_: Exception) {
            return false
        }

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = currentConfig.posX
            y = currentConfig.posY
        }

        signContainer = view.findViewById(R.id.hudSignContainer)
        tvSpeedLimit = view.findViewById(R.id.tvHudSpeedLimit)
        tvUnitLabel = view.findViewById(R.id.tvHudUnit)
        tvCurrentSpeed = view.findViewById(R.id.tvHudCurrentSpeed)
        tvConfidence = view.findViewById(R.id.tvHudConfidence)
        expandedPanel = view.findViewById(R.id.hudExpandedPanel)
        controlsRow = view.findViewById(R.id.hudControlsRow)
        btnMinimize = view.findViewById(R.id.btnHudMinimize)
        btnResize = view.findViewById(R.id.btnHudResize)
        btnClose = view.findViewById(R.id.btnHudClose)

        setupDrag(view, params)
        setupButtons()
        applyConfig(currentConfig)

        return try {
            windowManager.addView(view, params)
            rootView = view
            layoutParams = params
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hide() {
        rootView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        rootView = null
        layoutParams = null
    }

    fun applyConfig(config: HudConfig) {
        currentConfig = config
        val view = rootView ?: return
        view.alpha = config.alpha.coerceIn(0.35f, 1.0f)
        view.scaleX = config.scaleFactor.coerceIn(0.75f, 1.45f)
        view.scaleY = config.scaleFactor.coerceIn(0.75f, 1.45f)

        expandedPanel?.visibility = if (config.isMinimized) View.GONE else View.VISIBLE
        controlsRow?.visibility = if (config.isMinimized) View.GONE else View.VISIBLE

        layoutParams?.let { params ->
            params.x = config.posX
            params.y = config.posY
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }
    }

    fun render(state: HudUiState) {
        if (rootView == null) return

        val limit = state.speedLimit.speedLimitKmh
        tvSpeedLimit?.text = limit?.toString() ?: "?"
        tvUnitLabel?.text = if (limit != null) "km/h" else "Chưa rõ"
        tvCurrentSpeed?.text = "${state.currentSpeedKmh}"
        tvConfidence?.text = state.speedLimit.confidence.shortTag

        val ringColorRes = when (state.alertState) {
            SpeedAlertState.SAFE -> R.color.hud_safe_green
            SpeedAlertState.WARNING -> R.color.hud_warning_yellow
            SpeedAlertState.OVERSPEED -> R.color.hud_danger_red
            SpeedAlertState.UNKNOWN -> R.color.hud_unknown_gray
        }
        val ringColor = ContextCompat.getColor(context, ringColorRes)
        val signBg = signContainer?.background?.mutate() as? GradientDrawable
        val strokeWidthPx = (6f * context.resources.displayMetrics.density).roundToInt()
        signBg?.setStroke(strokeWidthPx, ringColor)

        val speedColor = if (state.alertState == SpeedAlertState.OVERSPEED) {
            ContextCompat.getColor(context, R.color.hud_danger_red)
        } else {
            ContextCompat.getColor(context, R.color.text_primary)
        }
        tvCurrentSpeed?.setTextColor(speedColor)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDrag(view: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).roundToInt()
                    val dy = (event.rawY - initialTouchY).roundToInt()
                    if (kotlin.math.abs(dx) > 4 || kotlin.math.abs(dy) > 4) moved = true
                    params.x = (initialX + dx).coerceAtLeast(0)
                    params.y = (initialY + dy).coerceAtLeast(0)
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        currentConfig = currentConfig.copy(posX = params.x, posY = params.y)
                        preferences.savePosition(params.x, params.y)
                    } else if (currentConfig.isMinimized) {
                        val expanded = currentConfig.copy(isMinimized = false)
                        preferences.saveMinimized(false)
                        applyConfig(expanded)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun setupButtons() {
        btnMinimize?.setOnClickListener {
            val next = !currentConfig.isMinimized
            currentConfig = currentConfig.copy(isMinimized = next)
            preferences.saveMinimized(next)
            applyConfig(currentConfig)
        }

        btnResize?.setOnClickListener {
            val nextScale = when {
                currentConfig.scaleFactor < 0.95f -> 1.0f
                currentConfig.scaleFactor < 1.2f -> 1.25f
                else -> 0.8f
            }
            val updated = currentConfig.copy(scaleFactor = nextScale)
            preferences.saveConfig(updated)
            applyConfig(updated)
        }

        btnClose?.setOnClickListener {
            onCloseClicked()
        }
    }
}
