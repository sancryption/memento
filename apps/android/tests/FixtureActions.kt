package com.memento.media

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** Only copied to the restricted publisher APK. No pixels or accessibility dumps. */
class FixtureActions {
    @Test fun act() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        check(android.os.Process.myUserHandle() == android.os.UserHandle.getUserHandleForUid(1100000))
        check(instrumentation.targetContext.packageName == "com.memento.media.phase14fixture")
        val automation = instrumentation.uiAutomation
        val pkg = "com.memento.app.captureprobe"
        val commands = mapOf(
            "later" to "Decide later", "tomorrow" to "Tomorrow", "custom" to "Custom",
            "save" to "Save schedule", "keep" to "Keep forever", "choose" to "Choose",
            "sheet" to "How long should you keep this?",
        )
        for (action in checkNotNull(args.getString("actions")).split(",")) {
            if (action == "review") {
                CaptureVisibilityProbe(checkNotNull(args.getString("total")).toInt()).verify(false)
                continue
            }
            val label = commands.getValue(action)
            val deadline = SystemClock.elapsedRealtime() + 6000
            var success = false
            while (SystemClock.elapsedRealtime() < deadline) {
                val root = automation.rootInActiveWindow
                if (root?.packageName?.toString() == pkg) {
                    val match = root.findAccessibilityNodeInfosByText(label).firstOrNull {
                        it.packageName?.toString() == pkg && it.isVisibleToUser && it.text?.toString() == label
                    }
                    if (match != null) {
                        var button = match
                        while (button != null && !button.isClickable) button = button.parent
                        success = action == "sheet" || (button?.packageName?.toString() == pkg &&
                            button.isEnabled && button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                        if (success) break
                    }
                }
                SystemClock.sleep(80)
            }
            check(success) { "Unavailable action: $action" }
            android.util.Log.i("MementoFixture", "ui=$action elapsedMs=" + SystemClock.elapsedRealtime())
            SystemClock.sleep(550)
        }
    }
}
