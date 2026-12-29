package live.squidcloud.app.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/** Renders a standards-compliant QR locally; the TOTP secret never leaves the device. */
@Composable
expect fun QrCodeImage(content: String, size: Dp, modifier: Modifier = Modifier)
