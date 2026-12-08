package me.weishu.kernelsu.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Android head outline icon, ported from XMillet `ui/component/XMilletIcons.kt`
 * (univers629/XMillet, commit 755ceeeb): half-circle head, two 30° antennas and two eyes drawn with
 * a 1.5dp round stroke on a 24dp viewport.
 */
val AndroidHeadIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AndroidHead",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.8f, 17.2f)
            arcTo(
                horizontalEllipseRadius = 8.2f,
                verticalEllipseRadius = 8.2f,
                theta = 0f,
                isMoreThanHalf = false,
                isPositiveArc = true,
                x1 = 20.2f,
                y1 = 17.2f,
            )
            close()
            moveTo(7.9f, 10.1f)
            lineTo(6.2f, 7.15f)
            moveTo(16.1f, 10.1f)
            lineTo(17.8f, 7.15f)
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.75f, 13.8f)
            arcTo(0.95f, 0.95f, 0f, true, true, 7.85f, 13.8f)
            arcTo(0.95f, 0.95f, 0f, true, true, 9.75f, 13.8f)
            close()
            moveTo(16.15f, 13.8f)
            arcTo(0.95f, 0.95f, 0f, true, true, 14.25f, 13.8f)
            arcTo(0.95f, 0.95f, 0f, true, true, 16.15f, 13.8f)
            close()
        }
    }.build()
}
