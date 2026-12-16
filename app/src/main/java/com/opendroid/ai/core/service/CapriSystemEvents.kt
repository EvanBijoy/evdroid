package com.opendroid.ai.core.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.opendroid.ai.ui.components.CapriEventStyle

/**
 * Zero-polling system event observer for plug-in charging sparks, low battery (<15%),
 * and Snapdragon SoC thermal throttling.
 */
class CapriSystemEvents(private val context: Context) {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var lastThermalAlertMs = 0L
    private var registered = false

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val isInteractive = powerManager?.isInteractive != false
            if (!isInteractive || !Settings.canDrawOverlays(context)) return

            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    dispatchEvent(
                        style = CapriEventStyle.CHARGING,
                        message = "Fresh voltage — jacked in and charging."
                    )
                }
                Intent.ACTION_BATTERY_LOW -> {
                    dispatchEvent(
                        style = CapriEventStyle.BATTERY_LOW,
                        message = "Low juice, runner — plug me in before I flatline."
                    )
                }
            }
        }
    }

    private val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            if (status >= PowerManager.THERMAL_STATUS_SEVERE) {
                val now = System.currentTimeMillis()
                if (now - lastThermalAlertMs >= THERMAL_COOLDOWN_MS &&
                    powerManager?.isInteractive != false &&
                    Settings.canDrawOverlays(context)
                ) {
                    lastThermalAlertMs = now
                    dispatchEvent(
                        style = CapriEventStyle.THERMAL,
                        message = "NPU's running hot — give the rig a breather, runner."
                    )
                }
            }
        }
    } else {
        null
    }

    fun register() {
        if (registered) return
        registered = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(powerReceiver, filter)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { listener ->
                runCatching { powerManager?.addThermalStatusListener(listener) }
            }
        }
    }

    fun unregister() {
        if (!registered) return
        registered = false
        runCatching { context.unregisterReceiver(powerReceiver) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { listener ->
                runCatching { powerManager?.removeThermalStatusListener(listener) }
            }
        }
    }

    private fun dispatchEvent(style: CapriEventStyle, message: String) {
        runCatching {
            context.startService(Intent(context, CapriOverlayService::class.java).apply {
                action = CapriOverlayService.ACTION_SYSTEM_EVENT
                putExtra(CapriOverlayService.EXTRA_EVENT_STYLE, style.name)
                putExtra(CapriOverlayService.EXTRA_NUDGE_TEXT, message)
            })
        }
    }

    companion object {
        private const val THERMAL_COOLDOWN_MS = 15 * 60_000L
    }
}
