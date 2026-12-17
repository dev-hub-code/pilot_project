package com.sealease.app.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.alerts.PhoneAlertsNotice
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Load
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.formatAgo
import com.sealease.app.ui.common.rememberLoader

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
        if (list.firstVisibleItemIndex <= 3) list.scrollToItem(0)
    }
    LoadedList(loader, snackbar, listState = list) { page ->
        item { PhoneAlertsNotice() }
        if (page.content.any { !it.read }) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { loader.act("All marked as read.", { api.markAllRead() }, onDone = { onUnreadChanged() }) }, enabled = !loader.busy) {
                        Text("Mark all as read")
                    }
                }
            }
        }
        if (page.content.isEmpty()) item { EmptyNote("You're all caught up.") }
        items(page.content, key = { it.id }) { n ->
            SectionCard(onClick = {
                if (!n.read) loader.act(null, { api.markRead(n.id) }, onDone = { onUnreadChanged() })
                if (n.link != null) openLink(n.link)
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.padding(top = 7.dp).size(8.dp)
                            .background(if (n.read) Color.Transparent else MaterialTheme.colorScheme.primary, CircleShape),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(n.title, fontWeight = if (n.read) FontWeight.Normal else FontWeight.SemiBold,
                            color = if (n.read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        n.body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text(formatAgo(n.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
