package com.command.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight Material-style 24dp vector icons for the 11 glyphs that would otherwise
 * pull in the multi-megabyte `material-icons-extended` artifact.
 */
object CommandIcons {
    val CalendarMonth: ImageVector by lazy {
        materialIcon("CalendarMonth") {
            moveTo(19f, 4f); horizontalLineTo(18f); verticalLineTo(2f); horizontalLineTo(16f); verticalLineTo(4f)
            horizontalLineTo(8f); verticalLineTo(2f); horizontalLineTo(6f); verticalLineTo(4f); horizontalLineTo(5f)
            curveTo(3.89f, 4f, 3.01f, 4.9f, 3.01f, 6f); lineTo(3f, 20f); curveTo(3f, 21.1f, 3.89f, 22f, 5f, 22f)
            horizontalLineTo(19f); curveTo(20.1f, 22f, 21f, 21.1f, 21f, 20f); verticalLineTo(6f)
            curveTo(21f, 4.9f, 20.1f, 4f, 19f, 4f); close()
            moveTo(19f, 20f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineTo(19f); verticalLineTo(20f); close()
            moveTo(9f, 14f); horizontalLineTo(7f); verticalLineTo(12f); horizontalLineTo(9f); verticalLineTo(14f); close()
            moveTo(13f, 14f); horizontalLineTo(11f); verticalLineTo(12f); horizontalLineTo(13f); verticalLineTo(14f); close()
            moveTo(17f, 14f); horizontalLineTo(15f); verticalLineTo(12f); horizontalLineTo(17f); verticalLineTo(14f); close()
            moveTo(9f, 18f); horizontalLineTo(7f); verticalLineTo(16f); horizontalLineTo(9f); verticalLineTo(18f); close()
            moveTo(13f, 18f); horizontalLineTo(11f); verticalLineTo(16f); horizontalLineTo(13f); verticalLineTo(18f); close()
            moveTo(17f, 18f); horizontalLineTo(15f); verticalLineTo(16f); horizontalLineTo(17f); verticalLineTo(18f); close()
        }
    }

    val CameraAlt: ImageVector by lazy {
        materialIcon("CameraAlt") {
            moveTo(12f, 12f); moveToRelative(-3.2f, 0f)
            arcTo(3.2f, 3.2f, 0f, true, true, 15.2f, 12f)
            arcTo(3.2f, 3.2f, 0f, true, true, 8.8f, 12f)
            moveTo(9f, 2f); lineTo(7.17f, 4f); horizontalLineTo(4f); curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineTo(18f); curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(6f)
            curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); horizontalLineTo(16.83f); lineTo(15f, 2f); horizontalLineTo(9f); close()
            moveTo(12f, 17f); curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f); curveTo(7f, 9.24f, 9.24f, 7f, 12f, 7f)
            curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f); curveTo(17f, 14.76f, 14.76f, 17f, 12f, 17f); close()
        }
    }

    val ContentCopy: ImageVector by lazy {
        materialIcon("ContentCopy") {
            moveTo(16f, 1f); horizontalLineTo(4f); curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineTo(17f)
            horizontalLineTo(4f); verticalLineTo(3f); horizontalLineTo(16f); verticalLineTo(1f); close()
            moveTo(19f, 5f); horizontalLineTo(8f); curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(19f); curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
            verticalLineTo(7f); curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
            moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineTo(19f); verticalLineTo(21f); close()
        }
    }

    val GraphicEq: ImageVector by lazy {
        materialIcon("GraphicEq") {
            moveTo(7f, 18f); horizontalLineTo(9f); verticalLineTo(6f); horizontalLineTo(7f); verticalLineTo(18f); close()
            moveTo(11f, 22f); horizontalLineTo(13f); verticalLineTo(2f); horizontalLineTo(11f); verticalLineTo(22f); close()
            moveTo(3f, 14f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineTo(3f); verticalLineTo(14f); close()
            moveTo(15f, 18f); horizontalLineTo(17f); verticalLineTo(6f); horizontalLineTo(15f); verticalLineTo(18f); close()
            moveTo(19f, 10f); verticalLineTo(14f); horizontalLineTo(21f); verticalLineTo(10f); horizontalLineTo(19f); close()
        }
    }

    val HourglassTop: ImageVector by lazy {
        materialIcon("HourglassTop") {
            moveTo(6f, 2f); lineTo(6f, 8f); lineTo(6f, 8f); lineTo(10f, 12f); lineTo(6f, 16f); lineTo(6f, 22f)
            horizontalLineTo(18f); verticalLineTo(16f); lineTo(14f, 12f); lineTo(18f, 8f); verticalLineTo(2f); horizontalLineTo(6f); close()
            moveTo(16f, 16.5f); verticalLineTo(20f); horizontalLineTo(8f); verticalLineTo(16.5f); lineTo(12f, 12.5f); lineTo(16f, 16.5f); close()
        }
    }

    val LockOpen: ImageVector by lazy {
        materialIcon("LockOpen") {
            moveTo(12f, 17f); curveTo(13.1f, 17f, 14f, 16.1f, 14f, 15f); curveTo(14f, 13.9f, 13.1f, 13f, 12f, 13f)
            curveTo(10.9f, 13f, 10f, 13.9f, 10f, 15f); curveTo(10f, 16.1f, 10.9f, 17f, 12f, 17f); close()
            moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f); curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f)
            curveTo(9.24f, 1f, 7f, 3.24f, 7f, 6f); horizontalLineTo(8.9f); curveTo(8.9f, 4.29f, 10.29f, 2.9f, 12f, 2.9f)
            curveTo(13.71f, 2.9f, 15.1f, 4.29f, 15.1f, 6f); verticalLineTo(8f); horizontalLineTo(6f)
            curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f); verticalLineTo(20f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
            horizontalLineTo(18f); curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f)
            curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
            moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(10f); horizontalLineTo(18f); verticalLineTo(20f); close()
        }
    }

    val Mic: ImageVector by lazy {
        materialIcon("Mic") {
            moveTo(12f, 14f); curveTo(13.66f, 14f, 14.99f, 12.66f, 14.99f, 11f); lineTo(15f, 5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f); curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f); verticalLineTo(11f)
            curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f); close()
            moveTo(17.3f, 11f); curveTo(17.3f, 14f, 14.76f, 16.1f, 12f, 16.1f); curveTo(9.24f, 16.1f, 6.7f, 14f, 6.7f, 11f)
            horizontalLineTo(5f); curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f); verticalLineTo(21f); horizontalLineTo(13f)
            verticalLineTo(17.72f); curveTo(16.28f, 17.24f, 19f, 14.42f, 19f, 11f); horizontalLineTo(17.3f); close()
        }
    }

    val Schedule: ImageVector by lazy {
        materialIcon("Schedule") {
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); curveTo(2f, 17.52f, 6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); curveTo(22f, 6.48f, 17.52f, 2f, 11.99f, 2f); close()
            moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f); curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
            curveTo(16.42f, 4f, 20f, 7.58f, 20f, 12f); curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
            moveTo(12.5f, 7f); horizontalLineTo(11f); verticalLineTo(13f); lineTo(16.25f, 16.15f)
            lineTo(17f, 14.92f); lineTo(12.5f, 12.25f); verticalLineTo(7f); close()
        }
    }

    val Security: ImageVector by lazy {
        materialIcon("Security") {
            moveTo(12f, 1f); lineTo(3f, 5f); verticalLineTo(11f); curveTo(3f, 16.55f, 6.84f, 21.74f, 12f, 23f)
            curveTo(17.16f, 21.74f, 21f, 16.55f, 21f, 11f); verticalLineTo(5f); lineTo(12f, 1f); close()
            moveTo(12f, 11.99f); horizontalLineTo(19f); curveTo(18.47f, 16.11f, 15.72f, 19.78f, 12f, 20.93f)
            verticalLineTo(12f); horizontalLineTo(5f); verticalLineTo(6.3f); lineTo(12f, 3.19f); verticalLineTo(11.99f); close()
        }
    }

    val Stop: ImageVector by lazy {
        materialIcon("Stop") {
            moveTo(6f, 6f); horizontalLineTo(18f); verticalLineTo(18f); horizontalLineTo(6f); close()
        }
    }

    val Sync: ImageVector by lazy {
        materialIcon("Sync") {
            moveTo(12f, 4f); verticalLineTo(1f); lineTo(8f, 5f); lineTo(12f, 9f); verticalLineTo(6f)
            curveTo(15.31f, 6f, 18f, 8.69f, 18f, 12f); curveTo(18f, 13.01f, 17.75f, 13.97f, 17.3f, 14.8f)
            lineTo(18.76f, 16.26f); curveTo(19.54f, 15.03f, 20f, 13.57f, 20f, 12f)
            curveTo(20f, 7.58f, 16.42f, 4f, 12f, 4f); close()
            moveTo(12f, 18f); curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
            curveTo(6f, 10.99f, 6.25f, 10.03f, 6.7f, 9.2f); lineTo(5.24f, 7.74f)
            curveTo(4.46f, 8.97f, 4f, 10.43f, 4f, 12f); curveTo(4f, 16.42f, 7.58f, 20f, 12f, 20f)
            verticalLineTo(23f); lineTo(16f, 19f); lineTo(12f, 15f); verticalLineTo(18f); close()
        }
    }

    val VolumeUp: ImageVector by lazy {
        materialIcon("VolumeUp", autoMirror = true) {
            moveTo(3f, 9f); verticalLineTo(15f); horizontalLineTo(7f); lineTo(12f, 20f); verticalLineTo(4f)
            lineTo(7f, 9f); horizontalLineTo(3f); close()
            moveTo(16.5f, 12f); curveTo(16.5f, 10.23f, 15.48f, 8.71f, 14f, 7.97f); verticalLineTo(16.02f)
            curveTo(15.48f, 15.29f, 16.5f, 13.77f, 16.5f, 12f); close()
            moveTo(14f, 3.23f); verticalLineTo(5.29f); curveTo(16.89f, 6.15f, 19f, 8.83f, 19f, 12f)
            curveTo(19f, 15.17f, 16.89f, 17.85f, 14f, 18.71f); verticalLineTo(20.77f)
            curveTo(18.01f, 19.86f, 21f, 16.28f, 21f, 12f); curveTo(21f, 7.72f, 18.01f, 4.14f, 14f, 3.23f); close()
        }
    }

    private inline fun materialIcon(
        name: String,
        autoMirror: Boolean = false,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).path(
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.NonZero,
        pathBuilder = block,
    ).build()
}
