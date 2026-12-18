package com.mindunlock.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small, tintable navigation symbols. Only requested vectors are built. */
internal object MobileIcons {
    private fun outline(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) { draw() }
        }.build()

    val Book by lazy {
        outline("Book") {
            moveTo(12f,6f)
            curveTo(9f,4f,5f,4f,2f,5f)
            lineTo(2f,18f)
            curveTo(6f,17f,9f,18f,12f,20f)
            curveTo(15f,18f,18f,17f,22f,18f)
            lineTo(22f,5f)
            curveTo(19f,4f,15f,4f,12f,6f)
            lineTo(12f,20f)
        }
    }

    val Bookmark by lazy {
        outline("Bookmark") {
            moveTo(5f,3f)
            lineTo(19f,3f)
            lineTo(19f,21f)
            lineTo(12f,16f)
            lineTo(5f,21f)
            close()
        }
    }

    val Notes by lazy {
        outline("Notes") {
            moveTo(4f,3f)
            lineTo(20f,3f)
            lineTo(20f,21f)
            lineTo(4f,21f)
            close()
            for (y in listOf(8f,12f,16f)) {
                moveTo(16f,y)
                lineTo(if (y == 16f) 11f else 8f,y)
            }
        }
    }

    val Download by lazy {
        outline("Download") {
            moveTo(12f,3f); lineTo(12f,15f)
            moveTo(7f,10f); lineTo(12f,15f); lineTo(17f,10f)
            moveTo(4f,16f); lineTo(4f,20f); lineTo(20f,20f); lineTo(20f,16f)
        }
    }

    val CloudDownload by lazy {
        outline("CloudDownload") {
            moveTo(6f,17f)
            curveTo(0f,17f,0f,9f,5f,9f)
            curveTo(6f,2f,17f,2f,18f,9f)
            curveTo(24f,9f,24f,17f,18f,17f)
            moveTo(12f,10f); lineTo(12f,21f)
            moveTo(8f,17f); lineTo(12f,21f); lineTo(16f,17f)
        }
    }

    val MoreHoriz by lazy {
        outline("MoreHoriz") {
            for (x in listOf(5f,12f,19f)) {
                moveTo(x,11.4f); lineTo(x,12.6f)
            }
        }
    }
}
