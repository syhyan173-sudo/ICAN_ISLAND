package com.icansoft.island.feature.permissions

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

data class InstalledApp(
    val packageName: String,
    val label: String,
    val isGame: Boolean
)

/** Query launcher activities via <queries> di manifest (tanpa QUERY_ALL_PACKAGES). */
object InstalledApps {

    private val DEFAULT_LABELS = mapOf(
        "com.whatsapp" to "WhatsApp",
        "org.telegram.messenger" to "Telegram",
        "com.google.android.apps.messaging" to "Google Messages",
        "com.discord" to "Discord",
        "com.instagram.android" to "Instagram",
        "com.facebook.orca" to "Messenger",
        "jp.naver.line.android" to "LINE"
    )

    fun launcherApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        return resolved.asSequence().mapNotNull { info ->
            val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
            val pkg = appInfo.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
            val isGame = runCatching { appInfo.category == ApplicationInfo.CATEGORY_GAME }.getOrDefault(false)
            InstalledApp(pkg, label, isGame)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }.toList()
    }

    fun labelFor(context: Context, pkg: String): String {
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrElse { DEFAULT_LABELS[pkg] ?: pkg }
    }
}
