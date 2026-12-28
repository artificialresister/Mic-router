package com.example.service

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.util.BatteryOptimizationHelper
import com.example.widget.MicWidgetActionReceiver
import com.example.widget.MicWidgetUpdater

/**
 * Displays a crisp monochrome floating alert banner over other apps when
 * SYSTEM_ALERT_WINDOW is granted by the user. Falls back silently to false
 * when overlay permission is not granted so the caller shows a heads-up notification.
 */
object MicPopupOverlay {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var dismissRunnable: Runnable? = null

    fun show(
        context: Context,
        title: String,
        message: String,
        showForcePhoneButton: Boolean = true,
        onShowFailed: (() -> Unit)? = null
    ): Boolean {
        val appContext = context.applicationContext
        if (!BatteryOptimizationHelper.canDrawOverlays(appContext)) return false

        mainHandler.post {
            val shown = runCatching {
                dismissImmediate(appContext)

                val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                    ?: return@runCatching false

                val card = buildCardView(
                    context = appContext,
                    title = title,
                    message = message,
                    showForcePhoneButton = showForcePhoneButton,
                    onDismiss = { dismiss(appContext) }
                )

                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = dp(appContext, 12)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                    }
                }

                wm.addView(card, params)
                currentView = card

                val autoDismiss = Runnable { dismissImmediate(appContext) }
                dismissRunnable = autoDismiss
                mainHandler.postDelayed(autoDismiss, 7500L)
                true
            }.getOrDefault(false)
            if (!shown) {
                onShowFailed?.invoke()
            }
        }
        return true
    }

    fun dismiss(context: Context) {
        val appContext = context.applicationContext
        mainHandler.post { dismissImmediate(appContext) }
    }

    private fun dismissImmediate(appContext: Context) {
        dismissRunnable?.let { mainHandler.removeCallbacks(it) }
        dismissRunnable = null
        val view = currentView ?: return
        currentView = null
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching { wm.removeView(view) }
    }

    private fun buildCardView(
        context: Context,
        title: String,
        message: String,
        showForcePhoneButton: Boolean,
        onDismiss: () -> Unit
    ): View {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 14), 0, dp(context, 14), 0)
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 20).toFloat()
                setColor(Color.parseColor("#141414"))
                setStroke(dp(context, 1), Color.parseColor("#3A3A3D"))
            }
            elevation = dp(context, 10).toFloat()
        }

        // Top row: Title + Dismiss X
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(context).apply {
            text = title.uppercase()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "×"
            contentDescription = "Dismiss alert"
            setTextColor(Color.parseColor("#8E8E93"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            minWidth = dp(context, 36)
            minHeight = dp(context, 36)
            setOnClickListener { onDismiss() }
        }
        headerRow.addView(titleView)
        headerRow.addView(closeBtn)

        val messageView = TextView(context).apply {
            text = message
            setTextColor(Color.parseColor("#C7C7CC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(context, 4), 0, dp(context, 10))
        }

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (showForcePhoneButton) {
            val forceBtn = TextView(context).apply {
                text = "FORCE PHONE"
                setTextColor(Color.parseColor("#080808"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.06f
                gravity = Gravity.CENTER
                setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(context, 999).toFloat()
                    setColor(Color.WHITE)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(context, 8)
                }
                setOnClickListener {
                    val intent = Intent(context, MicWidgetActionReceiver::class.java).apply {
                        action = MicWidgetUpdater.ACTION_SELECT_PHONE
                    }
                    runCatching { context.sendBroadcast(intent) }
                    onDismiss()
                }
            }
            actionRow.addView(forceBtn)
        }

        val openBtn = TextView(context).apply {
            text = "OPEN APP"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.06f
            gravity = Gravity.CENTER
            setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 999).toFloat()
                setColor(Color.parseColor("#080808"))
                setStroke(dp(context, 1), Color.parseColor("#2A2A2A"))
            }
            setOnClickListener {
                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                runCatching { context.startActivity(intent) }
                onDismiss()
            }
        }
        actionRow.addView(openBtn)

        card.addView(headerRow)
        card.addView(messageView)
        card.addView(actionRow)
        wrapper.addView(card)
        return wrapper
    }

    private fun dp(context: Context, value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
