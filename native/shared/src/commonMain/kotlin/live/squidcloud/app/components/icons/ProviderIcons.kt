package live.squidcloud.app.components.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Brand/glyph vectors built with PathParser from the exact SVG path data
 * in mobile references (authpage.html ICONS + the onboarding fingerprint/
 * key/check strokes). CMP 1.7 ImageVector.Builder.addPath takes
 * List<PathNode>, hence the parser (the PathDataBuilder DSL overload is
 * not in ui/ui-graphics).
 */

/** GitHub brand mark — path data verbatim from mobile references/authpage.html. */
val GitHubIcon: ImageVector = ImageVector.Builder(
    name = "GitHubIcon", defaultWidth = 24.dp, defaultHeight = 23.4375.dp,
    viewportWidth = 256.0f, viewportHeight = 250.0f
).apply {
    addPath(PathParser().parsePathString("""M128.001 0C57.317 0 0 57.307 0 128.001c0 56.554 36.676 104.535 87.535 121.46c6.397 1.185 8.746-2.777 8.746-6.158c0-3.052-.12-13.135-.174-23.83c-35.61 7.742-43.124-15.103-43.124-15.103c-5.823-14.795-14.213-18.73-14.213-18.73c-11.613-7.944.876-7.78.876-7.78c12.853.902 19.621 13.19 19.621 13.19c11.417 19.568 29.945 13.911 37.249 10.64c1.149-8.272 4.466-13.92 8.127-17.116c-28.431-3.236-58.318-14.212-58.318-63.258c0-13.975 5-25.394 13.188-34.358c-1.329-3.224-5.71-16.242 1.24-33.874c0 0 10.749-3.44 35.21 13.121c10.21-2.836 21.16-4.258 32.038-4.307c10.878.049 21.837 1.47 32.066 4.307c24.431-16.56 35.165-13.12 35.165-13.12c6.967 17.63 2.584 30.65 1.255 33.873c8.207 8.964 13.173 20.383 13.173 34.358c0 49.163-29.944 59.988-58.447 63.157c4.591 3.972 8.682 11.762 8.682 23.704c0 17.126-.148 30.91-.148 35.126c0 3.407 2.304 7.398 8.792 6.14C219.37 232.5 256 184.537 256 128.002C256 57.307 198.691 0 128.001 0m-80.06 182.34c-.282.636-1.283.827-2.194.39c-.929-.417-1.45-1.284-1.15-1.922c.276-.655 1.279-.838 2.205-.399c.93.418 1.46 1.293 1.139 1.931m6.296 5.618c-.61.566-1.804.303-2.614-.591c-.837-.892-.994-2.086-.375-2.66c.63-.566 1.787-.301 2.626.591c.838.903 1 2.088.363 2.66m4.32 7.188c-.785.545-2.067.034-2.86-1.104c-.784-1.138-.784-2.503.017-3.05c.795-.547 2.058-.055 2.861 1.075c.782 1.157.782 2.522-.019 3.08m7.304 8.325c-.701.774-2.196.566-3.29-.49c-1.119-1.032-1.43-2.496-.726-3.27c.71-.776 2.213-.558 3.315.49c1.11 1.03 1.45 2.505.701 3.27m9.442 2.81c-.31 1.003-1.75 1.459-3.199 1.033c-1.448-.439-2.395-1.613-2.103-2.626c.301-1.01 1.747-1.484 3.207-1.028c1.446.436 2.396 1.602 2.095 2.622m10.744 1.193c.036 1.055-1.193 1.93-2.715 1.95c-1.53.034-2.769-.82-2.786-1.86c0-1.065 1.202-1.932 2.733-1.958c1.522-.03 2.768.818 2.768 1.868m10.555-.405c.182 1.03-.875 2.088-2.387 2.37c-1.485.271-2.861-.365-3.05-1.386c-.184-1.056.893-2.114 2.376-2.387c1.514-.263 2.868.356 3.061 1.403""").toNodes(), fill = SolidColor(Color(0xFFFFFFFF)))
}.build()

/** Google brand mark — path data verbatim from mobile references/authpage.html. */
val GoogleIcon: ImageVector = ImageVector.Builder(
    name = "GoogleIcon", defaultWidth = 24.dp, defaultHeight = 24.5625.dp,
    viewportWidth = 256.0f, viewportHeight = 262.0f
).apply {
    addPath(PathParser().parsePathString("""M255.878 133.451c0-10.734-.871-18.567-2.756-26.69H130.55v48.448h71.947c-1.45 12.04-9.283 30.172-26.69 42.356l-.244 1.622l38.755 30.023l2.685.268c24.659-22.774 38.875-56.282 38.875-96.027""").toNodes(), fill = SolidColor(Color(0xFFFFFFFF)))
    addPath(PathParser().parsePathString("""M130.55 261.1c35.248 0 64.839-11.605 86.453-31.622l-41.196-31.913c-11.024 7.688-25.82 13.055-45.257 13.055c-34.523 0-63.824-22.773-74.269-54.25l-1.531.13l-40.298 31.187l-.527 1.465C35.393 231.798 79.49 261.1 130.55 261.1""").toNodes(), fill = SolidColor(Color(0xFFFFFFFF)))
    addPath(PathParser().parsePathString("""M56.281 156.37c-2.756-8.123-4.351-16.827-4.351-25.82c0-8.994 1.595-17.697 4.206-25.82l-.073-1.73L15.26 71.312l-1.335.635C5.077 89.644 0 109.517 0 130.55s5.077 40.905 13.925 58.602z""").toNodes(), fill = SolidColor(Color(0xFFFFFFFF)))
    addPath(PathParser().parsePathString("""M130.55 50.479c24.514 0 41.05 10.589 50.479 19.438l36.844-35.974C195.245 12.91 165.798 0 130.55 0C79.49 0 35.393 29.301 13.925 71.947l42.211 32.783c10.59-31.477 39.891-54.251 74.414-54.251""").toNodes(), fill = SolidColor(Color(0xFFFFFFFF)))
}.build()

/**
 * Discord brand mark, using the same 256x199 path as the design reference
 * (`mobile references/authpage.html`, ICONS.Discord). The previous 24x24
 * simple-icons path was drawn with even-odd filling and collapsed the
 * mascot's face, which is the broken mark visible on the auth screen.
 */
val DiscordIcon: ImageVector = ImageVector.Builder(
    name = "DiscordIcon", defaultWidth = 24.dp, defaultHeight = 18.65625.dp,
    viewportWidth = 256.0f, viewportHeight = 199.0f
).apply {
    addPath(
        PathParser().parsePathString("""M216.856 16.597A208.5 208.5 0 0 0 164.042 0c-2.275 4.113-4.933 9.645-6.766 14.046q-29.538-4.442-58.533 0c-1.832-4.4-4.55-9.933-6.846-14.046a207.8 207.8 0 0 0-52.855 16.638C5.618 67.147-3.443 116.4 1.087 164.956c22.169 16.555 43.653 26.612 64.775 33.193A161 161 0 0 0 79.735 175.3a136.4 136.4 0 0 1-21.846-10.632a109 109 0 0 0 5.356-4.237c42.122 19.702 87.89 19.702 129.51 0a132 132 0 0 0 5.355 4.237a136 136 0 0 1-21.886 10.653c4.006 8.02 8.638 15.67 13.873 22.848c21.142-6.58 42.646-16.637 64.815-33.213c5.316-56.288-9.08-105.09-38.056-148.36M85.474 135.095c-12.645 0-23.015-11.805-23.015-26.18s10.149-26.2 23.015-26.2s23.236 11.804 23.015 26.2c.02 14.375-10.148 26.18-23.015 26.18m85.051 0c-12.645 0-23.014-11.805-23.014-26.18s10.148-26.2 23.014-26.2c12.867 0 23.236 11.804 23.015 26.2c0 14.375-10.148 26.18-23.015 26.18""").toNodes(),
        fill = SolidColor(Color(0xFFFFFFFF))
    )
}.build()

/** Fingerprint glyph — stroke path verbatim from mobile references/authpage.html, white. */
val PasskeyIcon: ImageVector = ImageVector.Builder(
    name = "PasskeyIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M5 6.500a9 9 0 0 1 14 0M3.500 15v-3a8.500 8.500 0 0 1 .5-3M20.500 10a9 9 0 0 1 0 6M6.500 18.500c1-2 1-4 1-6.500a4.500 4.500 0 0 1 9 0c0 2 0 3.500-.4 5M12 12c0 4-.8 7-2.500 9.500M15 19.500l-.6 2""").toNodes(), stroke = SolidColor(Color(0xFFF4F4F2)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** Key glyph — stroke paths verbatim from mobile references/sqc-onboarding.html (KEY), white. */
val KeyIcon: ImageVector = ImageVector.Builder(
    name = "KeyIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M4 15a4 4 0 1 0 8 0a4 4 0 1 0 -8 0""").toNodes(), stroke = SolidColor(Color(0xFFF4F4F2)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    addPath(PathParser().parsePathString("""M11 12l8-8M16 7l3 3""").toNodes(), stroke = SolidColor(Color(0xFFF4F4F2)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

/** Check glyph — stroke path verbatim from mobile references/sqc-onboarding.html (OK), black. */
val CheckIcon: ImageVector = ImageVector.Builder(
    name = "CheckIcon", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24.0f, viewportHeight = 24.0f
).apply {
    addPath(PathParser().parsePathString("""M5 12.500l4.500 4.500L19 7.500""").toNodes(), stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()
