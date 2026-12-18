package com.mindunlock.app.reference

import com.mindunlock.app.drawFrames
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.mindunlock.app.QuickReference
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.ui.theme.MindUnlockTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ReferenceScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.open(app, "reference-screen.db")
    private val prefs = app.getSharedPreferences("reference-screen-test", 0)
    private var activity: ActivityController<ComponentActivity>? = null

    private fun show(node: String = "") {
        compose.runOnUiThread {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true)
            activity = host
            host.get().setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MindUnlockTheme {
                        ReferenceScreen(prefs, db, node) { fail("Unexpected chapter launch") }
                    }
                }
            }
        }
        compose.drawFrames()
        compose.waitForIdle()
    }

    private fun awaitLabel(label: String) {
        val deadline = System.nanoTime() + 10_000_000_000L
        do {
            compose.runOnUiThread { activity?.get()?.window?.decorView?.requestLayout() }
            compose.drawFrames()
            if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(16)
        } while (System.nanoTime() < deadline)
        val labels = compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)).fetchSemanticsNodes().flatMap {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty()
        }
        fail("Missing $label in synthetic fixture. Visible labels: $labels")
    }

    @After fun close() {
        compose.runOnUiThread { activity?.pause()?.stop()?.destroy() }
        db.close()
        app.deleteDatabase("reference-screen.db")
        prefs.edit().clear().commit()
    }

    @Test fun legacyFavoriteAnswerIsHiddenUntilRevealAndGradePersists() {
        prefs.edit().putStringSet(QuickReference.FAVORITES_KEY, setOf("dns")).commit()
        show()
        compose.onNodeWithText("مرور و پشتیبان").performClick()
        awaitLabel("نمایش پاسخ")
        val answer = QuickReference.cards.first { it.id == "dns" }.command
        compose.onNodeWithText(answer).assertDoesNotExist()
        compose.onNodeWithText("نمایش پاسخ").performClick()
        compose.onNodeWithText(answer).assertExists()
        compose.onNodeWithText("خوب").performScrollTo().performClick()
        awaitLabel("اکنون کارتی برای مرور ندارید.")
        val state = runBlocking { ReferenceLearning(prefs).snapshot() }
        assertEquals(1, state.reviews.getValue("dns").days)
        compose.onNodeWithText("پشتیبان و بازیابی").performClick()
        compose.onNodeWithText("ذخیرهٔ پشتیبان رمزگذاری‌شده").assertIsNotEnabled()
    }

    @Test fun openingAndLeavingImportKeepsTheBankAndPreferencesEmpty() {
        show()
        compose.onNodeWithText("ویندوز · ۰").performClick()
        compose.onNodeWithText("انتخاب فایل کارت‌ها").performClick()
        compose.onNodeWithText("انتخاب فایل و پیش‌نمایش").assertIsEnabled()
        compose.onNodeWithText("بازگشت").performClick()
        compose.onNodeWithText("بانک ویندوز خالی است.").assertExists()
        assertTrue(prefs.all.isEmpty())
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34, 35], qualifiers = "w360dp-h800dp")
    @Test fun nodeOpensImportedCardAndRiskyCopyRequiresConfirmation() {
        val store = ReferenceStore(app, db)
        val raw = File("../../docs/mobile-v1/fixtures/reference.example.json").readText()
            .replace("\"risk\": \"read\"", "\"risk\": \"change\"")
        val id = runBlocking {
            val preview = store.preview { raw.byteInputStream() }
            val uid = preview.rows.single().identity.id
            store.importSelected(preview, setOf(uid)) { raw.byteInputStream() }
            db.references().detail(uid)!!.nodeId
        }
        assertEquals(1, runBlocking { withTimeout(5000L) { db.references().observeCount().first() } })
        show(id)
        awaitLabel("ویندوز · ۱")
        awaitLabel("مشاهدهٔ کارت")
        compose.onNodeWithText("مشاهدهٔ کارت").performClick()
        awaitLabel("هشدار منبع")
        compose.onNodeWithText("کپی دستور").performScrollTo().performClick()
        compose.onNodeWithText("کپی متن").assertExists()
        compose.onNodeWithText("لغو").performClick()
        compose.onNodeWithText("متن کپی شد.").assertDoesNotExist()
        compose.onNodeWithText("کپی متن").assertDoesNotExist()
        compose.onNodeWithText("ذخیره").performScrollTo().assertIsDisplayed().performClick()
        // Observe the recomposition on the test clock before reading persisted data.
        awaitLabel("حذف منتخب")
        assertEquals(setOf("win:fixture-network-read"), prefs.getStringSet(QuickReference.FAVORITES_KEY, null))
        compose.onNodeWithText("مرور و پشتیبان").performClick()
        awaitLabel("نمایش پاسخ")
        compose.onNodeWithText("هشدار منبع").assertDoesNotExist()
        compose.onNodeWithText("نمایش پاسخ").performClick()
        awaitLabel("هشدار منبع")
    }
}
