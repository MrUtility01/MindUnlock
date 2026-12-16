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
import com.mindunlock.app.ui.CatalogContent
import com.mindunlock.app.ui.CatalogIndex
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w900dp-h950dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AdaptiveStudyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.open(app, "adaptive-test.db")
    private var host: ActivityController<ComponentActivity>? = null
    private var width by mutableIntStateOf(360)
    private var scale by mutableFloatStateOf(1f)
    private var dark by mutableStateOf(false)
    private var route by mutableStateOf("courses")
    private var lightSurface = false

    @Before fun start() {
        val index = CatalogIndex(RoadmapCatalog.load(app))
        compose.runOnUiThread {
            host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            host!!.get().setContent {
                Box(Modifier.fillMaxSize()) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density, scale)) {
                    MindUnlockTheme(if (dark) "dark" else "light") {
                        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                        SideEffect { lightSurface = light }
                        Box(Modifier.requiredWidth(width.dp).fillMaxHeight()) {
                            RetainedStudyRoute(route, "", "", "") {
                                if (route == "courses") CatalogContent(index, db, {}, {}, {})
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
        await("catalog-search")
    }

    private fun await(tag: String) {
        compose.drawFrames()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun close() {
        compose.runOnUiThread { host?.pause()?.stop()?.destroy() }
        db.close()
        app.deleteDatabase("adaptive-test.db")
    }

    @Test fun returningFromBranchRestoresScrolledRoot() {
        val root = RoadmapCatalog.load(app).filter { it.parentId == null }[9]
        compose.onNodeWithTag("catalog-grid-1").performScrollToIndex(10)
        compose.onNodeWithTag("descend-${root.id}").assertIsDisplayed().performClick()
        compose.onNodeWithText("بازگشت").performClick()
        compose.onNodeWithTag("topic-${root.id}").assertIsDisplayed()
        compose.onNodeWithText("دریافت مطالب از ویندوز").assertDoesNotExist()
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun catalogQuerySurvivesNavigationAndCodeUsesLtr() {
        compose.onNodeWithTag("catalog-search").performTextInput("معماری رایانه")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("نتیجه در دانشنامه", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { route = "reader" }
        compose.waitUntil(10_000) {
            compose.drawFrames()
            compose.onAllNodesWithText("test 192.0.2.1").fetchSemanticsNodes().isNotEmpty()
        }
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
