package com.assahtout.tv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight inline 24dp vector paths (Cobalt TV iconography) so the APK drops
 * the multi-megabyte material-icons-extended artifact cleanly.
 */
object TvIcons {
    private val black = SolidColor(Color.Black)

    private inline fun vec(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()

    val Home: ImageVector by lazy {
        vec("Home") {
            path(fill = black) {
                moveTo(10f, 20f); verticalLineTo(14f); horizontalLineTo(14f); verticalLineTo(20f)
                horizontalLineTo(19f); verticalLineTo(12f); horizontalLineTo(22f)
                lineTo(12f, 3f); lineTo(2f, 12f); horizontalLineTo(5f); verticalLineTo(20f); close()
            }
        }
    }

    val Subscriptions: ImageVector by lazy {
        vec("Subscriptions") {
            path(fill = black) {
                moveTo(20f, 8f); horizontalLineTo(4f); verticalLineTo(6f); horizontalLineTo(20f); verticalLineTo(8f); close()
                moveTo(18f, 2f); horizontalLineTo(6f); verticalLineTo(4f); horizontalLineTo(18f); verticalLineTo(2f); close()
                moveTo(22f, 12f); verticalLineTo(20f)
                curveTo(22f, 21.1f, 21.1f, 22f, 20f, 22f)
                horizontalLineTo(4f); curveTo(2.9f, 22f, 2f, 21.1f, 2f, 20f)
                verticalLineTo(12f); curveTo(2f, 10.9f, 2.9f, 10f, 4f, 10f)
                horizontalLineTo(20f); curveTo(21.1f, 10f, 22f, 10.9f, 22f, 12f); close()
                moveTo(16f, 16f); lineTo(10f, 12.73f); verticalLineTo(19.26f); close()
            }
        }
    }

    val Search: ImageVector by lazy {
        vec("Search") {
            path(fill = black) {
                moveTo(15.5f, 14f); horizontalLineToRelative(-0.79f); lineToRelative(-0.28f, -0.27f)
                curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f)
                curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
                reflectiveCurveTo(3f, 5.91f, 3f, 9.5f)
                reflectiveCurveTo(5.91f, 16f, 9.5f, 16f)
                curveToRelative(1.61f, 0f, 3.09f, -0.59f, 4.23f, -1.57f)
                lineToRelative(0.27f, 0.28f); verticalLineToRelative(0.79f)
                lineToRelative(5f, 4.99f); lineTo(20.49f, 19f); lineToRelative(-4.99f, -5f); close()
                moveTo(9.5f, 14f); curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
                reflectiveCurveTo(7.01f, 5f, 9.5f, 5f)
                reflectiveCurveTo(14f, 7.01f, 14f, 9.5f)
                reflectiveCurveTo(11.99f, 14f, 9.5f, 14f); close()
            }
        }
    }

    val Shorts: ImageVector by lazy {
        vec("Shorts") {
            path(fill = black, pathFillType = PathFillType.EvenOdd) {
                moveTo(17.77f, 10.32f)
                curveToRelative(-0.77f, -0.32f, -1.2f, -0.5f, -1.2f, -0.5f)
                lineToRelative(1.43f, -0.74f)
                curveToRelative(1.9f, -0.99f, 2.61f, -3.27f, 1.59f, -5.08f)
                curveToRelative(-1.02f, -1.81f, -3.39f, -2.47f, -5.29f, -1.48f)
                lineTo(6.23f, 6.68f)
                curveTo(4.33f, 7.67f, 3.62f, 9.95f, 4.64f, 11.76f)
                curveToRelative(0.6f, 1.07f, 1.68f, 1.79f, 2.89f, 1.98f)
                lineToRelative(-1.53f, 0.79f)
                curveToRelative(-1.9f, 0.99f, -2.61f, 3.27f, -1.59f, 5.08f)
                curveToRelative(1.02f, 1.81f, 3.39f, 2.47f, 5.29f, 1.48f)
                lineToRelative(8.07f, -4.16f)
                curveToRelative(1.9f, -0.99f, 2.61f, -3.27f, 1.59f, -5.08f)
                curveToRelative(-0.37f, -0.66f, -0.92f, -1.2f, -1.59f, -1.53f); close()
                moveTo(10f, 14.65f); verticalLineTo(9.35f); lineTo(15f, 12f); close()
            }
        }
    }

    val Library: ImageVector by lazy {
        vec("Library") {
            path(fill = black, pathFillType = PathFillType.NonZero) {
                moveTo(4f, 6f); horizontalLineTo(2f); verticalLineTo(20f)
                curveTo(2f, 21.1f, 2.9f, 22f, 4f, 22f)
                horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(4f); verticalLineTo(6f); close()
                moveTo(20f, 2f); horizontalLineTo(8f)
                curveTo(6.9f, 2f, 6f, 2.9f, 6f, 4f)
                verticalLineTo(16f); curveTo(6f, 17.1f, 6.9f, 18f, 8f, 18f)
                horizontalLineTo(20f); curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f)
                verticalLineTo(4f); curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
                moveTo(12f, 14.5f); verticalLineTo(5.5f); lineTo(18f, 10f); close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        vec("Settings") {
            path(fill = black) {
                moveTo(19.14f, 12.94f)
                curveToRelative(0.04f, -0.3f, 0.06f, -0.61f, 0.06f, -0.94f)
                curveToRelative(0f, -0.32f, -0.02f, -0.64f, -0.07f, -0.94f)
                lineToRelative(2.03f, -1.58f); curveToRelative(0.18f, -0.14f, 0.23f, -0.41f, 0.12f, -0.61f)
                lineToRelative(-1.92f, -3.32f); curveToRelative(-0.12f, -0.22f, -0.37f, -0.29f, -0.59f, -0.22f)
                lineToRelative(-2.39f, 0.96f); curveToRelative(-0.5f, -0.38f, -1.03f, -0.7f, -1.62f, -0.94f)
                lineTo(14.4f, 2.81f); curveToRelative(-0.04f, -0.24f, -0.24f, -0.41f, -0.48f, -0.41f)
                horizontalLineToRelative(-3.84f); curveToRelative(-0.24f, 0f, -0.43f, 0.17f, -0.47f, 0.41f)
                lineTo(9.25f, 5.35f); curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f)
                lineTo(5.24f, 5.33f); curveToRelative(-0.22f, -0.08f, -0.47f, 0f, -0.59f, 0.22f)
                lineTo(2.74f, 8.87f); curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f)
                lineToRelative(2.03f, 1.58f); curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12f)
                reflectiveCurveToRelative(0.02f, 0.64f, 0.07f, 0.94f)
                lineToRelative(-2.03f, 1.58f); curveToRelative(-0.18f, 0.14f, -0.23f, 0.41f, -0.12f, 0.61f)
                lineToRelative(1.92f, 3.32f); curveToRelative(0.12f, 0.22f, 0.37f, 0.29f, 0.59f, 0.22f)
                lineToRelative(2.39f, -0.96f); curveToRelative(0.5f, 0.38f, 1.03f, 0.7f, 1.62f, 0.94f)
                lineToRelative(0.36f, 2.54f); curveToRelative(0.05f, 0.24f, 0.24f, 0.41f, 0.48f, 0.41f)
                horizontalLineToRelative(3.84f); curveToRelative(0.24f, 0f, 0.44f, -0.17f, 0.47f, -0.41f)
                lineToRelative(0.36f, -2.54f); curveToRelative(0.59f, -0.24f, 1.13f, -0.56f, 1.62f, -0.94f)
                lineToRelative(2.39f, 0.96f); curveToRelative(0.22f, 0.08f, 0.47f, 0f, 0.59f, -0.22f)
                lineToRelative(1.92f, -3.32f); curveToRelative(0.12f, -0.22f, 0.07f, -0.47f, -0.12f, -0.61f)
                lineTo(19.14f, 12.94f); close()
                moveTo(12f, 15.6f); curveToRelative(-1.98f, 0f, -3.6f, -1.62f, -3.6f, -3.6f)
                reflectiveCurveToRelative(1.62f, -3.6f, 3.6f, -3.6f)
                reflectiveCurveToRelative(3.6f, 1.62f, 3.6f, 3.6f)
                reflectiveCurveToRelative(-1.62f, 3.6f, -3.6f, 3.6f); close()
            }
        }
    }

    val Mic: ImageVector by lazy {
        vec("Mic") {
            path(fill = black) {
                moveTo(12f, 14f); curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f)
                verticalLineTo(5f); curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
                reflectiveCurveTo(9f, 3.34f, 9f, 5f); verticalLineTo(11f)
                curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f); close()
                moveTo(17.3f, 11f); curveToRelative(0f, 3f, -2.54f, 5.1f, -5.3f, 5.1f)
                reflectiveCurveTo(6.7f, 14f, 6.7f, 11f); horizontalLineTo(5f)
                curveToRelative(0f, 3.41f, 2.72f, 6.23f, 6f, 6.72f)
                verticalLineTo(21f); horizontalLineTo(13f); verticalLineTo(17.72f)
                curveToRelative(3.28f, -0.48f, 6f, -3.3f, 6f, -6.72f); horizontalLineTo(17.3f); close()
            }
        }
    }

    val Account: ImageVector by lazy {
        vec("Account") {
            path(fill = black) {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveTo(6.48f, 22f, 12f, 22f)
                reflectiveCurveTo(22f, 17.52f, 22f, 12f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 6f)
                curveToRelative(1.93f, 0f, 3.5f, 1.57f, 3.5f, 3.5f)
                reflectiveCurveTo(13.93f, 13f, 12f, 13f)
                reflectiveCurveTo(8.5f, 11.43f, 8.5f, 9.5f)
                reflectiveCurveTo(10.07f, 6f, 12f, 6f); close()
                moveTo(12f, 20f)
                curveToRelative(-2.03f, 0f, -4.43f, -0.82f, -6.14f, -2.88f)
                curveTo(7.55f, 15.8f, 9.68f, 15f, 12f, 15f)
                reflectiveCurveToRelative(4.45f, 0.8f, 6.14f, 2.12f)
                curveTo(16.43f, 19.18f, 14.03f, 20f, 12f, 20f); close()
            }
        }
    }

    val Play: ImageVector by lazy {
        vec("Play") {
            path(fill = black) {
                moveTo(8f, 5f); verticalLineTo(19f); lineTo(19f, 12f); close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        vec("Pause") {
            path(fill = black) {
                moveTo(6f, 19f); horizontalLineTo(10f); verticalLineTo(5f); horizontalLineTo(6f); close()
                moveTo(14f, 5f); verticalLineTo(19f); horizontalLineTo(18f); verticalLineTo(5f); close()
            }
        }
    }

    val Captions: ImageVector by lazy {
        vec("Captions") {
            path(fill = black) {
                moveTo(19f, 4f); horizontalLineTo(5f)
                curveTo(3.89f, 4f, 3f, 4.9f, 3f, 6f); verticalLineTo(18f)
                curveTo(3f, 19.1f, 3.89f, 20f, 5f, 20f); horizontalLineTo(19f)
                curveTo(20.1f, 20f, 21f, 19.1f, 21f, 18f); verticalLineTo(6f)
                curveTo(21f, 4.9f, 20.1f, 4f, 19f, 4f); close()
                moveTo(11f, 11f); horizontalLineTo(9.5f); verticalLineTo(10.5f); horizontalLineTo(7.5f)
                verticalLineTo(13.5f); horizontalLineTo(9.5f); verticalLineTo(13f); horizontalLineTo(11f)
                verticalLineTo(14f); curveTo(11f, 14.55f, 10.55f, 15f, 10f, 15f); horizontalLineTo(7f)
                curveTo(6.45f, 15f, 6f, 14.55f, 6f, 14f); verticalLineTo(10f)
                curveTo(6f, 9.45f, 6.45f, 9f, 7f, 9f); horizontalLineTo(10f)
                curveTo(10.55f, 9f, 11f, 9.45f, 11f, 10f); close()
                moveTo(18f, 11f); horizontalLineTo(16.5f); verticalLineTo(10.5f); horizontalLineTo(14.5f)
                verticalLineTo(13.5f); horizontalLineTo(16.5f); verticalLineTo(13f); horizontalLineTo(18f)
                verticalLineTo(14f); curveTo(18f, 14.55f, 17.55f, 15f, 17f, 15f); horizontalLineTo(14f)
                curveTo(13.45f, 15f, 13f, 14.55f, 13f, 14f); verticalLineTo(10f)
                curveTo(13f, 9.45f, 13.45f, 9f, 14f, 9f); horizontalLineTo(17f)
                curveTo(17.55f, 9f, 18f, 9.45f, 18f, 10f); close()
            }
        }
    }

    val Tune: ImageVector by lazy {
        vec("Tune") {
            path(fill = black) {
                moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); close()
                moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); close()
                moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f)
                horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); close()
                moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f)
                horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); close()
                moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); close()
                moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f)
                verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); close()
            }
        }
    }

    val Speed: ImageVector by lazy {
        vec("Speed") {
            path(fill = black) {
                moveTo(20.38f, 8.57f); lineToRelative(-1.23f, 1.85f)
                curveToRelative(0.55f, 1.38f, 0.45f, 2.95f, -0.35f, 4.25f)
                curveToRelative(-0.8f, 1.3f, -2.18f, 2.13f, -3.72f, 2.27f)
                lineTo(8.92f, 16.94f)
                curveToRelative(-1.54f, -0.14f, -2.92f, -0.97f, -3.72f, -2.27f)
                curveToRelative(-0.8f, -1.3f, -0.9f, -2.87f, -0.35f, -4.25f)
                curveToRelative(0.71f, -1.78f, 2.24f, -3.11f, 4.13f, -3.57f)
                curveToRelative(1.89f, -0.46f, 3.89f, -0.02f, 5.4f, 1.19f)
                lineToRelative(1.57f, -1.57f)
                curveTo(13.86f, 4.78f, 10.9f, 4.16f, 8.17f, 4.92f)
                curveTo(5.43f, 5.68f, 3.25f, 7.72f, 2.35f, 10.4f)
                curveToRelative(-0.9f, 2.68f, -0.42f, 5.63f, 1.29f, 7.89f)
                curveToRelative(0.58f, 0.77f, 1.48f, 1.22f, 2.45f, 1.22f)
                horizontalLineToRelative(11.82f)
                curveToRelative(0.97f, 0f, 1.87f, -0.45f, 2.45f, -1.22f)
                curveToRelative(1.66f, -2.19f, 2.16f, -5.06f, 1.36f, -7.7f); close()
                moveTo(10.59f, 15.41f); curveToRelative(0.78f, 0.78f, 2.05f, 0.78f, 2.83f, 0f)
                lineToRelative(5.66f, -8.49f); lineToRelative(-8.49f, 5.66f)
                curveToRelative(-0.78f, 0.78f, -0.78f, 2.05f, 0f, 2.83f); close()
            }
        }
    }

    val Bolt: ImageVector by lazy {
        vec("Bolt") {
            path(fill = black) {
                moveTo(11f, 21f); horizontalLineTo(10f); lineTo(11f, 14f); horizontalLineTo(7.5f)
                curveTo(6.92f, 14f, 6.67f, 13.3f, 7f, 12.8f)
                lineTo(13f, 3f); horizontalLineTo(14f); lineTo(13f, 10f); horizontalLineTo(16.5f)
                curveTo(17.1f, 10f, 17.34f, 10.7f, 17f, 11.2f); close()
            }
        }
    }

    val Headphones: ImageVector by lazy {
        vec("Headphones") {
            path(fill = black) {
                moveTo(12f, 3f); curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f); verticalLineTo(19f)
                curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f); horizontalLineTo(9f); verticalLineTo(13f)
                horizontalLineTo(5f); verticalLineTo(12f); curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f)
                reflectiveCurveTo(19f, 8.13f, 19f, 12f); verticalLineTo(13f); horizontalLineTo(15f)
                verticalLineTo(21f); horizontalLineTo(19f); curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f)
                verticalLineTo(12f); curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f); close()
            }
        }
    }

    val SkipSilence: ImageVector by lazy {
        vec("SkipSilence") {
            path(fill = black) {
                moveTo(4f, 18f); lineTo(12.5f, 12f); lineTo(4f, 6f); verticalLineTo(18f); close()
                moveTo(13f, 6f); verticalLineTo(18f); lineTo(21.5f, 12f); lineTo(13f, 6f); close()
            }
        }
    }

    val ThumbUp: ImageVector by lazy {
        vec("ThumbUp") {
            path(fill = black) {
                moveTo(1f, 21f); horizontalLineTo(5f); verticalLineTo(9f); horizontalLineTo(1f); close()
                moveTo(23f, 10f); curveTo(23f, 8.9f, 22.1f, 8f, 21f, 8f); horizontalLineTo(14.69f)
                lineTo(15.64f, 3.43f); lineTo(15.67f, 3.11f); curveTo(15.67f, 2.7f, 15.5f, 2.32f, 15.23f, 2.05f)
                lineTo(14.17f, 1f); lineTo(7.59f, 7.59f); curveTo(7.22f, 7.95f, 7f, 8.45f, 7f, 9f)
                verticalLineTo(19f); curveTo(7f, 20.1f, 7.9f, 21f, 9f, 21f); horizontalLineTo(18f)
                curveTo(18.83f, 21f, 19.54f, 20.5f, 19.84f, 19.78f)
                lineTo(22.86f, 12.73f); curveTo(22.95f, 12.5f, 23f, 12.26f, 23f, 12f); close()
            }
        }
    }

    val ThumbDown: ImageVector by lazy {
        vec("ThumbDown") {
            path(fill = black) {
                moveTo(15f, 3f); horizontalLineTo(6f); curveTo(5.17f, 3f, 4.46f, 3.5f, 4.16f, 4.22f)
                lineTo(1.14f, 11.27f); curveTo(1.05f, 11.5f, 1f, 11.74f, 1f, 12f); verticalLineTo(14f)
                curveTo(1f, 15.1f, 1.9f, 16f, 3f, 16f); horizontalLineTo(9.31f); lineTo(8.36f, 20.57f)
                lineTo(8.33f, 20.89f); curveTo(8.33f, 21.3f, 8.5f, 21.68f, 8.77f, 21.95f)
                lineTo(9.83f, 23f); lineTo(16.41f, 16.41f); curveTo(16.78f, 16.05f, 17f, 15.55f, 17f, 15f)
                verticalLineTo(5f); curveTo(17f, 3.9f, 16.1f, 3f, 15f, 3f); close()
                moveTo(19f, 3f); verticalLineTo(15f); horizontalLineTo(23f); verticalLineTo(3f); close()
            }
        }
    }

    val Lyrics: ImageVector by lazy {
        vec("Lyrics") {
            path(fill = black) {
                moveTo(12f, 3f); verticalLineTo(13.55f)
                curveToRelative(-0.59f, -0.34f, -1.27f, -0.55f, -2f, -0.55f)
                curveToRelative(-2.21f, 0f, -4f, 1.79f, -4f, 4f)
                reflectiveCurveToRelative(1.79f, 4f, 4f, 4f)
                reflectiveCurveToRelative(4f, -1.79f, 4f, -4f)
                verticalLineTo(7f); horizontalLineTo(18f); verticalLineTo(3f); close()
            }
        }
    }

    val Bedtime: ImageVector by lazy {
        vec("Bedtime") {
            path(fill = black) {
                moveTo(12.34f, 2.02f)
                curveToRelative(-0.98f, -0.02f, -1.97f, 0.14f, -2.93f, 0.49f)
                curveTo(5.65f, 3.9f, 3.0f, 7.64f, 3.0f, 12.0f)
                curveToRelative(0f, 5.52f, 4.48f, 10f, 10f, 10f)
                curveToRelative(4.11f, 0f, 7.64f, -2.49f, 9.18f, -6.04f)
                curveToRelative(0.24f, -0.55f, -0.22f, -1.16f, -0.81f, -1.04f)
                curveToRelative(-0.77f, 0.15f, -1.58f, 0.21f, -2.41f, 0.15f)
                curveToRelative(-4.2f, -0.31f, -7.54f, -3.77f, -7.65f, -7.98f)
                curveToRelative(-0.05f, -1.78f, 0.48f, -3.44f, 1.43f, -4.81f)
                curveToRelative(0.28f, -0.4f, 0.02f, -0.96f, -0.4f, -1.26f); close()
            }
        }
    }

    val Backspace: ImageVector by lazy {
        vec("Backspace") {
            path(fill = black) {
                moveTo(22f, 3f); horizontalLineTo(7f); curveTo(6.31f, 3f, 5.77f, 3.35f, 5.41f, 3.88f)
                lineTo(0f, 12f); lineTo(5.41f, 20.11f); curveTo(5.77f, 20.64f, 6.31f, 21f, 7f, 21f)
                horizontalLineTo(22f); curveTo(23.1f, 21f, 24f, 20.1f, 24f, 19f); verticalLineTo(5f)
                curveTo(24f, 3.9f, 23.1f, 3f, 22f, 3f); close()
                moveTo(19f, 15.59f); lineTo(17.59f, 17f); lineTo(14f, 13.41f); lineTo(10.41f, 17f)
                lineTo(9f, 15.59f); lineTo(12.59f, 12f); lineTo(9f, 8.41f); lineTo(10.41f, 7f)
                lineTo(14f, 10.59f); lineTo(17.59f, 7f); lineTo(19f, 8.41f); lineTo(15.41f, 12f); close()
            }
        }
    }

    val Music: ImageVector by lazy {
        vec("Music") {
            path(fill = black) {
                moveTo(12f, 3f); verticalLineTo(13.55f)
                curveToRelative(-0.59f, -0.34f, -1.27f, -0.55f, -2f, -0.55f)
                curveToRelative(-2.21f, 0f, -4f, 1.79f, -4f, 4f)
                reflectiveCurveToRelative(1.79f, 4f, 4f, 4f)
                reflectiveCurveToRelative(4f, -1.79f, 4f, -4f)
                verticalLineTo(7f); horizontalLineTo(18f); verticalLineTo(3f); close()
            }
        }
    }

    val Gaming: ImageVector by lazy {
        vec("Gaming") {
            path(fill = black) {
                moveTo(21.58f, 16.09f)
                lineToRelative(-1.09f, -7.66f)
                curveTo(20.21f, 6.46f, 18.52f, 5f, 16.53f, 5f)
                horizontalLineTo(7.47f)
                curveTo(5.48f, 5f, 3.79f, 6.46f, 3.51f, 8.43f)
                lineToRelative(-1.09f, 7.66f)
                curveTo(2.2f, 17.63f, 3.39f, 19f, 4.94f, 19f)
                horizontalLineTo(4.94f)
                curveToRelative(0.68f, 0f, 1.32f, -0.27f, 1.8f, -0.75f)
                lineTo(9f, 16f)
                horizontalLineToRelative(6f)
                lineToRelative(2.25f, 2.25f)
                curveToRelative(0.48f, 0.48f, 1.13f, 0.75f, 1.8f, 0.75f)
                curveTo(20.61f, 19f, 21.8f, 17.63f, 21.58f, 16.09f); close()
                moveTo(11f, 11f); horizontalLineTo(9f); verticalLineTo(13f); horizontalLineTo(8f); verticalLineTo(11f)
                horizontalLineTo(6f); verticalLineTo(10f); horizontalLineTo(8f); verticalLineTo(8f); horizontalLineTo(9f)
                verticalLineTo(10f); horizontalLineTo(11f); verticalLineTo(11f); close()
                moveTo(15f, 10f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close()
                moveTo(17f, 13f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close()
            }
        }
    }

    val Info: ImageVector by lazy {
        vec("Info") {
            path(fill = black) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveTo(6.48f, 22f, 12f, 22f)
                reflectiveCurveTo(22f, 17.52f, 22f, 12f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(13f, 17f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(13f); verticalLineTo(17f); close()
                moveTo(13f, 9f); horizontalLineTo(11f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(9f); close()
            }
        }
    }
}
