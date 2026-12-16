package com.opendroid.ai.core.agent

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import java.util.Calendar

/**
 * On-demand Digital Wellbeing / Screen Time summary via Android's UsageStatsManager.
 * Runs only when explicitly requested by the user (zero background polling).
 */
object UsageStatsHelper {

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getDailyScreenTimeSummary(context: Context): String {
        if (!hasUsageAccess(context)) {
            return "Usage Access isn't granted yet, runner. Enable it in RIG > Usage Access so I can read your screen time."
        }
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return "Usage stats service unavailable on this device."

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val endMs = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, endMs)
            .orEmpty()
            .filter { it.totalTimeInForeground >= 60_000L && it.packageName != context.packageName }

        if (stats.isEmpty()) {
            return "Barely any screen time logged today yet, runner."
        }

        val aggregated = LinkedHashMap<String, Long>()
        for (item in stats) {
            aggregated[item.packageName] = (aggregated[item.packageName] ?: 0L) + item.totalTimeInForeground
        }

        val pm = context.packageManager
        val topEntries = aggregated.entries
            .sortedByDescending { it.value }
            .take(4)
            .map { (pkg, ms) ->
                val label = runCatching {
                    val ai = pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                    pm.getApplicationLabel(ai).toString()
                }.getOrElse { pkg.substringAfterLast('.') }
                label to ms
            }

        val totalMs = aggregated.values.sum()
        val totalFormatted = formatDuration(totalMs)
        val breakdown = topEntries.joinToString(", ") { (label, ms) ->
            "$label (${formatDuration(ms)})"
        }
        return "Today's screen time is $totalFormatted. Top apps: $breakdown."
    }

    private fun formatDuration(ms: Long): String {
        val totalMins = (ms / 60_000L).coerceAtLeast(1L)
        val hours = totalMins / 60L
        val mins = totalMins % 60L
        return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
    }
}
