package live.squidcloud.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.icons.CodeIcon
import live.squidcloud.app.components.icons.HouseIcon
import live.squidcloud.app.components.icons.LifeBuoyIcon
import live.squidcloud.app.components.icons.UserRoundIcon
import live.squidcloud.app.nav.MainTab

private val DockBackground = Color(0xFF1B1D1B)
private val DockActiveInk = Color(0xFF0C0D0C)
private val DockMute = Color(0xFF8F9491)

/**
 * The mockup's floating app dock (mobile references/sqc-dashboard.html
 * `.dock`): a solid dark pill with no outline, a sage active capsule and
 * 46x44 tap targets. Dashboard keeps its own five-button file dock, so the
 * shell only renders this on the other tabs.
 */
@Composable
fun FloatingAppDock(
    active: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .clip(RoundedCornerShape(99.dp))
            .background(DockBackground)
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockItem(HouseIcon, active == MainTab.DASHBOARD, "Files") { onSelect(MainTab.DASHBOARD) }
        DockItem(UserRoundIcon, active == MainTab.ACCOUNT, "Account") { onSelect(MainTab.ACCOUNT) }
        DockItem(CodeIcon, active == MainTab.DEVELOPER, "Developer") { onSelect(MainTab.DEVELOPER) }
        DockItem(LifeBuoyIcon, active == MainTab.SUPPORT, "Support") { onSelect(MainTab.SUPPORT) }
    }
}

@Composable
private fun DockItem(icon: ImageVector, active: Boolean, label: String, onClick: () -> Unit) {
    PressBox(
        onClick = onClick,
        reduced = false,
        modifier = Modifier
            .size(46.dp, 44.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (active) V6Color.Sage else Color.Transparent)
            .semantics { contentDescription = label }
    ) {
        V6Icon(icon, if (active) DockActiveInk else DockMute, 21.dp)
    }
}
