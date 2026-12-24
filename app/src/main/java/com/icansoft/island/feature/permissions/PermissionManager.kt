package com.icansoft.island.feature.permissions

import android.Manifest
import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.icansoft.island.core.model.PermissionStatus

/**
 * Membaca status izin dan membuka halaman Settings yang relevan.
 * Aplikasi tidak pernah meminta izin secara otomatis tanpa aksi pengguna.
 */
object PermissionManager {

    fun status(context: Context): PermissionStatus {
        return PermissionStatus(
            overlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false),
            notificationAccess = hasNotificationAccess(context),
            usageAccess = hasUsageAccess(context),
            bluetoothConnect = if (Build.VERSION.SDK_INT < 31) {
                true
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED
            }
        )
    }

    fun hasNotificationAccess(context: Context): Boolean {
        return runCatching {
            val enabled = NotificationManagerCompat.getEnabledListenerPackages(context)
            enabled.contains(context.packageName)
        }.getOrDefault(false)
    }

    fun hasUsageAccess(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
            val mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return runCatching {
            val power = context.getSystemService(PowerManager::class.java)
            power?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }.getOrDefault(false)
    }

    fun isBackgroundRestricted(context: Context): Boolean {
        return runCatching {
            val am = context.getSystemService(ActivityManager::class.java)
            am?.isBackgroundRestricted ?: false
        }.getOrDefault(false)
    }

    fun openOverlaySettings(context: Context) {
        launch(
            context,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        )
    }

    fun openNotificationAccessSettings(context: Context) {
        launch(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openUsageAccessSettings(context: Context) {
        launch(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun openAppDetails(context: Context) {
        launch(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        )
    }

    fun openBatterySettings(context: Context) {
        val ok = launch(
            context,
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            fallbackToAppDetails = false
        )
        if (!ok) openAppDetails(context)
    }

    /**
     * Mencoba membuka halaman Autostart MIUI. Bila ROM tidak mendukung,
     * fallback ke halaman Info Aplikasi.
     */
    fun openAutostart(context: Context): Boolean {
        val pkg = context.packageName
        val candidates = listOf(
            Intent().setComponent(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            ),
            Intent("miui.intent.action.OP_AUTO_START")
                .addCategory(Intent.CATEGORY_DEFAULT)
                .putExtra("packageName", pkg),
            Intent().setComponent(
                ComponentName("com.miui.securitycenter", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
            ).putExtra("package_name", pkg).putExtra("package_label", "Ican Soft Island")
        )
        for (intent in candidates) {
            val launched = launch(context, intent, fallbackToAppDetails = false)
            if (launched) return true
        }
        openAppDetails(context)
        return false
    }

    private fun launch(context: Context, intent: Intent, fallbackToAppDetails: Boolean = true): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            if (fallbackToAppDetails) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            false
        }
    }
}
