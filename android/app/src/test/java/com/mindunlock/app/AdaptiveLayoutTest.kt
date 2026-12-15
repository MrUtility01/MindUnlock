package com.mindunlock.app

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.view.allViews
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.reference.ReferenceScreen
import com.mindunlock.app.ui.RoadmapCatalogScreen
import com.mindunlock.app.ui.catalogColumns
import com.mindunlock.app.ui.theme.MindUnlockTheme
import java.time.Duration
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w900dp-h950dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AdaptiveLayoutTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private fun advance() {
        repeat(5) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(64)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(64))
        }
    }
    private val app = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.open(app, "layout-test.db")
    private lateinit var host: ActivityController<ComponentActivity>
    private var width by mutableIntStateOf(360)
    private var scale by mutableFloatStateOf(1f)
    private var dark by mutableStateOf(false)
    private var route by mutableStateOf("courses")
    private var lightSurface = false

    @Before fun start() {
        host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        host.get().setContent {
            val density = LocalDensity.current.density
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density, scale)) {
                    MindUnlockTheme(if (dark) "dark" else "light") {
                        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                        SideEffect { lightSurface = light }
                        Box(Modifier.requiredWidth(width.dp).fillMaxHeight()) {
                            RetainedStudyRoute(route, "", "", "") {
                                if (route == "courses") RoadmapCatalogScreen(db, {}, {}, {})
                                else ReferenceScreen(app.getSharedPreferences("layout-test", 0), db, "", {})
                            }
                        }
                    }
                }
            }
        }
    }

    @After fun close() {
        host.pause().stop().destroy()
        db.close()
        app.deleteDatabase("layout-test.db")
    }

    private fun find(node: SemanticsNode, key: String): SemanticsNode? {
        val config = node.config
        if (config.getOrNull(SemanticsProperties.TestTag) == key ||
            config.getOrNull(SemanticsProperties.Text)?.any { it.text == key } == true) return node
        return node.children.firstNotNullOfOrNull { find(it, key) }
    }

    private fun visible(key: String): SemanticsNode {
        val view = host.get().window.decorView
        val deadline = System.nanoTime() + 5_000_000_000L
        var detail = "no Compose root"
        do {
            advance()
            val root = view.allViews.filterIsInstance<RootForTest>().firstOrNull()
                ?.semanticsOwner?.unmergedRootSemanticsNode
            val node = root?.let { find(it, key) }
            if (root != null) detail = "root=${root.boundsInRoot}, child=${node?.boundsInRoot}, children=${root.children.size}, view=${view.width}x${view.height}"
            if (root != null && node != null && !node.boundsInRoot.isEmpty && node.boundsInRoot.overlaps(root.boundsInRoot)) return node
            Thread.sleep(10)
        } while (System.nanoTime() < deadline)
        error("Missing or clipped control $key at $width dp / $scale / dark=$dark $detail")
    }

    private fun matrix(dp: Int) {
        width = dp
        for (font in listOf(1f, 1.5f)) {
            for (night in listOf(false, true)) {
                scale = font
                dark = night
                val columns = if (dp == 840) 2 else 1
                assertEquals(columns, catalogColumns(dp - 24f, font))
                val grid = visible("catalog-grid-$columns")
                val expected = (dp - 24) * app.resources.displayMetrics.density
                assertEquals(expected, grid.boundsInRoot.width, 2f)
                visible("catalog-search")
                visible("دریافت مطالب از ویندوز")
                assertEquals(!night, lightSurface)
            }
        }
    }

    @Test fun compact360() = matrix(360)
    @Test fun compact412() = matrix(412)
    @Test fun medium600() = matrix(600)
    @Test fun wide840() = matrix(840)

    @Test fun referenceUsesSideNavigationOnWideDisplaysAndRestoresBank() {
        width = 412
        route = "reference"
        visible("reference-top")
        var tab: SemanticsNode? = visible("ویندوز · ۰")
        while (tab != null && SemanticsActions.OnClick !in tab.config) tab = tab.parent
        assertTrue(tab?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
        visible("بانک ویندوز خالی است.")
        width = 840
        scale = 1.5f
        dark = true
        visible("reference-side")
        visible("انتخاب فایل کارت‌ها")
        route = "courses"
        visible("catalog-search")
        width = 360
        route = "reference"
        visible("reference-top")
        visible("بانک ویندوز خالی است.")
    }
}
