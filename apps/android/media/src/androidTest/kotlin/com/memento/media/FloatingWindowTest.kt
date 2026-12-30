package com.memento.media

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Inspect only the Memento card in an isolated synthetic profile. */
class FloatingWindowTest {
    @Test fun oneAccessiblePrompt() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("isolatedProfile") == "true")
        val expected = args.getString("pending")!!.toInt()
        val runner = InstrumentationRegistry.getInstrumentation()
        val automation = runner.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val deadline = SystemClock.elapsedRealtime() + 12000
        while (SystemClock.elapsedRealtime() < deadline) {
            val cards = automation.windows.mapNotNull { it.root }.filter {
                it.packageName?.toString() == "com.memento.app" &&
                    it.findAccessibilityNodeInfosByText("Dismiss capture prompt").isNotEmpty()
            }
            check(cards.size <= 1)
            val root = cards.singleOrNull()
            if (root == null || root.findAccessibilityNodeInfosByText("· $expected pending").isEmpty()) {
                SystemClock.sleep(100)
                continue
            }
            check(root.packageName?.toString() == "com.memento.app")
            val labels = listOf("Memento · Screenshot · $expected pending", "Dismiss capture prompt",
                "How long should you keep this?", "1 hour", "3 hours", "Tonight", "Tomorrow",
                "7 days", "30 days", "Custom", "Keep forever", "Decide later")
            for (label in labels) {
                val node = root.findAccessibilityNodeInfosByText(label).single {
                    it.text?.toString() == label || it.contentDescription?.toString() == label
                }
                if (!node.isVisibleToUser) {
                    check(node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id))
                    automation.waitForIdle(150, 3000)
                    check(node.refresh())
                }
                val bounds = Rect().also { node.getBoundsInScreen(it) }
                val minimum = 48 * runner.context.resources.displayMetrics.density
                check(node.isVisibleToUser && node.isClickable && bounds.width() >= minimum &&
                    bounds.height() >= minimum) { "Invalid target for $label ($bounds)" }
                if (args.getString("tap") == label) {
                    check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    return
                }
            }
            return
        }
        error("Expected one floating prompt with $expected pending")
    }
}
