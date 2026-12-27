package live.squidcloud.app.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Motion language ported from the web product. The web drives its segment
 * thumbs and taps with framer-motion springs:
 *
 *  - `THUMB` stiffness 380 / damping 21 / mass 0.8 (tab thumbs, segment
 *    indicators — src/pages/Auth.tsx, EnterpriseSidebar)
 *  - `TAP` stiffness 600 / damping 16 (press squish)
 *
 * Compose springs take (dampingRatio, stiffness); the values below are the
 * equivalents by feel: a near-critically-damped settle for the thumb, a
 * tighter, bouncier return for taps.
 */
object SquidMotion {
    /** Segment thumb settle — no visible overshoot. */
    fun thumb() = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 380f
    )

    /** Press feedback — quick in, soft jelly back. */
    fun tap() = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 600f
    )

    /** Screen/view transitions: the web's 180ms opacity ease, slightly deepened. */
    fun screenFade() = tween<Float>(durationMillis = 220)

    /** List item entrances, staggered by the caller. */
    fun itemIn() = tween<Float>(durationMillis = 280)
}
