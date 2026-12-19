package com.sealease.app.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.alerts.PhoneAlertsNotice
import com.sealease.app.data.AppNotification
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.Load
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.formatAgo
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.investor.EmptyCard
import com.sealease.app.ui.investor.HeaderButton
import com.sealease.app.ui.investor.IconTile
import com.sealease.app.ui.investor.OverviewHeader
import com.sealease.app.ui.investor.RowsCard
import com.sealease.app.ui.investor.SectionTitle
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * The latest notifications. Tapping one marks it read and, when it points at something the app has a screen for,
 * opens that (see [openLink]). New ones appear while it is open: [unread] is the bell's count, which the app keeps
 * checking, and the list loads again when it no longer matches.
 */
@Composable
fun NotificationsScreen(api: SeaLeaseApi, unread: Int, snackbar: SnackbarHostState, onUnreadChanged: () -> Unit, openLink: (String) -> Unit) {
    val loader = rememberLoader("notifications") { api.notifications() }
    val list = rememberLazyListState()
    RefreshOnResume(loader)
    val page = (loader.state as? Load.Ready)?.value
    LaunchedEffect(unread) {
        if (page != null && page.content.count { !it.read } != unread) loader.refresh()
    }
    // A list keeps its place when items are added above it: at the top, show the new ones instead.
    LaunchedEffect(page?.content?.firstOrNull()?.id) {
        if (list.firstVisibleItemIndex <= 1) list.scrollToItem(0)
    }
    LoadedList(loader, snackbar, listState = list) { page ->
        item {
            OverviewHeader(Icons.Filled.Notifications, "Alerts", if (unread == 0) "All caught up" else "$unread unread",
                if (unread == 0) "Payments, returns and replies appear here." else "Tap an alert to open it.", MaterialTheme.typography.headlineSmall) {
                if (unread > 0) {
                    HeaderButton("Mark all as read", main = false, Modifier.fillMaxWidth()) {
                        if (!loader.busy) loader.act("All marked as read.", { api.markAllRead() }, onDone = { onUnreadChanged() })
                    }
                }
            }
        }
        item { PhoneAlertsNotice() }
        if (page.content.isEmpty()) item { EmptyCard(Icons.Filled.Notifications, "No alerts yet", "We'll tell you here about your payments, returns and support requests.") }
        alertsByDay(page.content).forEach { (day, alerts) ->
            item(key = "title-$day") { SectionTitle(day) }
            item(key = "alerts-$day") {
                RowsCard(alerts) { n ->
                    AlertRow(n) {
                        if (!n.read) loader.act(null, { api.markRead(n.id) }, onDone = { onUnreadChanged() })
                        if (n.link != null) openLink(n.link)
                    }
                }
            }
        }
    }
}

/** Alerts under Today, Yesterday and Earlier by the phone's own time, as every date in the app; the order is kept. */
internal fun alertsByDay(
    alerts: List<AppNotification>,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<Pair<String, List<AppNotification>>> {
    val today = now.atZone(zone).toLocalDate()
    return alerts.groupBy { n ->
        val day = runCatching { OffsetDateTime.parse(n.createdAt).atZoneSameInstant(zone).toLocalDate() }.getOrNull()
        when {
            day == null || day < today.minusDays(1) -> "Earlier"
            day < today -> "Yesterday"
            else -> "Today"
        }
    }.toList()
}

/** A picture of what an alert is about, from the start of its type. */
private fun alertIcon(type: String?): ImageVector = when (type.orEmpty().substringBefore('_')) {
    "TICKET" -> Icons.AutoMirrored.Filled.Chat
    "AGREEMENT" -> Icons.AutoMirrored.Filled.Article
    "LEASE" -> Icons.AutoMirrored.Filled.TrendingUp
    "ANNOUNCEMENT" -> Icons.Filled.Campaign
    "BANK" -> Icons.Filled.AccountBalance
    "KYC" -> Icons.Filled.VerifiedUser
    "WITHDRAWAL" -> Icons.Filled.Payments
    else -> Icons.Filled.Notifications
}

/** One alert; an unread one is bold on a light tint, with a dot. */
@Composable
private fun AlertRow(n: AppNotification, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (n.read) Color.Transparent else colors.primary.copy(alpha = 0.06f))
            .clickable(role = Role.Button, onClick = open)
            .semantics { if (!n.read) stateDescription = "Unread" }
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconTile(alertIcon(n.type), 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = if (n.read) FontWeight.Medium else FontWeight.Bold)
            if (!n.body.isNullOrBlank()) Hint(n.body)
            Text(formatAgo(n.createdAt), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        if (!n.read) Box(Modifier.padding(top = 6.dp).size(8.dp).background(colors.primary, CircleShape))
    }
}
