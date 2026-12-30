package com.memento.media

import androidx.test.platform.app.InstrumentationRegistry
import com.memento.media.fixtures.publishSyntheticCapture
import org.junit.Assume.assumeTrue
import org.junit.Test

class PublishedCaptureTest {
    @Test
    fun pendingImageOnlyAppearsAfterPublication() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("disposableFixture") == "true")
        val kind = args.getString("captureKind") ?: "image"
        val expected = args.getString("expectedPending")?.toInt()
        val probe = expected?.let {
            require(it > 0 && args.getString("isolatedProfile") == "true")
            CaptureVisibilityProbe(it)
        }
        val count = args.getString("captureCount")?.toInt() ?: 1
        require(count in 1..5)
        repeat(count) { publishSyntheticCapture(kind) }
        probe?.verify(args.getString("foreground") == "true")
    }
}
