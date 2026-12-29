package live.squidcloud.app.screens

import androidx.compose.ui.unit.sp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.HairlineRow
import live.squidcloud.app.components.ScreenHead
import live.squidcloud.app.components.SquidButton
import live.squidcloud.app.components.SquidField
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.SupportMessage
import live.squidcloud.app.data.SupportTicket
import live.squidcloud.app.theme.LocalSquidPalette
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidType

/**
 * Native Support (web: src/pages/SupportPage.tsx). Same `support-ops`
 * Edge Function, same ticket states (open / in_progress / resolved /
 * closed). List → thread with reply box → new-ticket form. Realtime
 * message push is web-only for v1; reopening a thread refetches.
 */
@Composable
fun SupportScreen(
    api: SquidApi,
    session: AuthSession,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {}
) {
    val palette = LocalSquidPalette.current
    val scope = rememberCoroutineScope()
    var tickets by remember { mutableStateOf<List<SupportTicket>>(emptyList()) }
    var selected by remember { mutableStateOf<SupportTicket?>(null) }
    var messages by remember { mutableStateOf<List<SupportMessage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var composing by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("general") }
    var priority by remember { mutableStateOf("medium") }
    var creating by remember { mutableStateOf(false) }

    fun reloadTickets() {
        scope.launchIfActive {
            loading = true
            try {
                tickets = api.listTickets(session)
                error = null
            } catch (e: Exception) {
                error = e.message ?: "Could not load tickets."
            } finally {
                loading = false
            }
        }
    }

    fun openTicket(ticket: SupportTicket) {
        selected = ticket
        scope.launchIfActive {
            try {
                messages = api.getTicketMessages(session, ticket.id)
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    LaunchedEffect(session) { reloadTickets() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 116.dp)
    ) {
        if (selected != null && !composing) {
            val ticket = selected!!
            Text(
                "‹ All tickets",
                style = SquidType.BodySmall, color = SquidColor.Mute,
                modifier = Modifier.clickable { selected = null; reloadTickets() }.padding(vertical = 6.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(ticket.title, style = SquidType.ScreenTitle, color = palette.ink)
            Spacer(Modifier.height(8.dp))
            Text(
                "STATUS ${statusLabel(ticket.status)} · ${ticket.category.uppercase()}",
                style = SquidType.Eyebrow, color = palette.faint
            )
            Spacer(Modifier.height(18.dp))

            if (messages.isEmpty()) {
                Text("No messages yet.", style = SquidType.BodySmall, color = palette.faint)
            }
            messages.forEach { msg ->
                val mine = msg.senderType == "user"
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Text(
                        (if (mine) "YOU" else "SQUIDCLOUD SUPPORT"),
                        style = SquidType.Eyebrow,
                        color = if (mine) SquidColor.Brand else SquidColor.Ok
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .border(1.dp, palette.line)
                            .background(if (mine) Color.White.copy(alpha = 0.04f) else Color.Transparent)
                            .padding(13.dp)
                    ) {
                        Text(msg.message, style = SquidType.BodySmall, color = SquidColor.Bone)
                    }
                    val whenText = relativeTime(msg.createdAt)
                    if (whenText.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(whenText, style = SquidType.MonoData, color = palette.faint)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            SquidField("Reply", reply, { reply = it }, placeholder = "Write a reply…")
            Spacer(Modifier.height(12.dp))
            SquidButton(
                "Send reply",
                onClick = {
                    if (reply.isBlank()) return@SquidButton
                    sending = true
                    scope.launchIfActive {
                        try {
                            api.replyToTicket(session, ticket.id, reply.trim())
                            reply = ""
                            messages = api.getTicketMessages(session, ticket.id)
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            sending = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = reply.isNotBlank(),
                loading = sending
            )
        } else if (composing) {
            Text(
                "‹ All tickets",
                style = SquidType.BodySmall, color = SquidColor.Mute,
                modifier = Modifier.clickable { composing = false }.padding(vertical = 6.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text("New ticket", style = SquidType.ScreenTitle, color = palette.ink)
            Spacer(Modifier.height(18.dp))
            SquidField("Title", title, { title = it }, placeholder = "What's the problem?")
            Spacer(Modifier.height(16.dp))
            SquidField("Details", description, { description = it }, placeholder = "What happened, and what did you expect?")
            Spacer(Modifier.height(16.dp))
            Text("CATEGORY", style = SquidType.Eyebrow, color = SquidColor.Mute)
            Spacer(Modifier.height(8.dp))
            ChoiceRow(listOf("general", "account", "billing", "bug"), category) { category = it }
            Spacer(Modifier.height(14.dp))
            Text("PRIORITY", style = SquidType.Eyebrow, color = SquidColor.Mute)
            Spacer(Modifier.height(8.dp))
            ChoiceRow(listOf("low", "medium", "high", "urgent"), priority) { priority = it }
            Spacer(Modifier.height(22.dp))
            SquidButton(
                "Open ticket",
                onClick = {
                    if (title.isBlank() || description.isBlank()) {
                        error = "Give the ticket a title and a few details."; return@SquidButton
                    }
                    creating = true
                    scope.launchIfActive {
                        try {
                            val created = api.createTicket(session, title.trim(), description.trim(), category, priority)
                            composing = false
                            title = ""; description = ""
                            reloadTickets()
                            openTicket(created)
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            creating = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                loading = creating
            )
        } else {
            if (selected == null && !composing) {
                Text(
                    "‹ Back",
                    style = SquidType.BodySmall,
                    color = SquidColor.Mute,
                    modifier = Modifier
                        .clickable { onBack() }
                        .padding(vertical = 6.dp)
                )
                Spacer(Modifier.height(10.dp))
            }
            ScreenHead(
                title = "Support",
                caption = "Tickets and replies, straight from the support desk.",
                count = if (loading) "…" else "${tickets.size}"
            )
            Spacer(Modifier.height(18.dp))
            SquidButton(
                "New ticket",
                onClick = { composing = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(18.dp))

            when {
                loading -> Text("Loading tickets…", style = SquidType.MonoData, color = palette.faint)
                tickets.isEmpty() -> Text(
                    "No tickets yet. Open one and we'll reply here.",
                    style = SquidType.BodySmall, color = palette.faint
                )
                else -> tickets.forEach { ticket ->
                    HairlineRow(
                        title = ticket.title,
                        meta = listOfNotNull(
                            statusLabel(ticket.status),
                            ticket.category.uppercase(),
                            relativeTime(ticket.updatedAt ?: ticket.createdAt)
                        ).joinToString(" · "),
                        onClick = { openTicket(ticket) },
                        trailing = { Text("›", style = SquidType.Body, color = palette.faint) }
                    )
                }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(16.dp))
            Text(error!!, style = SquidType.BodySmall, color = SquidColor.Danger)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    val palette = LocalSquidPalette.current
    Row {
        options.forEachIndexed { i, option ->
            if (i > 0) Spacer(Modifier.width(8.dp))
            val active = option == selected
            Box(
                Modifier
                    .border(1.dp, if (active) palette.ink else palette.line)
                    .background(if (active) palette.ink else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 11.dp, vertical = 7.dp)
            ) {
                Text(
                    option.uppercase(),
                    style = SquidType.MonoData.copy(fontSize = (11).sp),
                    color = if (active) Color.Black else SquidColor.Mute
                )
            }
        }
    }
}

private fun statusLabel(status: String?): String = when (status) {
    "open" -> "OPEN"
    "in_progress" -> "IN PROGRESS"
    "resolved" -> "RESOLVED"
    "closed" -> "CLOSED"
    null -> "OPEN"
    else -> status.uppercase()
}
