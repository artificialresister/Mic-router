package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun isColorOsOrRealme(): Boolean {
        val combined = listOf(Build.MANUFACTURER, Build.BRAND, Build.DISPLAY)
            .joinToString(" ")
            .lowercase(Locale.US)
        return combined.contains("realme") ||
            combined.contains("oppo") ||
            combined.contains("oneplus") ||
            combined.contains("coloros") ||
            combined.contains("rmx")
    }

    fun manufacturerGuide(): String {
        val maker = Build.MANUFACTURER.orEmpty().lowercase(Locale.US)
        return when {
            maker.contains("samsung") -> "Battery -> Unrestricted"
            maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco") ->
                "Battery saver -> No restrictions + enable Autostart"
            maker.contains("oneplus") || maker.contains("oppo") || maker.contains("realme") ->
                "Battery -> Allow background activity + Auto-launch ON"
            maker.contains("vivo") || maker.contains("iqoo") ->
                "Battery -> High background power usage"
            else -> "App battery usage -> Unrestricted"
        }
    }

    fun checklistSteps(): List<String> {
        return if (isColorOsOrRealme()) {
            listOf(
                "Battery usage -> Allow background activity",
                "App management -> Auto-launch (Autostart) ON",
                "Recents -> Menu (:) -> Lock Marshal's Mic"
            )
        } else {
            listOf(
                manufacturerGuide(),
                "Enable Notifications so Route Keeper stays visible",
                "Allow Display over other apps for live mic pop-ups"
            )
        }
    }

    fun openBatterySettings(context: Context): Boolean {
        val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedDetails = runCatching {
            context.startActivity(appDetailsIntent)
            true
        }.getOrDefault(false)
        if (openedDetails) return true

        val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }

    fun openOverlaySettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val overlayIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(overlayIntent)
            true
        }.getOrDefault(false)
        if (opened) return true
        return openBatterySettings(context)
    }

    fun canDrawOverlays(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        } else {
            true
        }
    }
}
