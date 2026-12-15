package com.bittu.ai

import android.content.Context
import android.content.Intent
import java.util.Locale

/**
 * Lists and opens apps that expose a normal Android launcher activity.
 * Uses launcher-intent visibility instead of broad QUERY_ALL_PACKAGES access.
 */
class InstalledAppManager(private val context: Context) {
    data class AppEntry(val label: String, val packageName: String)

    fun list(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, 0)
                .mapNotNull { info ->
                    val label = info.loadLabel(context.packageManager)?.toString()?.trim().orEmpty()
                    val packageName = info.activityInfo?.packageName.orEmpty()
                    if (label.isBlank() || packageName.isBlank() || packageName == context.packageName) null
                    else AppEntry(label, packageName)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase(Locale.ROOT) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun find(query: String): AppEntry? {
        val target = normalize(query)
        if (target.isBlank()) return null
        val apps = list()
        return apps.firstOrNull { normalize(it.label) == target }
            ?: apps.firstOrNull {
                val label = normalize(it.label)
                label.length >= 3 && (label.contains(target) || target.contains(label))
            }
            ?: apps.firstOrNull { app ->
                val tokens = query.lowercase(Locale.ROOT)
                    .split(Regex("\\s+"))
                    .map(::normalize)
                    .filter { it.length >= 3 }
                tokens.any { token -> normalize(app.label).contains(token) }
            }
    }

    fun open(entry: AppEntry): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(entry.packageName) ?: return false
        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
}
