package live.squidcloud.app.components.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Settings icon set — stroke paths verbatim from
 * mobile references/sqc-settings-v6.html (Lucide-style, 1.6 width).
 * Baked black; tint at call sites with ColorFilter.tint.
 */

/** chevron-left — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val ChevronLeftIcon: ImageVector = ImageVector.Builder(
    name = "ChevronLeftIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""m15 18-6-6 6-6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** chevron-right — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val ChevronRightIcon: ImageVector = ImageVector.Builder(
    name = "ChevronRightIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""m9 18 6-6-6-6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** user-round — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val UserRoundIcon: ImageVector = ImageVector.Builder(
    name = "UserRoundIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M20 21a8 8 0 0 0-16 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M7 8a5 5 0 1 0 10 0a5 5 0 1 0 -10 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** shield-check — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val ShieldCheckIcon: ImageVector = ImageVector.Builder(
    name = "ShieldCheckIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m9 12 2 2 4-4""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** bell — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val BellIcon: ImageVector = ImageVector.Builder(
    name = "BellIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M10.268 21a2 2 0 0 0 3.464 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** rotate-ccw — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val RotateCcwIcon: ImageVector = ImageVector.Builder(
    name = "RotateCcwIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M3 3v5h5""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** lock-keyhole — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val LockKeyholeIcon: ImageVector = ImageVector.Builder(
    name = "LockKeyholeIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M7 10V7a5 5 0 0 1 10 0v3""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M5 10H19A2 2 0 0 1 21 12V20A2 2 0 0 1 19 22H5A2 2 0 0 1 3 20V12A2 2 0 0 1 5 10Z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M11 16a1 1 0 1 0 2 0a1 1 0 1 0 -2 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** lock-keyhole-open — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val LockKeyholeOpenIcon: ImageVector = ImageVector.Builder(
    name = "LockKeyholeOpenIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M7 10V7a5 5 0 0 1 9.33-2.5""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M5 10H19A2 2 0 0 1 21 12V20A2 2 0 0 1 19 22H5A2 2 0 0 1 3 20V12A2 2 0 0 1 5 10Z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M11 16a1 1 0 1 0 2 0a1 1 0 1 0 -2 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** key-round — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val KeyRoundIcon: ImageVector = ImageVector.Builder(
    name = "KeyRoundIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M2.586 17.414A2 2 0 0 0 2 18.828V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h1a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h.172a2 2 0 0 0 1.414-.586l.814-.814a6.5 6.5 0 1 0-4-4z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M16 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** fingerprint — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val FingerprintIcon: ImageVector = ImageVector.Builder(
    name = "FingerprintIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M14 13.12c0 2.38 0 6.38-1 8.88""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M17.29 21.02c.12-.6.43-2.3.5-3.02""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M2 12a10 10 0 0 1 18-6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M2 16h.01""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M21.8 16c.2-2 .131-5.354 0-6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M8.65 22c.21-.66.45-1.32.57-2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M9 6.8a6 6 0 0 1 9 5.2v2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** scan-face — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val ScanFaceIcon: ImageVector = ImageVector.Builder(
    name = "ScanFaceIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M3 7V5a2 2 0 0 1 2-2h2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M17 3h2a2 2 0 0 1 2 2v2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M21 17v2a2 2 0 0 1-2 2h-2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M7 21H5a2 2 0 0 1-2-2v-2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M8 14s1.5 2 4 2 4-2 4-2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M9 9h.01""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M15 9h.01""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** smartphone — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val SmartphoneIcon: ImageVector = ImageVector.Builder(
    name = "SmartphoneIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M12 18h.01""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M8 2H16A2 2 0 0 1 18 4V20A2 2 0 0 1 16 22H8A2 2 0 0 1 6 20V4A2 2 0 0 1 8 2Z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** mail — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val MailIcon: ImageVector = ImageVector.Builder(
    name = "MailIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""m22 7-8.991 5.727a2 2 0 0 1-2.009 0L2 7""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M4 4H20A2 2 0 0 1 22 6V18A2 2 0 0 1 20 20H4A2 2 0 0 1 2 18V6A2 2 0 0 1 4 4Z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** bell-ring — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val BellRingIcon: ImageVector = ImageVector.Builder(
    name = "BellRingIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M10.268 21a2 2 0 0 0 3.464 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M22 8c0-2.3-.8-4.3-2-6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M4 2C2.8 3.7 2 5.7 2 8""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** mail-x — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val MailXIcon: ImageVector = ImageVector.Builder(
    name = "MailXIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M22 12.532V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h8.792""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m22 7-8.991 5.727a2 2 0 0 1-2.009 0L2 7""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m16.5 16.5 5 5""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m21.5 16.5-5 5""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** life-buoy — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val LifeBuoyIcon: ImageVector = ImageVector.Builder(
    name = "LifeBuoyIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""m4.93 4.93 4.24 4.24""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m14.83 9.17 4.24-4.24""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m14.83 14.83 4.24 4.24""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m9.17 14.83-4.24 4.24""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** credit-card — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val CreditCardIcon: ImageVector = ImageVector.Builder(
    name = "CreditCardIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M6 14h2""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M4 5H20A2 2 0 0 1 22 7V17A2 2 0 0 1 20 19H4A2 2 0 0 1 2 17V7A2 2 0 0 1 4 5Z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M2 10L22 10""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** external-link — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val ExternalLinkIcon: ImageVector = ImageVector.Builder(
    name = "ExternalLinkIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M15 3h6v6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M10 14 21 3""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** hard-drive — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val HardDriveIcon: ImageVector = ImageVector.Builder(
    name = "HardDriveIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M10 16h.01""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M2.212 11.577a2 2 0 0 0-.212.896V18a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-5.527a2 2 0 0 0-.212-.896L18.55 5.11A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M21.946 12.013H2.054""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M6 16h.01""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** code — stroke path data verbatim from mobile references/sqc-settings-v6.html. */
val CodeIcon: ImageVector = ImageVector.Builder(
    name = "CodeIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""m16 18 6-6-6-6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""m8 6-6 6 6 6""").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()
