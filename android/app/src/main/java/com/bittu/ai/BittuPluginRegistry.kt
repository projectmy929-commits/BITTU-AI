package com.bittu.ai

import android.content.Context

/**
 * Small, consent-based Android app connector registry.
 *
 * A connected plugin means BITTU is allowed to launch that app from its own
 * Command Center. It does NOT grant access to the app's private account data,
 * messages, files, or cloud APIs.
 */
class BittuPluginRegistry(context: Context) {
    data class Plugin(
        val id: String,
        val name: String,
        val packageName: String
    )

    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(
        "bittu_local_plugins",
        Context.MODE_PRIVATE
    )
    private val installedApps = InstalledAppManager(appContext)

    fun availablePlugins(): List<Plugin> = installedApps.list().map { app ->
        Plugin(
            id = app.packageName,
            name = app.label,
            packageName = app.packageName
        )
    }

    fun isConnected(plugin: Plugin): Boolean =
        preferences.getBoolean(key(plugin), false)

    fun connect(plugin: Plugin): Boolean {
        val launchIntent = appContext.packageManager
            .getLaunchIntentForPackage(plugin.packageName) ?: return false
        // A launcher activity is the only capability this local connector needs.
        if (launchIntent.component == null) return false
        preferences.edit().putBoolean(key(plugin), true).apply()
        return true
    }

    fun disconnect(plugin: Plugin) {
        preferences.edit().remove(key(plugin)).apply()
    }

    fun open(plugin: Plugin): Boolean {
        if (!isConnected(plugin)) return false
        return installedApps.open(
            InstalledAppManager.AppEntry(plugin.name, plugin.packageName)
        )
    }

    fun connectedCount(): Int = availablePlugins().count(::isConnected)

    private fun key(plugin: Plugin): String = "enabled:${plugin.id}"
}
