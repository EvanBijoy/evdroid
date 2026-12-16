package com.opendroid.ai.core.agent

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.opendroid.ai.core.service.CapriOverlayService
import com.opendroid.ai.core.voice.TextToSpeechEngine

/**
 * Zero-polling, event-driven focus guard powered by Accessibility events.
 * Tracks active foreground session time in watched feed apps and triggers a single
 * classy Capri check-in nudge only when the user is actively scrolling past the limit.
 */
object FocusGuard {

    const val PREF_FOCUS_BOUNCER_ENABLED = "focus_bouncer_enabled"
    const val PREF_FOCUS_LIMIT_MINUTES = "focus_limit_minutes"
    private const val DEFAULT_LIMIT_MINUTES = 15L
    private const val SCROLL_CHECK_THROTTLE_MS = 10_000L

    private val watchedApps = mapOf(
        "com.reddit.frontpage" to "Reddit",
        "com.instagram.android" to "Instagram",
        "com.google.android.youtube" to "YouTube",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
        "com.twitter.android" to "X",
        "com.x.android" to "X"
    )

    @Volatile private var activePkg: String? = null
    @Volatile private var sessionStartMs: Long = 0L
    @Volatile private var lastScrollCheckMs: Long = 0L
    @Volatile private var nudgedThisSession: Boolean = false

    fun onWindowChanged(pkg: String) {
        if (pkg == activePkg) return
        if (watchedApps.containsKey(pkg)) {
            activePkg = pkg
            sessionStartMs = System.currentTimeMillis()
            lastScrollCheckMs = 0L
            nudgedThisSession = false
        } else if (!pkg.contains("inputmethod") && !pkg.contains("keyboard") && !pkg.contains("opendroid")) {
            activePkg = null
            sessionStartMs = 0L
            nudgedThisSession = false
        }
    }

    fun onScrollEvent(context: Context, pkg: String) {
        if (nudgedThisSession || pkg != activePkg || sessionStartMs == 0L) return
        val now = System.currentTimeMillis()
        if (now - lastScrollCheckMs < SCROLL_CHECK_THROTTLE_MS) return
        lastScrollCheckMs = now

        val prefs = context.getSharedPreferences(TextToSpeechEngine.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PREF_FOCUS_BOUNCER_ENABLED, true)) return

        val limitMinutes = prefs.getLong(PREF_FOCUS_LIMIT_MINUTES, DEFAULT_LIMIT_MINUTES)
            .coerceAtLeast(1L)
        val elapsedMs = now - sessionStartMs
        if (elapsedMs < limitMinutes * 60_000L) return

        nudgedThisSession = true
        val appLabel = watchedApps[pkg] ?: "this feed"
        val mins = (elapsedMs / 60_000L).coerceAtLeast(limitMinutes)
        val nudgeText = "You've been scrolling $appLabel for $mins minutes, runner. Want to wrap up or keep going?"

        if (Settings.canDrawOverlays(context)) {
            runCatching {
                context.startService(Intent(context, CapriOverlayService::class.java).apply {
                    action = CapriOverlayService.ACTION_FOCUS_NUDGE
                    putExtra(CapriOverlayService.EXTRA_NUDGE_TEXT, nudgeText)
                })
            }
        }
    }
}
