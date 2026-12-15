package com.mindunlock.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.*
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.reference.ReferenceScreen
import com.mindunlock.app.ui.RoadmapCatalogScreen
import com.mindunlock.app.ui.catalogColumns
import com.mindunlock.app.ui.theme.MindUnlockTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w900dp-h950dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AdaptiveStudyTest {
    @get:Rule val compose = createEmptyComposeRule(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher()
    )
    private val app = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.open(app, "adaptive-test.db")
    private var host: ActivityController<ComponentActivity>? = null
    private var width by mutableIntStateOf(360)
    private var scale by mutableFloatStateOf(1f)
    private var dark by mutableStateOf(false)
    private var route by mutableStateOf("courses")
    private var lightSurface = false
    private var sample by mutableIntStateOf(0)

    @Before fun start() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            host!!.get().setContent {
                Box(Modifier.fillMaxSize()) {
                key(sample) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density, scale)) {
                    MindUnlockTheme(if (dark) "dark" else "light") {
                        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                        SideEffect { lightSurface = light }
                        Box(Modifier.requiredWidth(width.dp).fillMaxHeight()) {
                            RetainedStudyRoute(route, "", "", "") {
                                if (route == "courses") RoadmapCatalogScreen(db, {}, {}, {})
                                else if (route == "reference") ReferenceScreen(
                                    app.getSharedPreferences("adaptive-test", 0), db, "", {}
                                )
                                else ReferenceCode("test 192.0.2.1")
                            }
                        }
                    }
                }
                }
                }
            }
        }
        await("catalog-search")
        compose.waitForIdle()
    }

    private fun await(tag: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun close() {
        compose.runOnUiThread { host?.pause()?.stop()?.destroy() }
        db.close()
        app.deleteDatabase("adaptive-test.db")
    }

    // Build an independent composition for each baseline. Live resizing is exercised below.
    private fun matrix(dp: Int) {
        for (font in listOf(1f, 1.5f)) {
            for (night in listOf(false, true)) {
                compose.runOnUiThread { width = dp; scale = font; dark = night; sample++ }
                val columns = if (dp == 840) 2 else 1
                assertEquals(columns, catalogColumns(dp - 24f, font))
                await("catalog-grid-$columns")
                compose.onNodeWithTag("catalog-grid-$columns").assertIsDisplayed()
                compose.onNodeWithTag("catalog-search").assertIsDisplayed()
                compose.onNodeWithText("دریافت مطالب از ویندوز").assertIsDisplayed()
                assertEquals(!night, lightSurface)
            }
        }
    }

    @Test fun compact360() = matrix(360)
    @Test fun compact412() = matrix(412)
    @Test fun medium600() = matrix(600)
    @Test fun wide840() = matrix(840)

    @Test fun returningFromBranchRestoresScrolledRoot() {
        val root = RoadmapCatalog.load(app).filter { it.parentId == null }[9]
        compose.onNodeWithTag("catalog-grid-1").performScrollToIndex(10)
        compose.onNodeWithTag("descend-${root.id}").assertIsDisplayed().performClick()
        compose.onNodeWithText("بازگشت").performClick()
        compose.onNodeWithTag("topic-${root.id}").assertIsDisplayed()
        compose.onNodeWithText("دریافت مطالب از ویندوز").assertDoesNotExist()
    }

    @Test fun referenceUsesSideNavigationOnWideDisplaysAndRestoresBank() {
        compose.runOnIdle { width = 412; route = "reference" }
        compose.onNodeWithTag("reference-top").assertIsDisplayed()
        compose.onNodeWithText("ویندوز · ۰").performClick()
        compose.onNodeWithText("بانک ویندوز خالی است.").assertIsDisplayed()
        compose.runOnIdle { width = 840; scale = 1.5f; dark = true }
        compose.onNodeWithTag("reference-side").assertIsDisplayed()
        compose.onNodeWithText("انتخاب فایل کارت‌ها").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { route = "courses" }
        await("catalog-search")
        compose.runOnIdle { width = 360; route = "reference" }
        compose.onNodeWithTag("reference-top").assertIsDisplayed()
        compose.onNodeWithText("بانک ویندوز خالی است.").assertIsDisplayed()
    }

    @Test fun catalogQuerySurvivesNavigationAndCodeUsesLtr() {
        compose.onNodeWithTag("catalog-search").performTextInput("معماری رایانه")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("نتیجه در دانشنامه", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { route = "reader" }
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("test 192.0.2.1").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult
        ) { it(layouts) }
        assertEquals(LayoutDirection.Ltr, layouts.single().layoutInput.layoutDirection)
        compose.runOnIdle { width = 840; scale = 1.5f; route = "courses" }
        await("catalog-search")
        compose.onNodeWithTag("catalog-search").assertTextContains("معماری رایانه")
        await("catalog-grid-2")
        compose.onNodeWithText("بازگشت").performClick()
        compose.onNodeWithText("مبانی رایانش").assertExists()
    }
}
