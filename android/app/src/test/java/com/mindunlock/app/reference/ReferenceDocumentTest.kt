package com.mindunlock.app.reference

import android.app.Activity
import android.content.*
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.ActivityOptionsCompat
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.ui.theme.MindUnlockTheme
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

private const val AUTHORITY = "com.mindunlock.fixture.documents"

class FixtureDocumentProvider : ContentProvider() {
    val reads = AtomicInteger()
    lateinit var document: File
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/json"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r" && uri.path == "/cards")
        reads.incrementAndGet()
        return ParcelFileDescriptor.open(document, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = error("No writes")
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = error("No writes")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("No writes")
}

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h900dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ReferenceDocumentTest {
    @get:Rule val compose = createEmptyComposeRule(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher()
    )
    private val app = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.open(app, "document-test.db")
    private val file = File(app.cacheDir, "synthetic-cards.json")
    private var host: ActivityController<ComponentActivity>? = null
    private lateinit var provider: FixtureDocumentProvider
    private var cancel = false
    private var launches = 0
    private var imported: ImportResult? = null

    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                                         input: I, options: ActivityOptionsCompat?) {
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, contract.createIntent(app, input).action)
                launches++
                if (cancel) dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
                else dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.parse("content://$AUTHORITY/cards")))
            }
        }
    }

    @Before fun setup() {
        File("../../docs/mobile-v1/fixtures/reference.example.json").copyTo(file, overwrite = true)
        val store = ReferenceStore(app, db)
        compose.runOnUiThread {
            provider = Robolectric.setupContentProvider(FixtureDocumentProvider::class.java, AUTHORITY)
            provider.document = file
            host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            host!!.get().setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker,
                    LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MindUnlockTheme("dark") {
                        ReferenceImportScreen(store, {}) { imported = it }
                    }
                }
            }
        }
    }

    @After fun close() {
        compose.runOnUiThread { host?.pause()?.stop()?.destroy() }
        db.close()
        app.deleteDatabase("document-test.db")
        file.delete()
    }

    private fun count() = runBlocking { db.references().observeCount().first() }

    private fun choose() {
        compose.onNodeWithText("انتخاب فایل و پیش‌نمایش").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("انتخاب فایل دیگر").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("ورود ۰ کارت").assertIsNotEnabled()
        assertEquals(1, provider.reads.get())
        assertEquals(0, count())
        compose.onNodeWithText("انتخاب همهٔ نتایج جدید (۱)").performScrollTo().performClick()
        compose.onNodeWithText("ورود ۱ کارت").assertIsEnabled().performClick()
        compose.onNodeWithText("ثبت کارت‌ها").assertExists()
        assertEquals(0, count())
    }

    @Test fun cancelDoesNotReadAndExplicitConfirmationReopensDocument() {
        cancel = true
        compose.onNodeWithText("انتخاب فایل و پیش‌نمایش").performClick()
        compose.waitForIdle()
        assertEquals(1, launches)
        assertEquals(0, provider.reads.get())
        assertEquals(0, count())
        cancel = false
        choose()
        compose.onNodeWithText("ثبت کارت‌ها").performClick()
        compose.waitUntil(10_000) { compose.waitForIdle(); imported != null }
        assertEquals(ImportResult(1, 0), imported)
        assertEquals(2, provider.reads.get())
        assertEquals(1, count())
    }

    @Test fun changedProviderAfterPreviewIsRejected() {
        choose()
        file.appendText(" ")
        compose.onNodeWithText("ثبت کارت‌ها").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("فایل پس از پیش‌نمایش تغییر کرد", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(imported)
        assertEquals(2, provider.reads.get())
        assertEquals(0, count())
    }
}
