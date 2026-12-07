package com.araylab.memolume.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object MemolumeIcons {
    val Menu: ImageVector by lazy {
        strokeIcon("Menu") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(4f, 12f); lineTo(15f, 12f)
            moveTo(4f, 17f); lineTo(20f, 17f)
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            moveTo(18f, 11f)
            arcTo(7f, 7f, 0f, true, true, 4f, 11f)
            arcTo(7f, 7f, 0f, true, true, 18f, 11f)
            moveTo(20f, 20f); lineTo(16.2f, 16.2f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            moveTo(18f, 6f); lineTo(6f, 18f)
            moveTo(6f, 6f); lineTo(18f, 18f)
        }
    }

    val Back: ImageVector by lazy {
        strokeIcon("Back") {
            moveTo(15f, 18f); lineTo(9f, 12f); lineTo(15f, 6f)
        }
    }

    val ChevronLeft: ImageVector by lazy { Back }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9f, 18f); lineTo(15f, 12f); lineTo(9f, 6f)
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ChevronDown") {
            moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus", strokeWidth = 2.1f) {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    val MoreHoriz: ImageVector by lazy {
        fillIcon("MoreHoriz") {
            circle(5f, 12f, 1.7f)
            circle(12f, 12f, 1.7f)
            circle(19f, 12f, 1.7f)
        }
    }

    val Timeline: ImageVector by lazy {
        strokeIcon("Timeline") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(4f, 18f); lineTo(14f, 18f)
        }
    }

    val Explore: ImageVector by lazy {
        strokeIcon("Explore") {
            circle(12f, 12f, 9f)
            moveTo(10f, 14f); lineTo(14.8f, 9.2f); lineTo(14f, 14f); lineTo(9.2f, 14.8f); close()
        }
    }

    val Image: ImageVector by lazy {
        strokeIcon("Image") {
            roundedRect(3f, 4f, 21f, 20f, 3f)
            circle(8.5f, 9.5f, 1.4f)
            moveTo(21f, 16f); lineTo(16f, 11f); lineTo(10f, 17f); lineTo(8f, 15f); lineTo(3f, 20f)
        }
    }

    val Archive: ImageVector by lazy {
        strokeIcon("Archive") {
            moveTo(21f, 8f); lineTo(21f, 20f); lineTo(3f, 20f); lineTo(3f, 8f)
            moveTo(2f, 4f); lineTo(22f, 4f); lineTo(22f, 8f); lineTo(2f, 8f); close()
            moveTo(10f, 12f); lineTo(14f, 12f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            moveTo(4f, 6f); lineTo(7f, 6f)
            moveTo(13f, 6f); lineTo(20f, 6f)
            circle(10f, 6f, 3f)
            moveTo(4f, 12f); lineTo(13f, 12f)
            moveTo(19f, 12f); lineTo(20f, 12f)
            circle(16f, 12f, 3f)
            moveTo(4f, 18f); lineTo(5f, 18f)
            moveTo(11f, 18f); lineTo(20f, 18f)
            circle(8f, 18f, 3f)
        }
    }

    val Mic: ImageVector by lazy {
        strokeIcon("Mic") {
            roundedRect(9f, 2.5f, 15f, 13.5f, 3f)
            moveTo(5f, 10f); arcTo(7f, 7f, 0f, false, false, 19f, 10f)
            moveTo(12f, 17f); lineTo(12f, 21f)
        }
    }

    val Draw: ImageVector by lazy {
        strokeIcon("Draw") {
            moveTo(12f, 20f); lineTo(21f, 20f)
            moveTo(16.5f, 3.5f)
            arcTo(2.12f, 2.12f, 0f, true, true, 19.5f, 6.5f)
            lineTo(7f, 19f); lineTo(3f, 20f); lineTo(4f, 16f); close()
        }
    }

    val Link: ImageVector by lazy {
        strokeIcon("Link") {
            moveTo(10f, 13f)
            arcTo(5f, 5f, 0f, false, false, 17.07f, 13f)
            lineTo(19.9f, 10.17f)
            arcTo(5f, 5f, 0f, false, false, 12.83f, 3.1f)
            lineTo(11f, 4.93f)
            moveTo(14f, 11f)
            arcTo(5f, 5f, 0f, false, false, 6.93f, 11f)
            lineTo(4.1f, 13.83f)
            arcTo(5f, 5f, 0f, true, false, 11.17f, 20.9f)
            lineTo(13f, 19.07f)
        }
    }

    val Location: ImageVector by lazy {
        strokeIcon("Location") {
            moveTo(12f, 21f)
            curveTo(12f, 21f, 6f, 15.67f, 6f, 11f)
            arcTo(6f, 6f, 0f, true, true, 18f, 11f)
            curveTo(18f, 15.67f, 12f, 21f, 12f, 21f)
            close()
            circle(12f, 11f, 2f)
        }
    }

    val Attachment: ImageVector by lazy {
        strokeIcon("Attachment") {
            moveTo(21.44f, 11.05f)
            lineTo(12.25f, 20.24f)
            arcTo(6f, 6f, 0f, false, true, 3.76f, 11.75f)
            lineTo(12.95f, 2.56f)
            arcTo(4f, 4f, 0f, false, true, 18.61f, 8.22f)
            lineTo(9.41f, 17.41f)
            arcTo(2f, 2f, 0f, false, true, 6.59f, 14.59f)
            lineTo(15.07f, 6.1f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check", strokeWidth = 2.4f) {
            moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7.5f)
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            roundedRect(4.5f, 11f, 19.5f, 20f, 2f)
            moveTo(8f, 11f); lineTo(8f, 7.5f)
            arcTo(4f, 4f, 0f, false, true, 16f, 7.5f)
            lineTo(16f, 11f)
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe") {
            circle(12f, 12f, 9f)
            moveTo(3f, 12f); lineTo(21f, 12f)
            moveTo(12f, 3f); arcTo(13f, 13f, 0f, false, true, 12f, 21f)
            moveTo(12f, 3f); arcTo(13f, 13f, 0f, false, false, 12f, 21f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            moveTo(20.5f, 13.3f)
            arcTo(8.5f, 8.5f, 0f, true, true, 10.7f, 3.5f)
            arcTo(6.8f, 6.8f, 0f, false, false, 20.5f, 13.3f)
            close()
        }
    }

    val Play: ImageVector by lazy {
        fillIcon("Play") {
            moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close()
        }
    }

    val Pin: ImageVector by lazy {
        strokeIcon("Pin") {
            moveTo(15f, 4f); lineTo(20f, 9f); lineTo(18f, 11f); lineTo(16.5f, 10f)
            lineTo(13f, 13.5f); lineTo(14f, 17.5f); lineTo(12f, 19.5f); lineTo(8f, 15.5f)
            lineTo(4f, 19.5f)
            moveTo(8f, 15.5f); lineTo(4.5f, 12f); lineTo(6.5f, 10f); lineTo(10.5f, 11f)
            lineTo(14f, 7.5f); lineTo(13f, 6f); close()
        }
    }

    val Expand: ImageVector by lazy {
        strokeIcon("Expand") {
            moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
            moveTo(20f, 4f); lineTo(14f, 10f)
            moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f)
            moveTo(4f, 20f); lineTo(10f, 14f)
        }
    }

    private inline fun strokeIcon(
        name: String,
        strokeWidth: Float = 1.85f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero,
            pathBuilder = block,
        )
    }.build()

    private inline fun fillIcon(
        name: String,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero,
            pathBuilder = block,
        )
    }.build()

    private fun androidx.compose.ui.graphics.vector.PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
    }

    private fun androidx.compose.ui.graphics.vector.PathBuilder.roundedRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        r: Float,
    ) {
        moveTo(left + r, top)
        lineTo(right - r, top)
        arcTo(r, r, 0f, false, true, right, top + r)
        lineTo(right, bottom - r)
        arcTo(r, r, 0f, false, true, right - r, bottom)
        lineTo(left + r, bottom)
        arcTo(r, r, 0f, false, true, left, bottom - r)
        lineTo(left, top + r)
        arcTo(r, r, 0f, false, true, left + r, top)
        close()
    }
}
