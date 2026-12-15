package com.mindunlock.app

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import java.time.Duration
import org.robolectric.Shadows.shadowOf

// Allow Android measurement and Compose snapshot notifications to alternate
// before Espresso asks the application to become idle.
internal fun ComposeTestRule.drawFrames() {
    repeat(5) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        mainClock.advanceTimeBy(64)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(64))
    }
}
