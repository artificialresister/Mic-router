package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.audio.AudioRouteController
import com.example.data.MicPreferencesRepository
import com.example.model.AutoSwitchPolicy
import com.example.model.MicCategory
import com.example.model.MicDevice
import com.example.service.MicRouteService
import kotlinx.coroutines.flow.first

data class WidgetSnapshot(
    val shortLabel: String,
    val routeName: String,
    val subtitle: String,
    val category: MicCategory,
    val externalCategory: MicCategory?,
    val isLockedToPhone: Boolean,
    val isExternalActive: Boolean,
    val hasExternalConnected: Boolean
)

object MicWidgetUpdater {

    const val ACTION_TOGGLE_ROUTE = "com.example.widget.ACTION_TOGGLE_ROUTE"
    const val ACTION_TOGGLE_LOCK = "com.example.widget.ACTION_TOGGLE_LOCK"
    const val ACTION_SELECT_PHONE = "com.example.widget.ACTION_SELECT_PHONE"
    const val ACTION_SELECT_EXTERNAL = "com.example.widget.ACTION_SELECT_EXTERNAL"

    private const val COLOR_CARD_DARK = 0xFF191919.toInt()
    private const val COLOR_BLACK = 0xFF080808.toInt()
    private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
    private const val COLOR_SECONDARY_DARK = 0xFF8E8E93.toInt()
    private const val COLOR_SECONDARY_LIGHT = 0xFF66666A.toInt()
    private const val COLOR_DIM_ICON = 0xFF6E6E73.toInt()

    private const val REQ_OPEN_APP = 2001
    private const val REQ_TOGGLE_ROUTE = 2002
    private const val REQ_TOGGLE_LOCK = 2003
    private const val REQ_SELECT_PHONE = 2004
    private const val REQ_SELECT_EXTERNAL = 2005

    fun shortLabelForCategory(category: MicCategory): String = when (category) {
        MicCategory.BUILT_IN -> "PHONE"
        MicCategory.WIRED_HEADSET -> "WIRED"
        MicCategory.BLUETOOTH_SCO, MicCategory.BLE_HEADSET -> "BT"
        MicCategory.USB -> "USB"
        MicCategory.OTHER -> "MIC"
    }

    private fun iconResForCategory(category: MicCategory): Int = when (category) {
        MicCategory.BUILT_IN -> R.drawable.ic_w_phone
        MicCategory.WIRED_HEADSET -> R.drawable.ic_w_wired
        MicCategory.BLUETOOTH_SCO, MicCategory.BLE_HEADSET -> R.drawable.ic_w_bt
        MicCategory.USB -> R.drawable.ic_w_usb
        MicCategory.OTHER -> R.drawable.ic_w_mic
    }

    fun buildSnapshot(
        selectedDevice: MicDevice?,
        autoSwitchPolicy: AutoSwitchPolicy,
        externalDevices: List<MicDevice> = emptyList(),
        isKeeperRunning: Boolean = MicRouteService.isRunning.value,
        liveDb: Float? = null
    ): WidgetSnapshot {
        val category = selectedDevice?.category ?: MicCategory.BUILT_IN
        val isExternalActive = category.isExternal
        val isLockedToPhone = !isExternalActive && autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE
        val firstExternal = externalDevices.firstOrNull()
        val hasExternal = firstExternal != null || isExternalActive
        val externalCat = if (isExternalActive) category else firstExternal?.category

        val routeName = when {
            isExternalActive -> selectedDevice?.name ?: "Earphones"
            else -> selectedDevice?.name ?: "Phone Mic"
        }

        val subtitle = when {
            isLockedToPhone && isKeeperRunning -> "Locked · Keeper ON"
            isLockedToPhone -> "Locked · Tap to unlock"
            isExternalActive -> when (category) {
                MicCategory.WIRED_HEADSET -> "Wired · Active"
                MicCategory.BLUETOOTH_SCO -> "Bluetooth · Active"
                MicCategory.BLE_HEADSET -> "LE Audio · Active"
                MicCategory.USB -> "Type-C · Active"
                else -> "External · Active"
            }
            liveDb != null -> {
                val loc = selectedDevice?.locationLabel?.takeIf { it.isNotBlank() } ?: "Built-in"
                "$loc · ${"%.0f".format(liveDb)} dB"
            }
            else -> {
                val loc = selectedDevice?.locationLabel?.takeIf { it.isNotBlank() } ?: "Built-in"
                "$loc · Ready"
            }
        }

        return WidgetSnapshot(
            shortLabel = shortLabelForCategory(category),
            routeName = routeName,
            subtitle = subtitle,
            category = category,
            externalCategory = externalCat,
            isLockedToPhone = isLockedToPhone,
            isExternalActive = isExternalActive,
            hasExternalConnected = hasExternal
        )
    }

    suspend fun resolveAndUpdateAll(context: Context) {
        val appContext = context.applicationContext
        val prefs = runCatching { MicPreferencesRepository(appContext).preferences.first() }.getOrNull()
        val controller = AudioRouteController.getInstance(appContext)
        controller.refreshDevices()
        val devices = controller.devices.value
        val externalDevices = devices.filter { it.category.isExternal }
        val policy = prefs?.autoSwitchPolicy ?: AutoSwitchPolicy.FORCE_PHONE
        val selected = when {
            policy == AutoSwitchPolicy.FORCE_PHONE -> {
                devices.firstOrNull { it.category == MicCategory.BUILT_IN } ?: devices.firstOrNull()
            }
            prefs?.preferredDeviceKey != null -> {
                devices.firstOrNull { it.key == prefs.preferredDeviceKey }
                    ?: devices.firstOrNull { it.category == MicCategory.BUILT_IN }
                    ?: devices.firstOrNull()
            }
            else -> devices.firstOrNull { it.category == MicCategory.BUILT_IN } ?: devices.firstOrNull()
        }
        updateAll(
            appContext,
            buildSnapshot(
                selectedDevice = selected,
                autoSwitchPolicy = policy,
                externalDevices = externalDevices
            )
        )
    }

    fun updateAll(context: Context, snapshot: WidgetSnapshot) {
        val manager = AppWidgetManager.getInstance(context) ?: return

        val stripComponent = ComponentName(context, MicCompactWidgetProvider::class.java)
        val stripIds = manager.getAppWidgetIds(stripComponent)
        if (stripIds.isNotEmpty()) {
            val stripViews = buildQuickStripViews(context, snapshot)
            stripIds.forEach { id -> manager.updateAppWidget(id, stripViews) }
        }

        val controlComponent = ComponentName(context, MicControlWidgetProvider::class.java)
        val controlIds = manager.getAppWidgetIds(controlComponent)
        if (controlIds.isNotEmpty()) {
            val controlViews = buildControlCardViews(context, snapshot)
            controlIds.forEach { id -> manager.updateAppWidget(id, controlViews) }
        }
    }

    /**
     * 3-Slot Quick Strip (2x1):
     * [ Phone Mic ]  [ Earphones ]  [ Lock ]
     */
    private fun buildQuickStripViews(context: Context, snapshot: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_toggle)

        val phoneActive = !snapshot.isExternalActive
        val externalActive = snapshot.isExternalActive
        val locked = snapshot.isLockedToPhone

        // Slot 1: Phone Mic
        views.setInt(
            R.id.widget_slot_phone,
            "setBackgroundResource",
            if (phoneActive) R.drawable.widget_slot_active else R.drawable.widget_slot_inactive
        )
        views.setInt(
            R.id.widget_slot_phone_icon,
            "setColorFilter",
            if (phoneActive) COLOR_BLACK else COLOR_WHITE
        )
        views.setOnClickPendingIntent(R.id.widget_slot_phone, selectPhonePendingIntent(context))

        // Slot 2: Earphones / External Mic
        val extIcon = iconResForCategory(snapshot.externalCategory ?: MicCategory.WIRED_HEADSET)
        views.setImageViewResource(R.id.widget_slot_external_icon, extIcon)
        views.setInt(
            R.id.widget_slot_external,
            "setBackgroundResource",
            if (externalActive) R.drawable.widget_slot_active else R.drawable.widget_slot_inactive
        )
        views.setInt(
            R.id.widget_slot_external_icon,
            "setColorFilter",
            when {
                externalActive -> COLOR_BLACK
                snapshot.hasExternalConnected -> COLOR_WHITE
                else -> COLOR_DIM_ICON
            }
        )
        views.setOnClickPendingIntent(R.id.widget_slot_external, selectExternalPendingIntent(context))

        // Slot 3: Lock
        views.setInt(
            R.id.widget_slot_lock,
            "setBackgroundResource",
            if (locked) R.drawable.widget_slot_active else R.drawable.widget_slot_inactive
        )
        views.setInt(
            R.id.widget_slot_lock_icon,
            "setColorFilter",
            if (locked) COLOR_BLACK else COLOR_WHITE
        )
        views.setOnClickPendingIntent(R.id.widget_slot_lock, toggleLockPendingIntent(context))

        return views
    }

    /**
     * 2x1 Control Card matching the 3 reference states:
     * 1. Phone Unlocked: #191919 card, white outlined icon, white SWITCH pill
     * 2. Phone Locked: #FFFFFF inverted card, black outlined icon, inline lock icon, black LOCKED pill
     * 3. External Active: #191919 card with 1.5dp white border, white outlined icon, outlined SWITCH pill
     */
    private fun buildControlCardViews(context: Context, snapshot: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_control_wide)
        val locked = snapshot.isLockedToPhone
        val externalActive = snapshot.isExternalActive

        val bgRes = when {
            locked -> R.drawable.widget_bg_white
            externalActive -> R.drawable.widget_bg_external
            else -> R.drawable.widget_bg_dark
        }
        val titleColor = if (locked) COLOR_BLACK else COLOR_WHITE
        val subtitleColor = if (locked) COLOR_SECONDARY_LIGHT else COLOR_SECONDARY_DARK

        views.setInt(R.id.widget_control_root, "setBackgroundResource", bgRes)
        views.setImageViewResource(R.id.widget_control_icon, iconResForCategory(snapshot.category))
        views.setInt(R.id.widget_control_icon, "setColorFilter", titleColor)

        views.setTextViewText(R.id.widget_control_title, snapshot.routeName)
        views.setTextColor(R.id.widget_control_title, titleColor)

        views.setTextViewText(R.id.widget_control_status, snapshot.subtitle)
        views.setTextColor(R.id.widget_control_status, subtitleColor)

        views.setViewVisibility(
            R.id.widget_control_inline_lock,
            if (locked) View.VISIBLE else View.GONE
        )
        views.setInt(R.id.widget_control_inline_lock, "setColorFilter", subtitleColor)

        // Pill action button on the right
        val (btnBg, btnTextColor, btnLabel, btnIntent) = when {
            locked -> Quad(
                R.drawable.widget_pill_black,
                COLOR_WHITE,
                "LOCKED",
                toggleLockPendingIntent(context)
            )
            externalActive -> Quad(
                R.drawable.widget_pill_outlined,
                COLOR_WHITE,
                "SWITCH",
                toggleRoutePendingIntent(context)
            )
            else -> Quad(
                R.drawable.widget_pill_white,
                COLOR_CARD_DARK,
                "SWITCH",
                toggleRoutePendingIntent(context)
            )
        }

        views.setInt(R.id.widget_control_action_btn, "setBackgroundResource", btnBg)
        views.setTextColor(R.id.widget_control_action_btn, btnTextColor)
        views.setTextViewText(R.id.widget_control_action_btn, btnLabel)
        views.setOnClickPendingIntent(R.id.widget_control_action_btn, btnIntent)

        // Tapping left info area opens the app
        views.setOnClickPendingIntent(R.id.widget_control_info_area, openAppPendingIntent(context))
        return views
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun toggleRoutePendingIntent(context: Context): PendingIntent =
        broadcastPendingIntent(context, ACTION_TOGGLE_ROUTE, REQ_TOGGLE_ROUTE)

    private fun toggleLockPendingIntent(context: Context): PendingIntent =
        broadcastPendingIntent(context, ACTION_TOGGLE_LOCK, REQ_TOGGLE_LOCK)

    private fun selectPhonePendingIntent(context: Context): PendingIntent =
        broadcastPendingIntent(context, ACTION_SELECT_PHONE, REQ_SELECT_PHONE)

    private fun selectExternalPendingIntent(context: Context): PendingIntent =
        broadcastPendingIntent(context, ACTION_SELECT_EXTERNAL, REQ_SELECT_EXTERNAL)

    private fun broadcastPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, MicWidgetActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun openAppSafely(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        runCatching { context.startActivity(intent) }
    }

    fun requestPinCompact(context: Context): Boolean =
        requestPin(context, MicCompactWidgetProvider::class.java)

    fun requestPinControl(context: Context): Boolean =
        requestPin(context, MicControlWidgetProvider::class.java)

    private fun requestPin(context: Context, providerClass: Class<*>): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return false
        val manager = AppWidgetManager.getInstance(context) ?: return false
        if (!runCatching { manager.isRequestPinAppWidgetSupported }.getOrDefault(false)) return false
        val component = ComponentName(context, providerClass)
        return runCatching { manager.requestPinAppWidget(component, null, null) }.getOrDefault(false)
    }
}
