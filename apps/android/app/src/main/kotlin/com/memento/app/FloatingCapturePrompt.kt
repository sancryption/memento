package com.memento.app

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.DatePicker
import android.widget.TimePicker
import android.view.LayoutInflater
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import com.memento.app.ui.theme.MementoTheme
import com.memento.domain.MediaItem
import com.memento.domain.ExpirationPreset
import com.memento.domain.captureLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val FLOATING_PREFS = "floating_capture"
internal fun Context.overlayAllowed() = runCatching { Settings.canDrawOverlays(this) }.getOrDefault(false)

// The authorized Room pending queue determines capture eligibility and ordering.
// Prompt admission uses persisted identity and fresh inserts, never fixture metadata.

internal class FloatingCapturePrompt(
    private val context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences(FLOATING_PREFS, 0),
    private val saveDecision: suspend (MediaItem, ExpirationPreset?, LocalDateTime?, String) -> Result<Unit> =
        { _, _, _, _ -> Result.failure(IllegalStateException("Saving is unavailable.")) },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private val windows = context.getSystemService(WindowManager::class.java)
    private val ops = context.getSystemService(AppOpsManager::class.java)
    private var root: View? = null
    private var heading: Button? = null
    private var boundCapture: MediaItem? = null
    private var timezone = "UTC"
    private var saving = false
    private var actions: ScrollView? = null
    private var custom: LinearLayout? = null
    private var status: TextView? = null
    private var showCustom: (() -> Unit)? = null
    private var fallback: (() -> Unit)? = null
    private val timeout = Runnable { dismiss() }
    private val watcher = AppOpsManager.OnOpChangedListener { _, _ ->
        main.post { if (root != null && !context.overlayAllowed()) fail() }
    }

    fun dismiss() {
        main.removeCallbacks(timeout)
        root?.let { view ->
            runCatching { ops.stopWatchingMode(watcher) }
            runCatching { windows.removeViewImmediate(view) }
        }
        root = null
        heading = null
        boundCapture = null
        actions = null
        custom = null
        status = null
        showCustom = null
        fallback = null
    }

    private fun fail() {
        val notify = fallback
        dismiss()
        notify?.invoke()
    }

    // Called on main, including when a worker reconciles while the UI is stopped.
    fun present(queue: List<MediaItem>, fresh: Set<String>, decisionTimezone: String = "UTC", notify: () -> Unit): Boolean {
        if (!prefs.getBoolean("enabled", false) || !context.overlayAllowed() ||
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !context.getSystemService(PowerManager::class.java).isInteractive
        ) {
            dismiss()
            return false
        }
        if (saving) return root != null
        // A visible card owns its capture until dismissal. Refreshes may change only the count.
        val existing = boundCapture
        val item = if (existing != null) {
            if (queue.none { it.id == existing.id && it.identityToken == existing.identityToken &&
                    it.lifecycleVersion == existing.lifecycleVersion && it.isNewlyDetected }) {
                dismiss()
                return false
            }
            existing
        } else {
            // A batch without one unambiguous trigger belongs in the review notification.
            val triggerId = fresh.singleOrNull()?.takeIf { it.isNotBlank() } ?: return false
            queue.singleOrNull { it.id == triggerId && it.isNewlyDetected } ?: return false
        }
        return try {
            fallback = notify
            if (existing == null) {
                boundCapture = item
                timezone = decisionTimezone
                attach(item)
                resetTimeout()
            }
            val label = "Memento \u00b7 ${item.captureLabel()} \u00b7 ${queue.size} pending"
            if (heading?.text != label) heading?.text = label
            true
        } catch (_: RuntimeException) {
            dismiss()
            false
        }
    }

    private fun resetTimeout() {
        main.removeCallbacks(timeout)
        val duration = context.getSystemService(AccessibilityManager::class.java)
            .getRecommendedTimeoutMillis(15000, AccessibilityManager.FLAG_CONTENT_CONTROLS or
                AccessibilityManager.FLAG_CONTENT_TEXT)
        main.postDelayed(timeout, duration.toLong())
    }

    private fun save(item: MediaItem, preset: ExpirationPreset?, localDateTime: LocalDateTime? = null) {
        if (saving) return
        if (!context.overlayAllowed() ||
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !context.getSystemService(PowerManager::class.java).isInteractive) return fail()
        if (boundCapture !== item) return
        val view = root ?: return
        val zone = timezone
        saving = true
        main.removeCallbacks(timeout)
        fun enabled(view: View, value: Boolean) {
            view.isEnabled = value
            if (view is Button) view.alpha = if (value) 1f else .45f
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) enabled(view.getChildAt(i), value)
        }
        actions?.let { enabled(it, false) }
        custom?.let { enabled(it, false) }
        status?.apply { text = "Saving…"; visibility = View.VISIBLE }
        scope.launch {
            val result = try { saveDecision(item, preset, localDateTime, zone) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { Result.failure(IllegalStateException("Could not save. Try again.")) }
            finally { saving = false }
            // A timed-out/dismissed card must never be revived by a completed save.
            if (root !== view) return@launch
            if (result.isSuccess) {
                dismiss()
                return@launch
            }
            resetTimeout()
            actions?.let { enabled(it, true) }
            custom?.let { enabled(it, true) }
            status?.apply {
                text = result.exceptionOrNull()?.message ?: "Could not save. Try again."
                visibility = View.VISIBLE
            }
        }
    }

    private fun open(item: MediaItem) {
        if (!context.overlayAllowed()) return fail()
        try {
            context.startActivity(Intent(context, MainActivity::class.java)
                .setAction(CaptureNotifications.REVIEW)
                .putExtra("capture", item.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP))
            dismiss()
        } catch (_: RuntimeException) {
            fail()
        }
    }

    private fun attach(item: MediaItem) {
        val metrics = context.resources.displayMetrics
        fun dp(value: Int) = (metrics.density * value).roundToInt()
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val colors = MementoTheme.palette(dark)
        fun surface(color: Int, radius: Int) = GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(color)
        }
        val params = WindowManager.LayoutParams(
            minOf(dp(344), metrics.widthPixels - dp(24)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(56)
            windowAnimations = 0
            title = "Memento capture review"
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        val card = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(
                    (metrics.heightPixels * .7f).roundToInt(), View.MeasureSpec.AT_MOST))
            }
        }.apply {
            background = surface(colors.canvas.toArgb(), 22)
            addView(body)
            accessibilityPaneTitle = "Memento capture review"
        }
        fun row(parent: LinearLayout = body) = LinearLayout(context).also { parent.addView(it) }
        fun LinearLayout.action(label: String, compact: Boolean = false, click: () -> Unit) =
            Button(context).apply {
                text = label
                isAllCaps = false
                textSize = 14f
                minHeight = dp(48)
                minimumHeight = dp(48)
                setPadding(dp(4), 0, dp(4), 0)
                setTextColor(colors.ink.toArgb())
                background = surface(colors.moduleSoft.toArgb(), 14)
                filterTouchesWhenObscured = true
                setOnClickListener { if (!saving && isEnabled) click() }
                layoutParams = LinearLayout.LayoutParams(if (compact) dp(48) else 0, -2,
                    if (compact) 0f else 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            }.also { addView(it) }

        val top = row()
        heading = top.action("") { open(item) }.apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            background = null
            var down = 0f
            var start = 0
            var moving = false
            val slop = ViewConfiguration.get(context).scaledTouchSlop
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        down = event.rawY
                        start = params.y
                        moving = false
                        view.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val delta = event.rawY - down
                        if (abs(delta) > slop) moving = true
                        if (moving) {
                            params.y = (start + delta.roundToInt()).coerceIn(0,
                                (metrics.heightPixels - card.height - dp(80)).coerceAtLeast(0))
                            try { windows.updateViewLayout(card, params) }
                            catch (_: RuntimeException) { fail() }
                        }
                    }
                    MotionEvent.ACTION_UP -> if (!moving) view.performClick()
                }
                true
            }
        }
        top.action("×", true) { dismiss() }.contentDescription = "Dismiss capture prompt"
        row().action("How long should you keep this?") { open(item) }.apply {
            background = surface(colors.accent.toArgb(), 14)
            setTextColor(colors.accentInk.toArgb())
        }
        val choices = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val options = ScrollView(context).apply {
            addView(choices)
            isScrollbarFadingEnabled = false
        }
        actions = options
        body.addView(options, LinearLayout.LayoutParams(-1, dp(156)))
        ExpirationPreset.entries.filter { it != ExpirationPreset.CUSTOM }.chunked(2).forEach { pair ->
            val line = row(choices)
            pair.forEach { preset -> line.action(preset.label) { save(item, preset) } }
        }
        row(choices).apply {
            action("Custom") { showCustom?.invoke() }
            action("Keep forever") { save(item, null) }
        }
        row(choices).action("Decide later") {
            val review = fallback
            dismiss()
            review?.invoke()
        }
        val picker = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        custom = picker
        body.addView(picker)
        // Native spinner controls stay in this overlay, without a dialog or Activity window.
        val themed = ContextThemeWrapper(context, if (dark) R.style.FloatingPickerDark else R.style.FloatingPickerLight)
        val pickers = LayoutInflater.from(themed).inflate(R.layout.floating_custom_expiration, picker, false)
        val date = pickers.findViewById<DatePicker>(R.id.floating_date)
        val time = pickers.findViewById<TimePicker>(R.id.floating_time)
        time.setIs24HourView(android.text.format.DateFormat.is24HourFormat(context))
        val zoneLabel = TextView(context).apply { setTextColor(colors.ink.toArgb()); textSize = 14f }
        picker.addView(zoneLabel)
        picker.addView(pickers)
        row(picker).apply {
            action("Cancel") {
                picker.visibility = View.GONE
                options.visibility = View.VISIBLE
                status?.visibility = View.GONE
            }
            action("Save") {
                save(item, ExpirationPreset.CUSTOM, LocalDateTime.of(date.year, date.month + 1,
                    date.dayOfMonth, time.hour, time.minute))
            }
        }
        showCustom = {
            if (!saving) {
                val initial = LocalDateTime.now(ZoneId.of(timezone)).plusDays(1).withSecond(0).withNano(0)
                date.updateDate(initial.year, initial.monthValue - 1, initial.dayOfMonth)
                time.hour = initial.hour
                time.minute = initial.minute
                zoneLabel.text = "Custom expiration · $timezone"
                options.visibility = View.GONE
                picker.visibility = View.VISIBLE
                status?.visibility = View.GONE
            }
        }
        status = TextView(context).apply {
            setTextColor(colors.ink.toArgb())
            textSize = 16f
            gravity = android.view.Gravity.CENTER
            minimumHeight = dp(48)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }.also { body.addView(it, 2) }
        root = card
        ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, context.packageName, watcher)
        check(context.overlayAllowed())
        windows.addView(card, params)
    }
}
