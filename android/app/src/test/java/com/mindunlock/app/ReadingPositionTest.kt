package com.mindunlock.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import com.mindunlock.app.data.local.ProgressEntity
import com.mindunlock.app.data.local.UserDatabase
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

class ReadingOffsetTest {
    @Test fun rescaleIsBoundedAndExactForUnchangedDimensions() {
        assertEquals(420, readingOffset(420, 719, 719))
        assertEquals(300, readingOffset(200, 400, 600))
        assertEquals(0, readingOffset(-2, 100, 84))
        assertEquals(84, readingOffset(300, 100, 84))
        assertEquals(0, readingOffset(500, Int.MAX_VALUE, 100))
        assertEquals(0, readingOffset(1, 0, 100))
        assertEquals(1_500_000_000, readingOffset(1_000_000_000, 1_000_000_000, 1_500_000_000))
    }
}

class ReadingTestActivity : ComponentActivity() {
    var uid by mutableStateOf("first")
    var showReader by mutableStateOf(true)
    var scroll: ScrollState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val height = if (savedInstanceState == null) 1600 else 2400
        setContent {
            RetainedStudyRoute(if (showReader) "reader" else "home", "chapter", uid, "") {
                if (showReader) {
                    val position = rememberReadingScroll(uid)
                    SideEffect { scroll = position }
                    Box(Modifier.fillMaxSize().verticalScroll(position)) {
                        Spacer(Modifier.height(height.dp).fillMaxWidth())
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h720dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ReadingPositionTest {
    @get:Rule val compose = createEmptyComposeRule(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher()
    )

    @Test fun leaveReturnRecreateAndSwitchItem() {
        val host = Robolectric.buildActivity(ReadingTestActivity::class.java).setup()
        try {
            compose.waitForIdle()
            val old = checkNotNull(host.get().scroll)
            val extent = old.maxValue
            assertTrue(extent in 1 until Int.MAX_VALUE)
            compose.runOnIdle { old.dispatchRawDelta((extent / 2).toFloat()) }
            val saved = old.value
            assertTrue(saved > 0)
            compose.runOnIdle { host.get().showReader = false }
            compose.runOnIdle { host.get().showReader = true }
            compose.waitForIdle()
            assertEquals(saved, host.get().scroll!!.value)
            compose.runOnUiThread { host.recreate() }
            compose.waitForIdle()
            val restored = checkNotNull(host.get().scroll)
            assertNotEquals(extent, restored.maxValue)
            assertEquals(readingOffset(saved, extent, restored.maxValue), restored.value)
            compose.runOnIdle { host.get().uid = "second" }
            compose.waitForIdle()
            assertEquals(0, host.get().scroll!!.value)
        } finally { compose.runOnUiThread { host.pause().stop().destroy() } }
    }

    @Test fun repeatedOpensPreserveCompletionAndReview() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val db = UserDatabase.open(app, "progress-reader.db")
        try {
            val dao = db.progressDao()
            val existing = ProgressEntity("unit", "lesson", completed = true, completedAt = 50L,
                attempts = 4, correct = 3, wrong = 1, quality = 4, intervalDays = 6, dueAt = 9000L)
            dao.upsert(existing)
            dao.markOpened("unit", "lesson", 100L)
            dao.markOpened("unit", "lesson", 200L)
            assertEquals(existing.copy(lastOpenedAt = 200L), dao.get("unit"))
        } finally { db.close(); app.deleteDatabase("progress-reader.db") }
    }
}
