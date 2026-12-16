package com.opendroid.ai.core.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.opendroid.ai.MainActivity
import kotlin.math.abs

/**
 * Minimal draggable floating pill ("Ask Screen" | "Remember") rendered as a
 * monochrome hairline overlay.
 */
class FloatingPillService : Service() {

    private var windowManager: WindowManager? = null
    private var pillView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        isRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        showPill()
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        pillView?.let { runCatching { windowManager?.removeView(it) } }
        pillView = null
    }

    private fun showPill() {
        val density = resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (7 * density).toInt()

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(Color.parseColor("#13161B"))
            setStroke((1 * density).toInt().coerceAtLeast(1), Color.parseColor("#2A2E35"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(padH, padV, padH, padV)
        }

        val dot = View(this).apply {
            val size = (7 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = (8 * density).toInt()
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3B82F6"))
            }
        }

        val askText = TextView(this).apply {
            text = "Ask Screen"
            setTextColor(Color.parseColor("#F4F4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickListener { launchAction(MainActivity.ACTION_ASK_SCREEN) }
        }

        val sep = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                (1 * density).toInt().coerceAtLeast(1),
                (14 * density).toInt()
            ).apply {
                marginStart = (10 * density).toInt()
                marginEnd = (10 * density).toInt()
            }
            setBackgroundColor(Color.parseColor("#22252A"))
        }

        val rememberText = TextView(this).apply {
            text = "Remember"
            setTextColor(Color.parseColor("#8E94A0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickListener { launchAction(MainActivity.ACTION_REMEMBER_SCREEN) }
        }

        container.addView(dot)
        container.addView(askText)
        container.addView(sep)
        container.addView(rememberText)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (180 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 4 || abs(dy) > 4) {
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager?.updateViewLayout(container, params)
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        pillView = container
        windowManager?.addView(container, params)
    }

    private fun launchAction(action: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_TRIGGER_ACTION, action)
        }
        startActivity(intent)
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
