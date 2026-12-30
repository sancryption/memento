package com.memento.media

import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/** English, synthetic-only profile. Do not dump the shade, capture pixels or log node text. */
internal class CaptureVisibilityProbe(private val expected: Int) {
    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun mark(stage: String) {
        Log.i("MementoFixture", "$stage elapsedMs=${SystemClock.elapsedRealtime()}")
    }

    private fun visible(root: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByText(label).singleOrNull {
            it.isVisibleToUser && it.text?.toString().equals(label, ignoreCase = true)
        }

    private fun awaitNode(pkg: String, label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 45_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = automation.rootInActiveWindow
            if (root?.packageName?.toString() == pkg) visible(root, label)?.let { return it }
            SystemClock.sleep(40)
        }
        error("Target not visible in active window")
    }

    fun verify(foreground: Boolean) {
        if (!foreground) {
            // Open the shade before running this probe. Never use a generic Review match.
            val title = if (expected == 1) "New capture - Set expiration" else "$expected new captures - Review"
            val node = awaitNode("com.android.systemui", title)
            mark("shade.visible")
            val action = "Set expiration"
            var parent = node.parent
            repeat(8) {
                val group = checkNotNull(parent) { "Expand the capture notification to expose its action" }
                check(group.packageName?.toString() == "com.android.systemui")
                // Stop before crossing from this notification into the shade list.
                check(!group.isScrollable && group.collectionInfo == null)
                val body = if (expected == 1) "How long should you keep this?"
                    else "Choose how long to keep each, oldest first."
                val button = if (visible(group, body) != null) visible(group, action) else null
                if (button != null && button.isClickable && button.packageName?.toString() == "com.android.systemui") {
                    mark("action.click")
                    check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    awaitSheet()
                    return
                }
                parent = group.parent
            }
            error("Capture action unavailable")
        }
        awaitSheet()
    }

    private fun awaitSheet() {
        awaitNode("com.memento.app", "How long should you keep this?")
        mark("sheet.visible")
    }
}
