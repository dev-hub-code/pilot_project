package com.sealease.app.ui.support

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import com.sealease.app.data.Article
import com.sealease.app.data.ArticleSummary
import com.sealease.app.data.KbCategory
import com.sealease.app.data.PageResponse
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.SupportCategory
import com.sealease.app.data.Ticket
import com.sealease.app.data.TicketDetail
import com.sealease.app.data.TicketEvent
import com.sealease.app.data.TicketFeedback
import com.sealease.app.data.TicketMessage
import com.sealease.app.ui.account.FormSection
import com.sealease.app.ui.account.OnboardingBrand
import com.sealease.app.ui.account.OnboardingButton
import com.sealease.app.ui.account.OnboardingInk
import com.sealease.app.ui.common.ConfirmDialog
import com.sealease.app.ui.common.ErrorState
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.ImageField
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.Loader
import com.sealease.app.ui.common.Notice
import com.sealease.app.ui.common.PdfScreen
import com.sealease.app.ui.common.PickedImage
import com.sealease.app.ui.common.PickerField
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Step
import com.sealease.app.ui.common.Steps
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.formatDate
import com.sealease.app.ui.common.formatDateTime
import com.sealease.app.ui.common.formatMoney
import com.sealease.app.ui.common.rememberLoader
import com.sealease.app.ui.investor.ActionCard
import com.sealease.app.ui.investor.EmptyCard
import com.sealease.app.ui.investor.HeaderButton
import com.sealease.app.ui.investor.ListRow
import com.sealease.app.ui.investor.OverviewHeader
import com.sealease.app.ui.investor.PlainCard
import com.sealease.app.ui.investor.RowsCard
import com.sealease.app.ui.investor.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------------------------------------- labels

/** As customers read them: internal stages are simply "in progress". */
fun ticketStatusLabel(status: String): String = when (status) {
    "NEW" -> "Received"
    "OPEN" -> "Open"
    "IN_PROGRESS", "WAITING_ON_INTERNAL", "ESCALATED" -> "In progress"
    "WAITING_ON_CUSTOMER" -> "Awaiting your reply"
    "RESOLVED" -> "Resolved"
    "CLOSED" -> "Closed"
    "REOPENED" -> "Reopened"
    else -> status
}

fun ticketTone(status: String): Tone = when (status) {
    "RESOLVED" -> Tone.SUCCESS
    "NEW", "WAITING_ON_CUSTOMER", "CLOSED" -> Tone.NEUTRAL
    else -> Tone.WARNING
}

val TICKET_CATEGORIES = listOf(
    "ACCOUNT" to "My account",
    "INVESTMENT" to "An investment",
    "PAYMENT" to "A payment",
    "EARNINGS" to "Payouts & earnings",
    "WITHDRAWAL" to "A withdrawal",
    "REFERRAL" to "Referrals",
    "KYC" to "KYC & verification",
    "TECHNICAL" to "Technical support",
    "PRIVACY" to "Privacy & my data",
    "OTHER" to "Something else",
)

fun categoryLabel(code: String?): String = TICKET_CATEGORIES.firstOrNull { it.first == code }?.second ?: code.orEmpty()

/** One line for an update in a request's history, as the website words it for customers. */
internal fun describeEvent(e: TicketEvent): String {
    val actor = e.actorName ?: if (e.byStaff) "SeaLease support" else "The customer"
    return when (e.type) {
        "OPENED" -> "You opened this request"
        "REOPENED" -> "$actor reopened the request" + (e.fromValue?.let { " (it was ${ticketStatusLabel(it).lowercase()})" } ?: "")
        "ASSIGNED" -> "${e.agentName ?: "A support agent"} is now handling your request"
        "CATEGORY_CHANGED" -> "$actor moved the request to ${categoryLabel(e.toValue)}"
        "ESCALATED" -> "Your request was passed to a senior team member"
        "FEEDBACK" -> "You rated this request ${e.toValue}/5"
        "TEAM_CHANGED" -> "$actor handed the request to ${if (e.toValue == "FINANCE") "the finance team" else "the support team"}"
        "STATUS_CHANGED" -> when {
            e.toValue == "WAITING_ON_CUSTOMER" -> "$actor replied. Waiting for your reply"
            e.toValue == "RESOLVED" -> "$actor marked the request as resolved"
            e.toValue == "CLOSED" && e.actorName == null && e.byStaff && e.fromValue == "RESOLVED" ->
                "The request closed automatically, 24 hours after it was resolved"
            e.toValue == "CLOSED" -> "$actor closed the request"
            e.toValue == "ESCALATED" -> "Your request was passed to a senior team member"
            e.toValue == "OPEN" && e.fromValue == "WAITING_ON_CUSTOMER" -> "You replied. Back with our support team"
            else -> "$actor changed the status" + (e.fromValue?.let { " from ${ticketStatusLabel(it)}" } ?: "") + " to ${ticketStatusLabel(e.toValue.orEmpty())}"
        }
        else -> e.type.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

// ------------------------------------------------------------------------------------------------- help centre

class SupportActions(
    val ticket: (String) -> Unit,
    val newTicket: () -> Unit,
    val articles: (query: String?, category: String?) -> Unit,
    val article: (String) -> Unit,
)

private data class SupportView(
    val tickets: PageResponse<Ticket>,
    val categories: List<KbCategory>,
    val popular: List<ArticleSummary>,
    val recent: List<ArticleSummary>,
)

/** Help articles to search and browse, and the investor's support requests. As the web's /support. */
@Composable
fun SupportScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, go: SupportActions) {
    val loader = rememberLoader("support") {
        coroutineScope {
            val tickets = async { api.myTickets() }
            val categories = async { runCatching { api.kbCategories() }.getOrDefault(emptyList()) }
            val popular = async { runCatching { api.articles(sort = "popular", size = 5).content }.getOrDefault(emptyList()) }
            val recent = async { runCatching { api.articles(sort = "recent", size = 5).content }.getOrDefault(emptyList()) }
            SupportView(tickets.await(), categories.await(), popular.await(), recent.await())
        }
    }
    RefreshOnResume(loader)
    var query by rememberSaveable { mutableStateOf("") }
    LoadedList(loader, snackbar) { view ->
        item {
            OverviewHeader(Icons.AutoMirrored.Filled.HelpOutline, "Help & support", "How can we help?",
                "Find an answer in our help articles, or ask our support team.", MaterialTheme.typography.headlineSmall) {
                SearchField(query, { query = it.take(200) }) { go.articles(query, null) }
                HeaderButton("New request", main = false, Modifier.fillMaxWidth(), go.newTicket)
            }
        }
        val awaiting = view.tickets.content.filter { it.status == "WAITING_ON_CUSTOMER" }
        awaiting.firstOrNull()?.let { first ->
            item {
                ActionCard(Icons.AutoMirrored.Filled.Chat,
                    title = if (awaiting.size == 1) "We need your reply" else "${awaiting.size} requests need your reply",
                    about = first.reference, amount = "", note = first.subject,
                    button = if (awaiting.size == 1) "Read and reply" else "Open the latest") { go.ticket(first.id) }
            }
        }
        val topics = view.categories.filter { it.articles > 0 }
        if (topics.isNotEmpty()) {
            item { SectionTitle("Browse by topic") }
            items(topics.chunked(2), key = { "t-" + it.first().code }) { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { c -> TopicTile(c, Modifier.weight(1f).fillMaxHeight()) { go.articles(null, c.code) } }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item { SectionTitle("Your requests") }
        if (view.tickets.content.isEmpty()) {
            item { EmptyCard(Icons.AutoMirrored.Filled.Chat, "No requests yet", "Ask our support team anything with New request. Their replies appear here.") }
        } else {
            item { RowsCard(view.tickets.content) { t -> TicketRow(t) { go.ticket(t.id) } } }
        }
        if (view.popular.isNotEmpty()) {
            item { SectionTitle("Popular articles") }
            item { RowsCard(view.popular) { a -> ArticleRow(a) { go.article(a.slug) } } }
        }
        val popularIds = view.popular.map { it.id }.toSet()
        val fresh = view.recent.filter { it.id !in popularIds }
        if (fresh.isNotEmpty()) {
            item { SectionTitle("Recently updated") }
            item { RowsCard(fresh) { a -> ArticleRow(a) { go.article(a.slug) } } }
        }
    }
}

/** The article search, white on the dark header in light and dark. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, search: () -> Unit) = OutlinedTextField(
    value = query, onValueChange = onChange,
    placeholder = { Text("e.g. withdrawal, KYC, agreement") }, singleLine = true,
    trailingIcon = { IconButton(onClick = search) { Icon(Icons.Filled.Search, "Search help articles") } },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { search() }),
    shape = RoundedCornerShape(14.dp),
    colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
        focusedTextColor = OnboardingInk, unfocusedTextColor = OnboardingInk, cursorColor = OnboardingBrand,
        focusedPlaceholderColor = OnboardingInk.copy(alpha = 0.6f), unfocusedPlaceholderColor = OnboardingInk.copy(alpha = 0.6f),
        focusedTrailingIconColor = OnboardingBrand, unfocusedTrailingIconColor = OnboardingBrand,
        focusedBorderColor = Color.White, unfocusedBorderColor = Color.White,
    ),
    modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun TopicTile(c: KbCategory, modifier: Modifier, open: () -> Unit) = Card(
    onClick = open, modifier = modifier, shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Hint("${c.articles} article" + if (c.articles.toLong() == 1L) "" else "s")
    }
}

@Composable
private fun TicketRow(t: Ticket, open: () -> Unit) =
    ListRow(Icons.AutoMirrored.Filled.Chat, t.subject, "${t.reference} · ${formatDateTime(t.lastMessageAt ?: t.createdAt)}", open) {
        StatusChip(ticketStatusLabel(t.status), ticketTone(t.status))
    }

@Composable
private fun ArticleRow(a: ArticleSummary, open: () -> Unit) =
    ListRow(Icons.AutoMirrored.Filled.Article, a.title, a.summary.ifBlank { a.categoryName.orEmpty() }, open)

/** Help articles matching a search or in a topic. */
@Composable
fun ArticlesScreen(api: SeaLeaseApi, query: String?, category: String?, snackbar: SnackbarHostState, open: (String) -> Unit) {
    val loader = rememberLoader("articles-$query-$category") {
        coroutineScope {
            val found = async { api.articles(query = query, category = category, size = 50) }
            val categories = async { runCatching { api.kbCategories() }.getOrDefault(emptyList()) }
            found.await() to categories.await()
        }
    }
    LoadedList(loader, snackbar) { (page, categories) ->
        item {
            Hint(when {
                !query.isNullOrBlank() -> "${page.totalElements} result${if (page.totalElements == 1L) "" else "s"} for “$query”"
                category != null -> categories.firstOrNull { it.code == category }?.let { it.description ?: it.name } ?: "Articles"
                else -> "All articles"
            })
        }
        if (page.content.isEmpty()) item { EmptyCard(Icons.Filled.Search, "No articles found", "Try other words, or ask our support team with a new request.") }
        else item { RowsCard(page.content) { a -> ArticleRow(a) { open(a.slug) } } }
    }
}

/** An article's body, in the light Markdown the website writes it in: headings, lists and paragraphs. */
sealed interface ArticleBlock {
    data class Heading(val text: String, val major: Boolean) : ArticleBlock
    data class Bullets(val items: List<String>) : ArticleBlock
    data class Numbered(val items: List<String>) : ArticleBlock
    data class Paragraph(val lines: List<String>) : ArticleBlock
}

/** Splits an article into blocks as the website's ArticleBody does; nothing in it is ever treated as markup. */
internal fun articleBlocks(body: String): List<ArticleBlock> =
    body.replace("\r\n", "\n").split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }.map { block ->
        val lines = block.split("\n")
        when {
            lines.size == 1 && Regex("^#{1,3}\\s").containsMatchIn(block) ->
                ArticleBlock.Heading(block.replace(Regex("^#{1,3}\\s+"), ""), block.startsWith("# ") || block.startsWith("## "))
            lines.all { Regex("^[-*]\\s+").containsMatchIn(it) } -> ArticleBlock.Bullets(lines.map { it.replace(Regex("^[-*]\\s+"), "") })
            lines.all { Regex("^\\d+[.)]\\s+").containsMatchIn(it) } -> ArticleBlock.Numbered(lines.map { it.replace(Regex("^\\d+[.)]\\s+"), "") })
            else -> ArticleBlock.Paragraph(lines)
        }
    }

@Composable
fun ArticleScreen(api: SeaLeaseApi, slug: String, snackbar: SnackbarHostState, open: (String) -> Unit, ask: () -> Unit) {
    val loader = rememberLoader("article-$slug") { api.article(slug) }
    var voted by rememberSaveable { mutableStateOf(false) }
    LoadedList(loader, snackbar) { article: Article ->
        val a = article.summary
        item {
            OverviewHeader(Icons.AutoMirrored.Filled.Article, a.categoryName ?: "Help article", a.title,
                "Updated ${formatDate(a.updatedAt ?: a.publishedAt)}", MaterialTheme.typography.titleLarge)
        }
        item {
            PlainCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    articleBlocks(article.body).forEach { ArticleBlockView(it) }
                }
            }
        }
        item {
            FormSection(Icons.Filled.ThumbUp, "Was this article helpful?") {
                if (voted) Hint("Thanks: this helps us improve our articles.")
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true to "Yes", false to "No").forEach { (helpful, label) ->
                        OutlinedButton(onClick = {
                            loader.act(null, { api.articleFeedback(slug, helpful) }, onDone = { voted = true },
                                onError = { voted = true }, reload = false)
                        }, enabled = !loader.busy, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(48.dp)) { Text(label) }
                    }
                }
                TextButton(onClick = ask) { Text("Still need help? Ask our support team") }
            }
        }
        if (article.related.isNotEmpty()) {
            item { SectionTitle("Related articles") }
            item { RowsCard(article.related) { r -> ArticleRow(r) { open(r.slug) } } }
        }
    }
}

@Composable
private fun ArticleBlockView(block: ArticleBlock) {
    val body = MaterialTheme.typography.bodyMedium
    when (block) {
        is ArticleBlock.Heading -> Text(block.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp).semantics { heading() },
            style = if (block.major) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
        is ArticleBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { block.items.forEach { ListLine("•", it) } }
        is ArticleBlock.Numbered -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { block.items.forEachIndexed { i, it -> ListLine("${i + 1}.", it) } }
        is ArticleBlock.Paragraph -> Text(block.lines.joinToString("\n"), style = body)
    }
}

/** A list item whose later lines stay clear of its mark. */
@Composable
private fun ListLine(mark: String, text: String) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    Text(mark, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.widthIn(min = 24.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
}

// ------------------------------------------------------------------------------------------------- new request

/** What a request can be about: one of the investor's recent orders, withdrawals or investments. */
private data class Related(val type: String, val id: String, val label: String)

private data class NewTicketView(val categories: List<SupportCategory>, val related: List<Related>)

/** Up to three photos (screenshots, statements) for a request or a reply. */
@Composable
private fun Attachments(files: MutableList<PickedImage>, error: String?, onError: (String?) -> Unit) {
    files.forEachIndexed { i, f ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            f.preview?.let { Image(it.asImageBitmap(), contentDescription = "Attachment ${i + 1}", contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp)) }
            Text("Photo ${i + 1} · ${f.upload.bytes.size / 1024} KB", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { files.removeAt(i) }) { Text("Remove") }
        }
    }
    if (files.size < MAX_ATTACHMENTS) {
        ImageField("Attach a photo (optional, up to $MAX_ATTACHMENTS)", null, error, onPicked = { picked ->
            if (picked != null) {
                // Each part needs its own file name.
                files.add(PickedImage(picked.upload.copyNamed("attachment-${files.size + 1}.jpg"), picked.preview))
                onError(null)
            }
        }, onError = { onError(it) })
    }
}

private const val MAX_ATTACHMENTS = 3

private fun com.sealease.app.data.UploadImage.copyNamed(name: String) = com.sealease.app.data.UploadImage(name, mimeType, bytes)

/** A new support request, optionally about one of the investor's records, with screenshots. */
@Composable
fun NewTicketScreen(api: SeaLeaseApi, snackbar: SnackbarHostState, opened: (String) -> Unit, openArticle: (String) -> Unit) {
    val loader = rememberLoader("new-ticket") {
        coroutineScope {
            val categories = async { api.supportCategories() }
            val orders = async { runCatching { api.orders().content }.getOrDefault(emptyList()) }
            val withdrawals = async { runCatching { api.myWithdrawals().content }.getOrDefault(emptyList()) }
            val holdings = async { runCatching { api.portfolio().holdings }.getOrDefault(emptyList()) }
            NewTicketView(categories.await(), buildList {
                orders.await().forEach { add(Related("ORDER", it.id, "Order ${it.orderNumber} · ${formatMoney(it.total)}")) }
                withdrawals.await().forEach { add(Related("WITHDRAWAL", it.id, "Withdrawal ${it.reference} · ${formatMoney(it.amount)}")) }
                holdings.await().forEach { add(Related("HOLDING", it.id, "${it.productTitle ?: "Investment"} · ${formatMoney(it.amount)}")) }
            })
        }
    }
    var subject by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var subcategory by rememberSaveable { mutableStateOf<String?>(null) }
    var relatedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var message by rememberSaveable { mutableStateOf("") }
    val files = remember { mutableStateListOf<PickedImage>() }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var suggestions by remember { mutableStateOf<List<ArticleSummary>>(emptyList()) }

    // Articles that may answer the question, as the subject is typed.
    LaunchedEffect(subject) {
        if (subject.trim().length < 4) { suggestions = emptyList(); return@LaunchedEffect }
        delay(400)
        suggestions = runCatching { api.articles(query = subject, size = 3).content }.getOrDefault(emptyList())
    }

    LoadedList(loader, snackbar) { view ->
        item {
            FormSection(Icons.AutoMirrored.Filled.HelpOutline, "What do you need help with?", "Our support team replies in the app") {
                OutlinedTextField(subject, { subject = it.take(200); errors = errors - "subject" }, label = { Text("Subject") }, singleLine = true,
                    isError = errors["subject"] != null, supportingText = errors["subject"]?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth())
                if (suggestions.isNotEmpty()) {
                    Hint("These articles may answer it straight away:")
                    suggestions.forEach { a -> TextButton(onClick = { openArticle(a.slug) }) { Text(a.title) } }
                }
                val top = TICKET_CATEGORIES
                PickerField("What is it about?", categoryLabel(category), top, { it.second }, {
                    if (it.first != category) { category = it.first; subcategory = null }
                    errors = errors - "category"
                }, error = errors["category"])
                val parent = view.categories.firstOrNull { it.parentId == null && it.category == category }
                val subs = view.categories.filter { it.parentId != null && it.active && (it.parentId == parent?.id || (parent == null && it.category == category)) }
                    .sortedBy { it.sortOrder }
                if (subs.isNotEmpty()) {
                    PickerField("Topic (optional)", subs.firstOrNull { it.id == subcategory }?.name.orEmpty(), subs, { it.name }, { subcategory = it.id })
                }
                if (view.related.isNotEmpty()) {
                    val options = listOf(Related("", "", "Nothing in particular")) + view.related
                    PickerField("About one of these (optional)", view.related.firstOrNull { "${it.type}:${it.id}" == relatedKey }?.label.orEmpty(),
                        options, { it.label }, { relatedKey = if (it.type.isEmpty()) null else "${it.type}:${it.id}" })
                }
            }
        }
        item {
            FormSection(Icons.Filled.Edit, "Tell us more", "You can attach screenshots or statements") {
                OutlinedTextField(message, { message = it.take(8000); errors = errors - "message" }, label = { Text("Message") }, minLines = 5,
                    isError = errors["message"] != null, supportingText = errors["message"]?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth())
                Attachments(files, errors["files"]) { e -> errors = if (e == null) errors - "files" else errors + ("files" to e) }
            }
        }
        item {
            OnboardingButton(if (loader.busy) "Sending…" else "Send request", enabled = !loader.busy) {
                errors = buildMap {
                    if (subject.trim().length < 3) put("subject", "Give your question a short subject")
                    if (category == null) put("category", "Choose what it is about")
                    if (message.isBlank()) put("message", "Describe what you need")
                }
                if (errors.isNotEmpty()) return@OnboardingButton
                val related = view.related.firstOrNull { "${it.type}:${it.id}" == relatedKey }
                loader.act(null, {
                    api.openTicket(subject, category!!, subcategory, related?.type, related?.id, message, files.map { it.upload })
                }, onDone = { detail -> opened(detail.ticket.id) }, onError = { e ->
                    errors = e.fieldErrors.ifEmpty { mapOf("message" to e.message.orEmpty()) }
                }, reload = false)
            }
        }
        // The button is below the fields: say here too when something above needs fixing.
        if (errors.isNotEmpty()) {
            item { Text("Please check the fields marked in red above.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

// ------------------------------------------------------------------------------------------------- one request

private data class TicketView(val detail: TicketDetail, val feedback: TicketFeedback?)

/** One support request: where it stands, the conversation, and replying, reopening, closing or rating it. */
@Composable
fun SupportTicketScreen(api: SeaLeaseApi, id: String, snackbar: SnackbarHostState, openAttachment: (attachmentId: String, name: String, type: String) -> Unit, newTicket: () -> Unit) {
    val loader = rememberLoader("support-ticket-$id") {
        val detail = api.myTicket(id)
        val finished = detail.ticket.status == "RESOLVED" || detail.ticket.status == "CLOSED"
        TicketView(detail, if (finished) runCatching { api.ticketFeedback(id) }.getOrNull() else null)
    }
    RefreshOnResume(loader)
    var closing by remember { mutableStateOf(false) }
    LoadedList(loader, snackbar) { view ->
        val t = view.detail.ticket
        val finished = t.status == "RESOLVED" || t.status == "CLOSED"
        val agent = view.detail.events.lastOrNull { it.type == "ASSIGNED" }?.agentName
        item {
            OverviewHeader(Icons.AutoMirrored.Filled.Chat, t.reference, t.subject,
                listOfNotNull(categoryLabel(t.category), t.subcategoryName, t.relatedLabel).joinToString(" · "), MaterialTheme.typography.titleLarge)
        }
        item {
            PlainCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        StatusChip(ticketStatusLabel(t.status), ticketTone(t.status))
                    }
                    StatusTracker(t, agent)
                }
            }
        }
        item { SectionTitle("Conversation") }
        items(timeline(view.detail), key = { it.first }) { (_, entry) ->
            when (entry) {
                is TicketMessage -> MessageBubble(entry) { att -> openAttachment(att.id, att.filename, att.contentType) }
                is TicketEvent -> Text("${describeEvent(entry)}\n${formatDateTime(entry.createdAt)}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            }
        }
        if (finished) {
            item {
                val given = view.feedback
                if (given != null) Notice(Tone.NEUTRAL, "You rated this request ${given.rating}/5. Thank you.")
                else RatingCard(loader) { rating, comment -> api.rateTicket(id, rating, comment) }
            }
            item {
                if (t.reopenableUntil != null) {
                    ReplyCard("Still need help?",
                        "You can reopen this request until ${formatDateTime(t.reopenableUntil)}, when it closes automatically. Tell us what is still wrong and it goes back to our support team.",
                        "Reopen request", "Request reopened. Our support team will get back to you.", loader, attachments = false,
                    ) { body, _ -> api.reopenTicket(id, body) }
                } else {
                    Notice(Tone.NEUTRAL) {
                        Text("This request is closed and cannot be reopened.")
                        TextButton(onClick = newTicket) { Text("Open a new one") }
                    }
                }
            }
            if (t.status == "RESOLVED") {
                item { TextButton(onClick = { closing = true }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("All sorted? Close request") } }
            }
        } else {
            item {
                ReplyCard("Reply", null, "Send", "Sent.", loader, attachments = true) { body, files -> api.replyToTicket(id, body, files) }
            }
            item { TextButton(onClick = { closing = true }, enabled = !loader.busy, modifier = Modifier.fillMaxWidth()) { Text("All sorted? Close request") } }
        }
    }
    if (closing) {
        ConfirmDialog("Close this request?", "A closed request cannot be reopened.", "Close request",
            onDismiss = { closing = false },
            onConfirm = { closing = false; loader.act("Request closed.", { api.closeTicket(id) }) })
    }
}

/** Messages and updates in time order. */
private fun timeline(detail: TicketDetail): List<Pair<String, Any>> =
    (detail.messages.map { Triple(it.createdAt, "m-" + it.id, it as Any) } + detail.events.filter { it.type != "OPENED" }.map { Triple(it.createdAt, "e-" + it.id, it as Any) })
        .sortedBy { it.first }.map { it.second to it.third }

@Composable
private fun StatusTracker(t: Ticket, agent: String?) {
    val current = when {
        t.status == "CLOSED" -> 3
        t.status == "RESOLVED" -> 2
        t.status != "NEW" || t.firstRespondedAt != null || agent != null -> 1
        else -> 0
    }
    Steps(listOf("Received", "In progress", "Resolved", "Closed").mapIndexed { i, s -> Step(s, done = i < current, current = i == current) })
    val working = agent?.let { "$it is looking into it and will reply here." } ?: "Our support team has your request and will reply here."
    Text(when (t.status) {
        "NEW" -> "We have received your request. Our support team will reply here."
        "WAITING_ON_INTERNAL" -> "$working We are checking a few details with another team."
        "ESCALATED" -> "A senior member of our team is looking into this and will reply here."
        "WAITING_ON_CUSTOMER" -> "We replied and are waiting for you. Reply below to continue."
        "RESOLVED" -> t.reopenableUntil?.let { "We think this is sorted. If not, reopen it below before ${formatDateTime(it)}, when it closes automatically." }
            ?: "We think this is sorted."
        "CLOSED" -> "This request is closed."
        else -> working
    }, style = MaterialTheme.typography.bodyMedium)
    Hint("Last update ${formatDateTime(t.lastMessageAt ?: t.createdAt)}")
}

/** A message as a chat bubble: the investor's own on the right in blue, our team's on the left. */
@Composable
private fun MessageBubble(m: TicketMessage, open: (com.sealease.app.data.TicketAttachment) -> Unit) {
    val mine = !m.fromStaff
    val corner = 18.dp
    Column(Modifier.fillMaxWidth().padding(start = if (mine) 40.dp else 0.dp, end = if (mine) 0.dp else 40.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Hint((if (mine) "You" else m.authorName ?: "SeaLease support") + " · " + formatDateTime(m.createdAt))
        Surface(
            color = if (mine) OnboardingBrand else MaterialTheme.colorScheme.surface,
            contentColor = if (mine) Color.White else MaterialTheme.colorScheme.onSurface,
            border = if (mine) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(corner, corner, if (mine) 4.dp else corner, if (mine) corner else 4.dp),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(m.body, style = MaterialTheme.typography.bodyMedium)
                m.attachments.forEach { a ->
                    Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { open(a) }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                        Text("${a.filename} (${formatBytes(a.sizeBytes)})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

internal fun formatBytes(bytes: Long): String =
    if (bytes < 1024 * 1024) "${maxOf(1, Math.round(bytes / 1024.0))} KB" else "%.1f MB".format(java.util.Locale.ROOT, bytes / 1024.0 / 1024.0)

@Composable
private fun ReplyCard(
    title: String,
    hint: String?,
    button: String,
    success: String,
    loader: Loader<*>,
    attachments: Boolean,
    send: suspend (String, List<com.sealease.app.data.UploadImage>) -> Any,
) {
    var body by rememberSaveable { mutableStateOf("") }
    val files = remember { mutableStateListOf<PickedImage>() }
    var error by remember { mutableStateOf<String?>(null) }
    var fileError by remember { mutableStateOf<String?>(null) }
    FormSection(Icons.Filled.Edit, title) {
        hint?.let { Hint(it) }
        OutlinedTextField(body, { body = it.take(8000); error = null }, minLines = 3, label = { Text("Message") },
            isError = error != null, supportingText = error?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth())
        if (attachments) Attachments(files, fileError) { fileError = it }
        OnboardingButton(if (loader.busy) "Sending…" else button, enabled = !loader.busy) {
            if (body.isBlank()) { error = "Write a message"; return@OnboardingButton }
            val uploads = files.map { it.upload }
            loader.act(success, { send(body, uploads) }, onDone = { body = ""; files.clear() },
                onError = { e -> error = e.fieldErrors["body"] ?: e.fieldErrors["reason"] ?: e.message })
        }
    }
}

@Composable
private fun RatingCard(loader: Loader<*>, rate: suspend (Int, String?) -> Any) {
    var rating by rememberSaveable { mutableStateOf(0) }
    var comment by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    FormSection(Icons.Filled.Star, "How did we do?", "Your rating helps us improve our support") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            (1..5).forEach { n ->
                IconButton(onClick = { rating = n; error = null }) {
                    Icon(if (n <= rating) Icons.Filled.Star else Icons.Outlined.StarOutline, "$n of 5",
                        tint = if (n <= rating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        OutlinedTextField(comment, { comment = it.take(1000) }, label = { Text("Comment (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        OnboardingButton("Send rating", enabled = !loader.busy) {
            if (rating == 0) { error = "Choose a rating"; return@OnboardingButton }
            loader.act("Thank you for your feedback.", { rate(rating, comment) }, onError = { e -> error = e.message })
        }
    }
}

// ------------------------------------------------------------------------------------------------- attachments

/** A request's attachment: a PDF opens in the PDF viewer, an image is shown here and can be saved. */
@Composable
fun AttachmentScreen(api: SeaLeaseApi, ticketId: String, attachmentId: String, name: String, type: String, snackbar: SnackbarHostState) {
    if (type == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)) {
        PdfScreen(name, snackbar) { api.ticketAttachment(ticketId, attachmentId) }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableStateOf(0) }
    val loaded = produceState<Result<ByteArray>?>(null, attempt) {
        value = null
        value = try { Result.success(api.ticketAttachment(ticketId, attachmentId).second) } catch (e: ApiException) { Result.failure(e) }
    }.value
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type.ifBlank { "application/octet-stream" })) { uri ->
        val bytes = loaded?.getOrNull() ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null }.getOrDefault(false) }
            snackbar.showSnackbar(if (ok) "Saved." else "Could not save the file.")
        }
    }
    when {
        loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        loaded.isFailure -> ErrorState(loaded.exceptionOrNull()?.message.orEmpty(), loading = false, onRetry = { attempt++ })
        else -> {
            val bytes = loaded.getOrThrow()
            val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { save.launch(name) }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
                if (bitmap != null) {
                    Image(bitmap.asImageBitmap(), contentDescription = name, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                } else {
                    Hint("This file cannot be shown here. Save it to open it with another app.")
                }
            }
        }
    }
}
