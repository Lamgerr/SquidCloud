package live.squidcloud.app.components.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Stroke icons for the Dashboard and Developer API mockups
 * (mobile references/sqc-dashboard.html + sqc-developerapi.html,
 * Lucide paths, 1.6 width). Baked black; tint at call sites.
 */
private fun strokeIcon(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24.0f, viewportHeight = 24.0f
    ).apply {
        paths.forEach { d ->
            addPath(
                PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

val HouseIcon: ImageVector = strokeIcon(
    "HouseIcon",
    "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
    "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
)


private fun fillIcon(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24.0f, viewportHeight = 24.0f
    ).apply {
        paths.forEach { d ->
            addPath(
                PathParser().parsePathString(d).toNodes(),
                fill = SolidColor(Color.Black)
            )
        }
    }.build()

val HouseFillIcon: ImageVector = fillIcon(
    "HouseFillIcon",
    "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"
)

val UsersFillIcon: ImageVector = fillIcon(
    "UsersFillIcon",
    "M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5c-1.66 0-3 1.34-3 3s1.34 3 3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5C6.34 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z"
)

val InboxFillIcon: ImageVector = fillIcon(
    "InboxFillIcon",
    "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 12h-4l-2 3h-2l-2-3H5V5h14v10z"
)

val Trash2FillIcon: ImageVector = fillIcon(
    "Trash2FillIcon",
    "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z"
)

val PlusIcon: ImageVector = strokeIcon(
    "PlusIcon",
    "M5 12h14",
    "M12 5v14"
)

val InfoIcon: ImageVector = strokeIcon(
    "InfoIcon",
    "M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0",
    "M12 16v-4",
    "M12 8h.01"
)

val UsersIcon: ImageVector = strokeIcon(
    "UsersIcon",
    "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2",
    "M16 3.128a4 4 0 0 1 0 7.744",
    "M22 21v-2a4 4 0 0 0-3-3.87",
    "M13 7a4 4 0 1 1-8 0a4 4 0 1 1 8 0"
)

val InboxIcon: ImageVector = strokeIcon(
    "InboxIcon",
    "M22 12h-6l-2 3h-4l-2-3H2",
    "M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11"
)

val Trash2Icon: ImageVector = strokeIcon(
    "Trash2Icon",
    "M10 11v6",
    "M14 11v6",
    "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
    "M3 6h18",
    "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"
)

val MagnetIcon: ImageVector = strokeIcon(
    "MagnetIcon",
    "M6 4v7a6 6 0 0 0 12 0V4",
    "M6 9h4",
    "M14 9h4"
)

val LinkIcon: ImageVector = strokeIcon(
    "LinkIcon",
    "m11 6 1.5-1.5a5 5 0 0 1 8.415 3.51A5 5 0 0 1 19.5 11.5L18 13",
    "m13 18-1.5 1.5a5 5 0 0 1-8.415-3.51A5 5 0 0 1 4.5 12.5L6 11",
    "m9 15 6-6"
)

val FolderIcon: ImageVector = strokeIcon(
    "FolderIcon",
    "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"
)

val FolderPlusIcon: ImageVector = strokeIcon(
    "FolderPlusIcon",
    "M12 10v6",
    "M9 13h6",
    "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"
)

val FolderInputIcon: ImageVector = strokeIcon(
    "FolderInputIcon",
    "M2 13h8",
    "M2 9V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-1",
    "m7 16 3-3-3-3"
)

val SearchIcon: ImageVector = strokeIcon(
    "SearchIcon",
    "m21 21-4.34-4.34",
    "M19 11a8 8 0 1 1-16 0a8 8 0 1 1 16 0"
)

val ArrowUpDownIcon: ImageVector = strokeIcon(
    "ArrowUpDownIcon",
    "m21 16-4 4-4-4",
    "M17 20V4",
    "m3 8 4-4 4 4",
    "M7 4v16"
)

val XIcon: ImageVector = strokeIcon(
    "XIcon",
    "M18 6 6 18",
    "m6 6 12 12"
)

val CircleCheckIcon: ImageVector = strokeIcon(
    "CircleCheckIcon",
    "M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0",
    "m16 9-5.5 5.5L8 12"
)

val UploadIcon: ImageVector = strokeIcon(
    "UploadIcon",
    "M12 3v12",
    "m17 8-5-5-5 5",
    "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"
)

val DownloadIcon: ImageVector = strokeIcon(
    "DownloadIcon",
    "M12 15V3",
    "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
    "m7 10 5 5 5-5"
)

val Share2Icon: ImageVector = strokeIcon(
    "Share2Icon",
    "M15 5a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
    "M3 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
    "M15 19a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
    "M8.59 13.51l6.83 3.98",
    "M15.41 6.51l-6.82 3.98"
)

val MoreVerticalIcon: ImageVector = strokeIcon(
    "MoreVerticalIcon",
    "M12 12h.01",
    "M12 5h.01",
    "M12 19h.01"
)

val PlayIcon: ImageVector = strokeIcon(
    "PlayIcon",
    "M6 3l14 9-14 9V3z"
)

val ActivityIcon: ImageVector = strokeIcon(
    "ActivityIcon",
    "M22 12h-4l-3 9L9 3l-3 9H2"
)

val TerminalIcon: ImageVector = strokeIcon(
    "TerminalIcon",
    "m4 17 6-6-6-6",
    "M12 19h8"
)

val BookOpenIcon: ImageVector = strokeIcon(
    "BookOpenIcon",
    "M12 7v14",
    "M3 18a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h5a4 4 0 0 1 4 4 4 4 0 0 1 4-4h5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-6a3 3 0 0 0-3 3 3 3 0 0 0-3-3z"
)

val CopyIcon: ImageVector = strokeIcon(
    "CopyIcon",
    "M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z",
    "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"
)

val CheckSmallIcon: ImageVector = strokeIcon(
    "CheckSmallIcon",
    "M20 6 9 17l-5-5"
)

val EyeIcon: ImageVector = strokeIcon(
    "EyeIcon",
    "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7z",
    "M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0"
)

val ImageIcon: ImageVector = strokeIcon(
    "ImageIcon",
    "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
    "M11 9a2 2 0 1 1-4 0a2 2 0 1 1 4 0",
    "M21 15l-3.086-3.086a2 2 0 0 0-2.828 0L6 21"
)

val SlidersIcon: ImageVector = strokeIcon(
    "SlidersIcon",
    "M20 7h-9",
    "M14 17H5",
    "M20 17a3 3 0 1 1-6 0a3 3 0 1 1 6 0",
    "M10 7a3 3 0 1 1-6 0a3 3 0 1 1 6 0"
)

val FilmIcon: ImageVector = strokeIcon(
    "FilmIcon",
    "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
    "M7 3v18",
    "M3 7.5h4",
    "M3 12h18",
    "M3 16.5h4",
    "M17 3v18",
    "M17 7.5h4",
    "M17 16.5h4"
)
