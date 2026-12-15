package com.sealease.app.ui.staff

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.CurrentUser
import com.sealease.app.data.KycSubmission
import com.sealease.app.data.Permissions
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Ticket
import com.sealease.app.data.WithdrawalDecision
import com.sealease.app.data.WithdrawalStep
import com.sealease.app.ui.common.BigFigure
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.EmptyNote
import com.sealease.app.ui.common.Field
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.ReasonDialog
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.formatAgo
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.humanize
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.common.toneFor
import com.sealease.app.ui.common.withdrawalStatusLabel
import com.sealease.app.ui.investor.WithdrawalRow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

// ---------------------------------------------------------------- Home

/** What is waiting in each queue the staff member works. Counts the user may not see are left out. */
private data class StaffHome(val kycPending: Long?, val withdrawals: com.sealease.app.data.WithdrawalDashboard?, val openTickets: Long?, val unassignedTickets: Long?)

fun CurrentUser.reviewsKyc() = can(Permissions.KYC_REVIEW)
fun CurrentUser.seesWithdrawals() = can(Permissions.WITHDRAWAL_VIEW)
fun CurrentUser.seesTickets() = can(Permissions.SUPPORT_TICKET_VIEW) || can(Permissions.FINANCE_TICKET_HANDLE)

@Composable
fun StaffHomeScreen(api: SeaLeaseApi, user: CurrentUser, snackbar: SnackbarHostState, openKyc: () -> Unit, openWithdrawals: () -> Unit, openTickets: () -> Unit) {
    val loader = rememberLoader("staff-home") {
        coroutineScope {
            val kyc = async { if (user.reviewsKyc()) api.kycQueue().totalElements else null }
            val withdrawals = async { if (user.seesWithdrawals()) api.withdrawalDashboard() else null }
            val open = async { if (user.seesTickets()) api.ticketQueue("open").totalElements else null }
            val unassigned = async { if (user.seesTickets()) api.ticketQueue("unassigned").totalElements else null }
            StaffHome(kyc.await(), withdrawals.await(), open.await(), unassigned.await())
        }
    }
    LoadedList(loader, snackbar) { home ->
        item { Text("Hello, ${user.firstName ?: user.displayName}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
        home.kycPending?.let { pending ->
            item {
                SectionCard("KYC verification", onClick = openKyc) { BigFigure("Waiting for review", pending.toString()) }
            }
        }
        home.withdrawals?.let { d ->
            item {
                SectionCard("Withdrawals", onClick = openWithdrawals) {
                    BigFigure("New", d.submitted.count.toString())
                    Field("In review", d.underReview.count.toString())
                    Field("On hold", d.onHold.count.toString())
                    Field("Awaiting second approval", d.pendingSecondApproval.count.toString())
                    Field("Payment failed", d.failed.count.toString())
                    Field("Paid today", "${d.paidToday.count} · ${formatMoney(d.paidToday.amount)}")
                }
            }
        }
        home.openTickets?.let { open ->
            item {
                SectionCard("Support", onClick = openTickets) {
                    BigFigure("Open tickets", open.toString())
                    Field("Unassigned", home.unassignedTickets?.toString())
                }
            }
        }
        if (home.kycPending == null && home.withdrawals == null && home.openTickets == null) {
            item { EmptyNote("Your role's work is on the web console, www.sealease.in/platform.") }
        }
    }
}

// ---------------------------------------------------------------- KYC

@Composable
fun KycQueueScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, open: (String) -> Unit) {
    val loader = rememberLoader("kyc-queue") { api.kycQueue() }
    LoadedList(loader, snackbar) { page ->
        if (page.content.isEmpty()) item { EmptyNote("Nothing waiting for review.") }
        items(page.content, key = { it.id }) { s -> KycRow(s) { open(s.id) } }
    }
}

@Composable
private fun KycRow(s: KycSubmission, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Text(s.name, style = MaterialTheme.typography.titleMedium)
        Text("Submitted ${formatAgo(s.submittedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        s.assignee?.let { Text("With ${it.name}", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
fun KycDetailScreen(api: SeaLeaseApi, user: CurrentUser, id: String, snackbar: SnackbarHostState, done: () -> Unit) {
    val loader = rememberLoader("kyc-$id") { api.kycDetail(id) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    LoadedList(loader, snackbar) { detail ->
        val s = detail.submission
        val mine = s.assignee?.id == user.id
        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    StatusChip(humanize(s.status), toneFor(s.status))
                }
                Field("Email", detail.account.email)
                Field("Date of birth", s.dateOfBirth?.let(::formatDate))
                Field("Nationality", s.nationality)
                Field("Aadhaar", s.aadhaarNumber?.chunked(4)?.joinToString(" "))
                Field("PAN", s.panNumber)
                Field(humanize(s.documentType), s.documentNumber)
                Field("Submitted", formatDateTime(s.submittedAt))
                Field("Reviewer", s.assignee?.name ?: "Nobody yet")
            }
        }
        if (s.documents.isEmpty()) item { EmptyNote("No documents uploaded.") }
        items(s.documents, key = { it.id }) { doc -> KycDocumentCard(api, s.id, doc.id, humanize(doc.purpose)) }
        if (s.status == "PENDING") {
            item {
                when {
                    s.assignee == null -> Button(onClick = { loader.act("Assigned to you.", { api.kycAssign(id) }) }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Take this review")
                    }
                    mine -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { dialog = "approve" }, enabled = !loader.busy, modifier = Modifier.weight(1f)) { Text("Approve") }
                        OutlinedButton(onClick = { dialog = "reject" }, enabled = !loader.busy, modifier = Modifier.weight(1f)) { Text("Reject") }
                    }
                    else -> Text("${s.assignee.name} is reviewing this.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (mine) {
                item {
                    TextButton(onClick = { loader.act("Returned to the queue.", { api.kycUnassign(id) }) }, enabled = !loader.busy) {
                        Text("Give back to the queue")
                    }
                }
            }
        }
    }
    when (dialog) {
        "approve" -> ConfirmDialog(
            "Approve verification?", "Approve only after checking the documents against the details above.", "Approve",
            onDismiss = { dialog = null },
            onConfirm = { dialog = null; loader.act("Verification approved.", { api.kycApprove(id) }, onDone = { done() }) },
        )
        "reject" -> ReasonDialog(
            "Reject verification", "Reject", "The investor sees this reason and can submit again.",
            onDismiss = { dialog = null },
            onConfirm = { reason -> dialog = null; loader.act("Verification rejected.", { api.kycReject(id, reason) }, onDone = { done() }) },
        )
    }
}

/** One identity document: images are shown here; anything else (PDF) is left to the web console. */
@Composable
private fun KycDocumentCard(api: SeaLeaseApi, submissionId: String, documentId: String, label: String) {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var note by remember { mutableStateOf<String?>("Loading…") }
    LaunchedEffect(documentId) {
        note = try {
            val (type, bytes) = api.kycDocument(submissionId, documentId)
            val bitmap = if (type.startsWith("image/")) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
            image = bitmap?.asImageBitmap()
            if (bitmap == null) "This document is a ${type.substringAfter('/').uppercase()}: open it on the web console." else null
        } catch (e: ApiException) {
            e.message
        }
    }
    SectionCard(label) {
        image?.let { Image(it, contentDescription = label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp)) }
        note?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

// ---------------------------------------------------------------- Withdrawals

private val WITHDRAWAL_TABS = listOf("SUBMITTED" to "New", "UNDER_REVIEW" to "In review", "ON_HOLD" to "On hold", "PENDING_APPROVAL" to "2nd approval")

@Composable
fun WithdrawalQueueScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, open: (String) -> Unit) {
    var status by rememberSaveable { mutableStateOf("SUBMITTED") }
    val loader = rememberLoader("withdrawal-queue-$status") { api.withdrawalQueue(status) }
    LoadedList(loader, snackbar) { page ->
        item {
            Filters(WITHDRAWAL_TABS, status) { status = it }
        }
        if (page.content.isEmpty()) item { EmptyNote("Nothing here.") }
        items(page.content, key = { it.id }) { w -> WithdrawalRow(w, investor = false) { open(w.id) } }
    }
}

@Composable
fun StaffWithdrawalScreen(api: SeaLeaseApi, user: CurrentUser, id: String, snackbar: SnackbarHostState) {
    val loader = rememberLoader("staff-withdrawal-$id") { api.withdrawalDetail(id) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val canApprove = user.can(Permissions.WITHDRAWAL_APPROVE)
    val canReject = user.can(Permissions.WITHDRAWAL_REJECT)

    LoadedList(loader, snackbar) { detail ->
        val w = detail.withdrawal
        val reviewingIt = w.reviewerId == user.id
        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    BigFigure("Amount", formatMoney(w.amount))
                    StatusChip(withdrawalStatusLabel(w.status, investor = false), toneFor(w.status))
                }
                Field("Reference", w.reference)
                Field("Investor", listOfNotNull(detail.investor.name, detail.investor.userCode).joinToString(" · "))
                Field("KYC", detail.investor.kycStatus?.let(::humanize))
                Field("Wallet now", detail.walletNow?.let(::formatMoney))
                Field("Net payout", w.net?.let(::formatMoney))
                Field("Paid to", listOfNotNull(w.bankName, w.bankAccountMasked).joinToString(" ").ifBlank { humanize(w.payoutMethod) })
                Field("Approvals", "${w.approvals} of ${w.requiredApprovals}")
                Field("Requested", formatDateTime(w.createdAt))
            }
        }
        listOfNotNull(w.holdReason, w.rejectionReason, w.failureReason).firstOrNull()?.let { item { SectionCard("Reason") { Text(it) } } }
        if (detail.timeline.isNotEmpty()) {
            item {
                SectionCard("Timeline") {
                    detail.timeline.forEach { e ->
                        Field(withdrawalStatusLabel(e.to, investor = false), "${formatDateTime(e.at)}${e.actorName?.let { "\n$it" }.orEmpty()}")
                        e.reason?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        if (detail.notes.isNotEmpty()) {
            item {
                SectionCard("Internal notes") {
                    detail.notes.forEach { n -> Text("${n.authorName.orEmpty()} · ${formatAgo(n.createdAt)}\n${n.body}", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        // The actions this status allows, as on the web console; the backend checks each again.
        item {
            val busy = loader.busy
            fun take(step: WithdrawalStep, done: String) = loader.act(done, { api.withdrawalStep(id, step) })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (w.status) {
                    "SUBMITTED" -> if (canApprove) ActionButton("Take for review", busy, primary = true) { take(WithdrawalStep.TAKE, "Taken for review.") }
                    "UNDER_REVIEW" -> when {
                        reviewingIt && canApprove -> {
                            ActionButton("Approve", busy, primary = true) { dialog = "approve" }
                            ActionButton("Put on hold", busy) { dialog = "hold" }
                            ActionButton("Ask the investor for information", busy) { dialog = "info" }
                            TextButton(onClick = { take(WithdrawalStep.RELEASE, "Returned to the queue.") }, enabled = !busy) { Text("Give back to the queue") }
                        }
                        w.reviewerId != null -> Text("Someone else is reviewing this.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    "ON_HOLD" -> if (canApprove) ActionButton("Resume review", busy, primary = true) { take(WithdrawalStep.RESUME, "Back under review.") }
                    "PENDING_APPROVAL" -> if (canApprove) ActionButton("Give second approval", busy, primary = true) { dialog = "approve" }
                }
                if (canReject && w.status in setOf("SUBMITTED", "UNDER_REVIEW", "ON_HOLD", "PENDING_APPROVAL")) {
                    ActionButton("Reject", busy) { dialog = "reject" }
                }
            }
        }
    }
    val note = "The investor sees this reason."
    when (dialog) {
        "approve" -> ConfirmDialog("Approve withdrawal?", "Check the investor, bank account and amount first.", "Approve",
            onDismiss = { dialog = null }, onConfirm = { dialog = null; loader.act("Approval recorded.", { api.withdrawalStep(id, WithdrawalStep.APPROVE) }) })
        "hold" -> ReasonDialog("Put on hold", "Hold", note, onDismiss = { dialog = null },
            onConfirm = { r -> dialog = null; loader.act("Put on hold.", { api.withdrawalDecision(id, WithdrawalDecision.HOLD, r) }) })
        "info" -> ReasonDialog("Ask for information", "Send", "$note Say exactly what they need to send.", onDismiss = { dialog = null },
            onConfirm = { r -> dialog = null; loader.act("The investor has been asked for more information.", { api.withdrawalDecision(id, WithdrawalDecision.REQUEST_INFO, r) }) })
        "reject" -> ReasonDialog("Reject withdrawal", "Reject", "$note The amount goes back to their wallet.", onDismiss = { dialog = null },
            onConfirm = { r -> dialog = null; loader.act("Withdrawal rejected.", { api.withdrawalDecision(id, WithdrawalDecision.REJECT, r) }) })
    }
}

@Composable
private fun ActionButton(label: String, busy: Boolean, primary: Boolean = false, onClick: () -> Unit) {
    if (primary) Button(onClick = onClick, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(label) }
    else OutlinedButton(onClick = onClick, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(label) }
}

/** Filters across the top of a queue; they scroll sideways on narrow phones. */
@Composable
private fun Filters(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        options.forEach { (code, label) -> FilterChip(selected = selected == code, onClick = { onSelect(code) }, label = { Text(label) }) }
    }
}

// ---------------------------------------------------------------- Support

private val TICKET_VIEWS = listOf("open" to "Open", "unassigned" to "Unassigned", "mine" to "Mine", "breached" to "SLA breached")

@Composable
fun TicketQueueScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, open: (String) -> Unit) {
    var view by rememberSaveable { mutableStateOf("open") }
    val loader = rememberLoader("tickets-$view") {
        if (view == "mine") api.ticketQueue("open", assignee = "me") else api.ticketQueue(view)
    }
    LoadedList(loader, snackbar) { page ->
        item {
            Filters(TICKET_VIEWS, view) { view = it }
        }
        if (page.content.isEmpty()) item { EmptyNote("No tickets here.") }
        items(page.content, key = { it.id }) { t -> TicketRow(t) { open(t.id) } }
    }
}

@Composable
private fun TicketRow(t: Ticket, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(t.subject, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusChip(humanize(t.status), toneFor(if (t.overdue) "BREACHED" else t.status))
        }
        Text(
            listOfNotNull(t.reference, t.requesterName, t.priority?.let(::humanize), formatAgo(t.lastMessageAt ?: t.createdAt)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(t.assigneeName?.let { "With $it" } ?: "Unassigned", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun TicketScreen(api: SeaLeaseApi, user: CurrentUser, id: String, snackbar: SnackbarHostState) {
    val loader = rememberLoader("ticket-$id") { api.ticket(id) }
    var reply by rememberSaveable { mutableStateOf("") }
    var internal by rememberSaveable { mutableStateOf(false) }
    var confirmResolve by rememberSaveable { mutableStateOf(false) }
    val canWork = user.can(Permissions.SUPPORT_TICKET_MANAGE) || user.can(Permissions.FINANCE_TICKET_HANDLE)

    LoadedList(loader, snackbar) { detail ->
        val t = detail.ticket
        item {
            SectionCard {
                Text(t.subject, style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusChip(humanize(t.status), toneFor(t.status))
                    t.priority?.let { StatusChip(humanize(it), toneFor(it)) }
                }
                Field("Reference", t.reference)
                Field("Customer", t.requesterName)
                Field("Category", t.category?.let(::humanize))
                Field("Assigned to", t.assigneeName ?: "Nobody")
                if (canWork && t.assigneeId != user.id) {
                    TextButton(onClick = { loader.act("Assigned to you.", { api.assignTicket(id, user.id) }) }, enabled = !loader.busy) { Text("Take this ticket") }
                }
            }
        }
        items(detail.messages, key = { it.id }) { m ->
            SectionCard(
                listOfNotNull(m.authorName ?: if (m.fromStaff) "SeaLease" else "Customer", if (m.internal) "internal note" else null, formatAgo(m.createdAt))
                    .joinToString(" · "),
            ) { Text(m.body) }
        }
        if (canWork && t.status !in setOf("CLOSED")) {
            item {
                SectionCard(if (internal) "Internal note" else "Reply to the customer") {
                    OutlinedTextField(reply, { reply = it.take(10_000) }, minLines = 3, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (internal) "Only staff see this" else "The customer is notified") })
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Switch(checked = internal, onCheckedChange = { internal = it })
                        Text("Internal note", modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                loader.act(if (internal) "Internal note added." else "Reply sent; the customer has been notified.",
                                    { api.replyTicket(id, reply, internal) }, onDone = { reply = "" })
                            },
                            enabled = reply.isNotBlank() && !loader.busy,
                        ) { Text(if (internal) "Add note" else "Send") }
                    }
                }
            }
            if (t.status !in setOf("RESOLVED", "CLOSED")) {
                item {
                    OutlinedButton(onClick = { confirmResolve = true }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("Mark resolved") }
                }
            }
        }
    }
    if (confirmResolve) {
        ConfirmDialog("Mark resolved?", "The customer is told, and can reopen it for a while if it isn't sorted.", "Resolve",
            onDismiss = { confirmResolve = false },
            onConfirm = { confirmResolve = false; loader.act("Marked resolved.", { api.setTicketStatus(id, "RESOLVED") }) })
    }
}
