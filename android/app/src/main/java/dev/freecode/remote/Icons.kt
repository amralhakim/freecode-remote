package dev.freecode.remote

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

private fun ImageVector.Builder.linePath(width: Float = 1.85f, build: PathBuilder.() -> Unit) {
    path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = build,
    )
}

object UiIcons {
    val Menu = strokeIcon("Menu") {
        linePath {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(4f, 17f); lineTo(14f, 17f)
        }
    }
    val Back = strokeIcon("Back") {
        linePath(2f) {
            moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
        }
    }
    val Close = strokeIcon("Close") {
        linePath {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }
    val Plus = strokeIcon("Plus") {
        linePath {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }
    val ChevronDown = strokeIcon("ChevronDown") {
        linePath(1.75f) {
            moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
        }
    }
    val ChevronRight = strokeIcon("ChevronRight") {
        linePath(1.75f) {
            moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
        }
    }
    val Search = strokeIcon("Search") {
        linePath(1.75f) {
            moveTo(11f, 4f)
            arcToRelative(7f, 7f, 0f, true, true, -0.01f, 0f)
            moveTo(20f, 20f); lineTo(16.2f, 16.2f)
        }
    }
    val ArrowUp = strokeIcon("ArrowUp") {
        linePath(2.2f) {
            moveTo(12f, 19f); lineTo(12f, 5f)
            moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f)
        }
    }
    val ArrowDown = strokeIcon("ArrowDown") {
        linePath(2f) {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(6f, 13f); lineTo(12f, 19f); lineTo(18f, 13f)
        }
    }
    val Copy = strokeIcon("Copy") {
        linePath(1.65f) {
            moveTo(9f, 9f); lineTo(19f, 9f); lineTo(19f, 19f); lineTo(9f, 19f); close()
            moveTo(15f, 9f); lineTo(15f, 5f); lineTo(5f, 5f); lineTo(5f, 15f); lineTo(9f, 15f)
        }
    }
    val Check = strokeIcon("Check") {
        linePath(2.1f) {
            moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f)
        }
    }
    val Terminal = strokeIcon("Terminal") {
        linePath(1.75f) {
            moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 18f); lineTo(4f, 18f); close()
            moveTo(8f, 10f); lineTo(11f, 12.5f); lineTo(8f, 15f)
            moveTo(13f, 15f); lineTo(16f, 15f)
        }
    }
    val Compose = strokeIcon("Compose") {
        linePath(1.75f) {
            moveTo(12f, 20f); lineTo(20f, 20f)
            moveTo(16.5f, 3.5f); lineTo(20.5f, 7.5f); lineTo(8f, 20f); lineTo(4f, 20f); lineTo(4f, 16f); close()
        }
    }
    val Chat = strokeIcon("Chat") {
        linePath(1.65f) {
            moveTo(5f, 6f); lineTo(19f, 6f); lineTo(19f, 16f); lineTo(10f, 16f); lineTo(6f, 19.5f); lineTo(6f, 16f); lineTo(5f, 16f); close()
        }
    }
    val Folder = strokeIcon("Folder") {
        linePath(1.65f) {
            moveTo(3f, 7f); lineTo(9f, 7f); lineTo(11f, 9f); lineTo(21f, 9f); lineTo(21f, 18.5f); lineTo(3f, 18.5f); close()
        }
    }
    val Settings = strokeIcon("Settings") {
        linePath(1.65f) {
            moveTo(12f, 8.5f)
            arcToRelative(3.5f, 3.5f, 0f, true, true, -0.01f, 0f)
            moveTo(12f, 3f); lineTo(12f, 5.2f)
            moveTo(12f, 18.8f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5.2f, 12f)
            moveTo(18.8f, 12f); lineTo(21f, 12f)
            moveTo(5.6f, 5.6f); lineTo(7.2f, 7.2f)
            moveTo(16.8f, 16.8f); lineTo(18.4f, 18.4f)
            moveTo(18.4f, 5.6f); lineTo(16.8f, 7.2f)
            moveTo(7.2f, 16.8f); lineTo(5.6f, 18.4f)
        }
    }
    val Wrench = strokeIcon("Wrench") {
        linePath(1.65f) {
            moveTo(14.7f, 6.3f)
            arcToRelative(4f, 4f, 0f, false, false, -5.3f, 5.3f)
            lineTo(4f, 17f)
            lineTo(7f, 20f)
            lineTo(12.4f, 14.6f)
            arcToRelative(4f, 4f, 0f, false, false, 5.3f, -5.3f)
            lineTo(15f, 12f)
            lineTo(12f, 9f)
            close()
        }
    }
    val Sliders = strokeIcon("Sliders") {
        linePath(1.65f) {
            moveTo(4f, 7f); lineTo(14f, 7f); moveTo(18f, 7f); lineTo(20f, 7f)
            moveTo(4f, 12f); lineTo(8f, 12f); moveTo(12f, 12f); lineTo(20f, 12f)
            moveTo(4f, 17f); lineTo(15f, 17f); moveTo(19f, 17f); lineTo(20f, 17f)
            moveTo(16f, 5f); lineTo(16f, 9f)
            moveTo(10f, 10f); lineTo(10f, 14f)
            moveTo(17f, 15f); lineTo(17f, 19f)
        }
    }
    val Link = strokeIcon("Link") {
        linePath(1.65f) {
            moveTo(10f, 14f); lineTo(14f, 10f)
            moveTo(7.5f, 11.5f); lineTo(5.5f, 13.5f)
            arcToRelative(3.5f, 3.5f, 0f, false, false, 5f, 5f)
            lineTo(12.5f, 16.5f)
            moveTo(16.5f, 12.5f); lineTo(18.5f, 10.5f)
            arcToRelative(3.5f, 3.5f, 0f, false, false, -5f, -5f)
            lineTo(11.5f, 7.5f)
        }
    }
    val Palette = strokeIcon("Palette") {
        linePath(1.65f) {
            moveTo(12f, 3f)
            arcToRelative(9f, 9f, 0f, true, false, 9f, 9f)
            arcToRelative(2.5f, 2.5f, 0f, false, false, -2.5f, -2.5f)
            lineTo(16f, 9.5f)
            arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
            lineTo(14f, 5f)
            arcToRelative(2f, 2f, 0f, false, false, -2f, -2f)
        }
    }
    val QrCode = strokeIcon("QrCode") {
        linePath(1.75f) {
            moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
            moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            moveTo(14f, 14f); lineTo(17f, 14f)
            moveTo(14f, 17f); lineTo(14f, 20f)
            moveTo(17f, 20f); lineTo(20f, 20f); lineTo(20f, 16f)
        }
    }
    val MoreVert = strokeIcon("MoreVert") {
        linePath(2.4f) {
            moveTo(12f, 6f); lineTo(12f, 6.01f)
            moveTo(12f, 12f); lineTo(12f, 12.01f)
            moveTo(12f, 18f); lineTo(12f, 18.01f)
        }
    }
    val Snippets = strokeIcon("Snippets") {
        linePath(1.75f) {
            moveTo(8f, 8f); lineTo(4f, 12f); lineTo(8f, 16f)
            moveTo(16f, 8f); lineTo(20f, 12f); lineTo(16f, 16f)
            moveTo(13.5f, 6f); lineTo(10.5f, 18f)
        }
    }
    val Eye = strokeIcon("Eye") {
        linePath(1.75f) {
            moveTo(2.5f, 12f)
            curveTo(5f, 7.5f, 8.2f, 5.5f, 12f, 5.5f)
            curveTo(15.8f, 5.5f, 19f, 7.5f, 21.5f, 12f)
            curveTo(19f, 16.5f, 15.8f, 18.5f, 12f, 18.5f)
            curveTo(8.2f, 18.5f, 5f, 16.5f, 2.5f, 12f)
            close()
            moveTo(12f, 9.5f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, -0.01f, 0f)
        }
    }
    val EyeOff = strokeIcon("EyeOff") {
        linePath(1.75f) {
            moveTo(4f, 4f); lineTo(20f, 20f)
            moveTo(6.5f, 7.8f)
            curveTo(4.7f, 9f, 3.4f, 10.4f, 2.5f, 12f)
            curveTo(5f, 16.5f, 8.2f, 18.5f, 12f, 18.5f)
            curveTo(13.8f, 18.5f, 15.4f, 18f, 16.8f, 17f)
            moveTo(10.5f, 5.7f)
            curveTo(11f, 5.55f, 11.5f, 5.5f, 12f, 5.5f)
            curveTo(15.8f, 5.5f, 19f, 7.5f, 21.5f, 12f)
            curveTo(20.9f, 13.1f, 20.1f, 14.2f, 19.2f, 15.1f)
        }
    }
    val Refresh = strokeIcon("Refresh") {
        linePath(1.75f) {
            moveTo(19.5f, 12f)
            arcToRelative(7.5f, 7.5f, 0f, true, true, -2.2f, -5.3f)
            moveTo(19.5f, 4.5f); lineTo(19.5f, 8.5f); lineTo(15.5f, 8.5f)
        }
    }
    val AlertCircle = strokeIcon("AlertCircle") {
        linePath(1.75f) {
            moveTo(12f, 3.5f)
            arcToRelative(8.5f, 8.5f, 0f, true, true, -0.01f, 0f)
            moveTo(12f, 8f); lineTo(12f, 12.5f)
            moveTo(12f, 16f); lineTo(12f, 16.01f)
        }
    }
}
