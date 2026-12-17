package com.opendroid.ai.ui.screens

import android.content.ComponentName
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.opendroid.ai.accessibility.OpenDroidAccessibilityService
import com.opendroid.ai.actions.CalendarActions
import com.opendroid.ai.core.llm.ProviderCatalog
import com.opendroid.ai.core.voice.TextToSpeechEngine
import com.opendroid.ai.ui.components.BadgeTone
import com.opendroid.ai.ui.components.HairlineCard
import com.opendroid.ai.ui.components.HairlineDivider
import com.opendroid.ai.ui.components.TelemetryBadge
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.viewmodel.SettingsViewModel
import rikka.shizuku.Shizuku

@Composable
fun SystemScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    isFloatingPillEnabled: Boolean = false,
    onToggleFloatingPill: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = AppTheme.colors
    val config by viewModel.llmConfig.collectAsState()

    var accessibilityOk by remember { mutableStateOf(isAccessibilityEnabled(context)) }
    var shizukuOk by remember { mutableStateOf(isShizukuReady()) }
    var notificationOk by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var batteryOk by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var usageAccessOk by remember { mutableStateOf(com.opendroid.ai.core.agent.UsageStatsHelper.hasUsageAccess(context)) }
    var calendarOk by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        )
    }
    val calendarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        calendarOk = grants[Manifest.permission.READ_CALENDAR] == true &&
            grants[Manifest.permission.WRITE_CALENDAR] == true
    }

    // Persisted lightweight preferences in SharedPreferences for routing overrides & UPI guardrail
    val prefs = remember { context.getSharedPreferences("opendroid_system_prefs", Context.MODE_PRIVATE) }
    var webViewVisionOverride by remember {
        mutableStateOf(prefs.getBoolean("webview_vision_override", true))
    }
    var upiGuardrailEnabled by remember {
        mutableStateOf(prefs.getBoolean("upi_guardrail_enabled", true))
    }
    var voiceMuted by remember {
        mutableStateOf(prefs.getBoolean(TextToSpeechEngine.KEY_VOICE_MUTED, false))
    }
    var selectedCalendarLabel by remember {
        mutableStateOf(CalendarActions.getPreferredCalendarLabel(context))
    }
    var showCalendarPicker by remember { mutableStateOf(false) }
    var focusBouncerEnabled by remember {
        mutableStateOf(prefs.getBoolean(com.opendroid.ai.core.agent.FocusGuard.PREF_FOCUS_BOUNCER_ENABLED, true))
    }
    val auditionTts = remember(context) {
        TextToSpeechEngine(context, viewModel.settingsRepository)
    }
    androidx.compose.runtime.DisposableEffect(auditionTts) {
        onDispose { auditionTts.destroy() }
    }

    var customUrl by remember(config.customEndpoints) {
        mutableStateOf(config.customEndpoints[ProviderCatalog.CUSTOM_OPENAI].orEmpty())
    }
    var customKey by remember(config.apiKeys) {
        mutableStateOf(config.apiKeys[ProviderCatalog.CUSTOM_OPENAI].orEmpty())
    }
    var geminiKey by remember(config.apiKeys) {
        mutableStateOf(config.apiKeys[ProviderCatalog.GEMINI].orEmpty())
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOk = isAccessibilityEnabled(context)
                shizukuOk = isShizukuReady()
                notificationOk = isNotificationListenerEnabled(context)
                batteryOk = isIgnoringBatteryOptimizations(context)
                overlayOk = Settings.canDrawOverlays(context)
                usageAccessOk = com.opendroid.ai.core.agent.UsageStatsHelper.hasUsageAccess(context)
                calendarOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "RIG",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            TelemetryBadge(text = if (colors.isDark) "OLED Dark" else "Warm Light")
        }
        HairlineDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Privileges & System Services
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Privileges & Services",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    HairlineCard {
                        StatusRow(
                            title = "Accessibility Service",
                            subtitle = "Node tree + gesture automation",
                            badgeText = if (accessibilityOk) "Active" else "Enable",
                            tone = if (accessibilityOk) BadgeTone.ACTIVE else BadgeTone.GUARDRAIL,
                            onClick = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Shizuku Bridge",
                            subtitle = "Privileged shell hooks",
                            badgeText = if (shizukuOk) "Bound" else "Unavailable",
                            tone = if (shizukuOk) BadgeTone.ACTIVE else BadgeTone.NEUTRAL,
                            onClick = {
                                runCatching { Shizuku.requestPermission(1001) }
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Notification Access",
                            subtitle = "Context & message listener",
                            badgeText = if (notificationOk) "Granted" else "Grant",
                            tone = if (notificationOk) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            onClick = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Unrestricted Battery",
                            subtitle = "Keep NPU session warm",
                            badgeText = if (batteryOk) "Allowed" else "Optimize",
                            tone = if (batteryOk) BadgeTone.SUCCESS else BadgeTone.GUARDRAIL,
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Usage Access (Digital Wellbeing)",
                            subtitle = "On-demand screen time summary",
                            badgeText = if (usageAccessOk) "Granted" else "Grant",
                            tone = if (usageAccessOk) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            onClick = {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Google Calendar Access",
                            subtitle = "Read schedule & add events silently",
                            badgeText = if (calendarOk) "Granted" else "Grant",
                            tone = if (calendarOk) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            onClick = {
                                calendarLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_CALENDAR,
                                        Manifest.permission.WRITE_CALENDAR
                                    )
                                )
                            }
                        )
                        if (calendarOk) {
                            HairlineDivider()
                            StatusRow(
                                title = "Default Calendar",
                                subtitle = selectedCalendarLabel ?: "Auto (Primary)",
                                badgeText = "Select",
                                tone = BadgeTone.ACTIVE,
                                onClick = { showCalendarPicker = true }
                            )
                        }
                    }
                }
            }

            // Routing Overrides & Guardrails
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Routing & Guardrails",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    HairlineCard {
                        ToggleRow(
                            title = "WebView Vision Override",
                            subtitle = "Force Vision + MAI-UI-2B on dense WebViews",
                            checked = webViewVisionOverride,
                            onCheckedChange = {
                                webViewVisionOverride = it
                                prefs.edit().putBoolean("webview_vision_override", it).apply()
                            }
                        )
                        HairlineDivider()
                        ToggleRow(
                            title = "UPI & Checkout Guardrail",
                            subtitle = "Mandatory confirm before any payment action",
                            checked = upiGuardrailEnabled,
                            onCheckedChange = {
                                upiGuardrailEnabled = it
                                prefs.edit().putBoolean("upi_guardrail_enabled", it).apply()
                            }
                        )
                        HairlineDivider()
                        ToggleRow(
                            title = "Focus Bouncer (15m)",
                            subtitle = "Zero-polling nudge after 15m scrolling feeds",
                            checked = focusBouncerEnabled,
                            onCheckedChange = {
                                focusBouncerEnabled = it
                                prefs.edit().putBoolean(
                                    com.opendroid.ai.core.agent.FocusGuard.PREF_FOCUS_BOUNCER_ENABLED,
                                    it
                                ).apply()
                            }
                        )
                        HairlineDivider()
                        ToggleRow(
                            title = "Floating Ask / Remember Pill",
                            subtitle = if (overlayOk) "Draggable overlay trigger" else "Requires overlay permission",
                            checked = isFloatingPillEnabled && overlayOk,
                            onCheckedChange = { enable ->
                                if (enable && !Settings.canDrawOverlays(context)) {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                } else {
                                    onToggleFloatingPill(enable)
                                }
                            }
                        )
                        HairlineDivider()
                        ToggleRow(
                            title = "Mute Capri Voice",
                            subtitle = "Silence neural TTS output (af_sky / local)",
                            checked = voiceMuted,
                            onCheckedChange = { muted ->
                                voiceMuted = muted
                                prefs.edit().putBoolean(TextToSpeechEngine.KEY_VOICE_MUTED, muted).apply()
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Audition Voice (af_sky)",
                            subtitle = "${auditionTts.getBoundEngineLabel()} · Pitch 1.0 · Clean Sentence Queue",
                            badgeText = "Play Sample",
                            tone = BadgeTone.ACTIVE,
                            onClick = {
                                auditionTts.speak(
                                    "Hey! Capri online. Local NPU is warm and ready.",
                                    ignoreMute = true
                                )
                            }
                        )
                        HairlineDivider()
                        StatusRow(
                            title = "Android TTS Engine Settings",
                            subtitle = if (auditionTts.isSherpaBound()) {
                                "Sherpa-ONNX bound — tap to pick af_sky or speed"
                            } else {
                                "Sherpa-ONNX not detected — tap to inspect system TTS"
                            },
                            badgeText = if (auditionTts.isSherpaBound()) "Bound" else "Open",
                            tone = if (auditionTts.isSherpaBound()) BadgeTone.ACTIVE else BadgeTone.NEUTRAL,
                            onClick = {
                                context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                            }
                        )
                        HairlineDivider()
                        ToggleRow(
                            title = "Relic Void Dark",
                            subtitle = "Use #0D0F12 dark mode (off = #FAFAFA light)",
                            checked = config.isDarkMode,
                            onCheckedChange = { viewModel.updateDarkMode(it) }
                        )
                    }
                }
            }

            // Custom OpenAI-Compatible & Emergency Cloud Slot
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tailscale / Custom Endpoint & Emergency Cloud",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    HairlineCard {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MinimalTextField(
                                label = "Custom OpenAI Endpoint (e.g. http://127.0.0.1:11434/v1)",
                                value = customUrl,
                                onValueChange = {
                                    customUrl = it
                                    viewModel.updateCustomEndpoint(ProviderCatalog.CUSTOM_OPENAI, it)
                                }
                            )
                            MinimalTextField(
                                label = "Custom Endpoint API Key",
                                value = customKey,
                                onValueChange = {
                                    customKey = it
                                    viewModel.updateApiKey(ProviderCatalog.CUSTOM_OPENAI, it)
                                }
                            )
                            HairlineDivider()
                            MinimalTextField(
                                label = "Emergency Fallback Key (Google Gemini / OpenRouter)",
                                value = geminiKey,
                                onValueChange = {
                                    geminiKey = it
                                    viewModel.updateApiKey(ProviderCatalog.GEMINI, it)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showCalendarPicker) {
            val calendars = remember { CalendarActions.listWritableCalendars(context) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showCalendarPicker = false },
                containerColor = colors.surface,
                title = {
                    Text(
                        text = "Default Calendar",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Auto (Primary)",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.accentMaskGreen,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    CalendarActions.setPreferredCalendar(context, null, null)
                                    selectedCalendarLabel = null
                                    showCalendarPicker = false
                                }
                                .padding(vertical = 8.dp)
                        )
                        calendars.forEach { cal ->
                            HairlineDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val label = cal.accountName.ifBlank { cal.displayName }
                                        CalendarActions.setPreferredCalendar(context, cal.id, label)
                                        selectedCalendarLabel = label
                                        showCalendarPicker = false
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = cal.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textPrimary
                                )
                                if (cal.accountName.isNotBlank()) {
                                    Text(
                                        text = cal.accountName,
                                        style = MonoTelemetryStyle,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showCalendarPicker = false }) {
                        Text("Close", color = colors.textSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun StatusRow(
    title: String,
    subtitle: String,
    badgeText: String,
    tone: BadgeTone,
    onClick: () -> Unit
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
            Text(text = subtitle, style = MonoTelemetryStyle, color = colors.textSecondary)
        }
        TelemetryBadge(text = badgeText, tone = tone)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
            Text(text = subtitle, style = MonoTelemetryStyle, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.accentCobalt,
                checkedTrackColor = colors.accentCobalt.copy(alpha = 0.2f),
                checkedBorderColor = colors.accentCobalt.copy(alpha = 0.5f),
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.cardBackground,
                uncheckedBorderColor = colors.borderColor
            )
        )
    }
}

@Composable
private fun MinimalTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MonoTelemetryStyle, color = colors.textSecondary)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background)
                .border(1.dp, colors.borderColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "Not configured",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MonoTelemetryStyle.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accentCobalt),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(context, OpenDroidAccessibilityService::class.java).flattenToString()
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
}

private fun isShizukuReady(): Boolean = runCatching {
    Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
}.getOrDefault(false)

private fun isNotificationListenerEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
