package live.squidcloud.app.components.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Player/PDF glyphs (Lucide geometry, 1.7 stroke) kept out of AppIcons. */
private fun previewIcon(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24.0f, viewportHeight = 24.0f
    ).apply {
        paths.forEach { d ->
            addPath(
                PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

val PauseIcon: ImageVector = previewIcon(
    "PauseIcon",
    "M9 5H6.5A1.5 1.5 0 0 0 5 6.5v11A1.5 1.5 0 0 0 6.5 19H9a1.5 1.5 0 0 0 1.5-1.5v-11A1.5 1.5 0 0 0 9 5Z",
    "M17.5 5H15a1.5 1.5 0 0 0-1.5 1.5v11A1.5 1.5 0 0 0 15 19h2.5a1.5 1.5 0 0 0 1.5-1.5v-11A1.5 1.5 0 0 0 17.5 5Z"
)

val Rewind10Icon: ImageVector = previewIcon(
    "Rewind10Icon",
    "M3 12a9 9 0 1 0 2.6-6.4L3 8",
    "M3 3v5h5",
    "M9.5 15.5v-3.2l-1.2.8"
)

val Forward10Icon: ImageVector = previewIcon(
    "Forward10Icon",
    "M21 12a9 9 0 1 1-2.6-6.4L21 8",
    "M21 3v5h-5",
    "M10.5 15.5v-3.2l-1.2.8"
)

val VolumeIcon: ImageVector = previewIcon(
    "VolumeIcon",
    "M11 5 6 9H2v6h4l5 4z",
    "M15.5 8.5a5 5 0 0 1 0 7",
    "M18.5 5.5a9 9 0 0 1 0 13"
)

val VolumeXIcon: ImageVector = previewIcon(
    "VolumeXIcon",
    "M11 5 6 9H2v6h4l5 4z",
    "m16 9 5 6",
    "m21 9-5 6"
)

val RotateCwIcon: ImageVector = previewIcon(
    "RotateCwIcon",
    "M21 12a9 9 0 1 1-3-6.7L21 8",
    "M21 3v5h-5"
)

val ZoomInIcon: ImageVector = previewIcon(
    "ZoomInIcon",
    "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16Z",
    "m21 21-4.3-4.3",
    "M11 8v6",
    "M8 11h6"
)

val ZoomOutIcon: ImageVector = previewIcon(
    "ZoomOutIcon",
    "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16Z",
    "m21 21-4.3-4.3",
    "M8 11h6"
)

val GaugeIcon: ImageVector = previewIcon(
    "GaugeIcon",
    "M4 17a8 8 0 1 1 16 0",
    "m12 17 4-5"
)

val MaximizeIcon: ImageVector = previewIcon(
    "MaximizeIcon",
    "M9 4H4v5",
    "M15 4h5v5",
    "M9 20H4v-5",
    "M15 20h5v-5"
)

val MinimizeIcon: ImageVector = previewIcon(
    "MinimizeIcon",
    "M4 9h5V4",
    "M20 9h-5V4",
    "M4 15h5v5",
    "M20 15h-5v5"
)

val FitWidthIcon: ImageVector = previewIcon(
    "FitWidthIcon",
    "M4 7v10",
    "M20 7v10",
    "M8 12h8",
    "m10 9-3 3 3 3",
    "m14 9 3 3-3 3"
)
