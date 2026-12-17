package com.sealease.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sealease.app.data.ApiException
import com.sealease.app.data.CurrentUser
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.data.Session
import com.sealease.app.data.SessionState
import com.sealease.app.ui.auth.CodeScreen
import com.sealease.app.ui.auth.RecoveryCodesScreen
import com.sealease.app.ui.auth.AuthFlow
import com.sealease.app.ui.auth.TemporaryPasswordScreen
import com.sealease.app.ui.auth.UnreachableScreen
import com.sealease.app.ui.common.ErrorState
import com.sealease.app.ui.common.PdfScreen
import com.sealease.app.ui.invest.PlanScreen
import com.sealease.app.ui.invest.PlansScreen
import com.sealease.app.ui.investor.AgreementScreen
import com.sealease.app.ui.investor.HomeActions
import com.sealease.app.ui.investor.InvestorHomeScreen
import com.sealease.app.ui.investor.RequestWithdrawalScreen
import com.sealease.app.ui.investor.EarningsActions
import com.sealease.app.ui.investor.EarningsScreen
import com.sealease.app.ui.investor.ReferralLevelScreen
import com.sealease.app.ui.investor.ReferralsScreen
import com.sealease.app.ui.investor.StatementsScreen
import com.sealease.app.ui.investor.statementFileName
import com.sealease.app.ui.investor.WithdrawalsActions
import com.sealease.app.ui.account.AccountActions
import com.sealease.app.ui.account.AccountScreen
import com.sealease.app.ui.account.NotificationSettingsScreen
import com.sealease.app.ui.account.PasswordScreen
import com.sealease.app.ui.account.PrivacyScreen
import com.sealease.app.ui.support.ArticleScreen
import com.sealease.app.ui.support.ArticlesScreen
import com.sealease.app.ui.support.AttachmentScreen
import com.sealease.app.ui.support.NewTicketScreen
import com.sealease.app.ui.support.SupportActions
import com.sealease.app.ui.support.SupportScreen
import com.sealease.app.ui.support.SupportTicketScreen
import com.sealease.app.data.IncomingLinks
import android.net.Uri
import com.sealease.app.ui.account.BankAccountsScreen
import com.sealease.app.ui.account.EmailScreen
import com.sealease.app.ui.account.PersonalDetailsScreen
import com.sealease.app.ui.account.VerificationScreen
import com.sealease.app.ui.orders.InvoiceScreen
import com.sealease.app.ui.orders.OrderScreen
import com.sealease.app.ui.orders.OrdersScreen
import com.sealease.app.ui.investor.PortfolioScreen
import com.sealease.app.ui.investor.WithdrawalDetailScreen
import com.sealease.app.ui.investor.WithdrawalsScreen
import com.sealease.app.ui.notifications.NotificationsScreen
import com.sealease.app.ui.staff.KycDetailScreen
import com.sealease.app.ui.staff.KycQueueScreen
import com.sealease.app.ui.staff.StaffHomeScreen
import com.sealease.app.ui.staff.StaffWithdrawalScreen
import com.sealease.app.ui.staff.TicketQueueScreen
import com.sealease.app.ui.staff.TicketScreen
import com.sealease.app.ui.staff.WithdrawalQueueScreen
import com.sealease.app.ui.staff.reviewsKyc
import com.sealease.app.ui.staff.seesTickets
import com.sealease.app.ui.staff.seesWithdrawals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How often the open app checks for new notifications, as the web bell does. */
private const val POLL_MS = 15_000L

/** Picks the screen for where the session is: signing in, a two-step code, or the app itself. */
@Composable
fun SeaLeaseRoot(session: Session, api: SeaLeaseApi) {
    val state by session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    when (val s = state) {
        SessionState.Starting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        SessionState.Unreachable -> UnreachableScreen(onRetry = { scope.launch { session.restore() } }, onSignOut = { scope.launch { session.signOut() } })
        is SessionState.SignedOut -> AuthFlow(api, session, s.notice)
        is SessionState.NeedsCode -> CodeScreen(session, s)
        is SessionState.ShowRecoveryCodes -> RecoveryCodesScreen(session, s)
        is SessionState.SignedIn -> when {
            s.user.passwordChangeRequired -> TemporaryPasswordScreen(api, session)
            else -> SignedInApp(session, api, s.user)
        }
    }
}

/** Titles of the screens that are not tabs. */
private val TITLES = mapOf(
    "plan/{id}" to "Plan",
    Routes.ORDERS to "Orders",
    "order/{id}" to "Order",
    "invoice/{id}" to "Invoice",
    "invoice-pdf/{id}" to "Invoice",
    "agreement/{id}" to "Agreement",
    "agreement-pdf/{id}" to "Agreement",
    "withdrawal/{id}" to "Withdrawal",
    "withdrawal-receipt/{id}" to "Receipt",
    Routes.ACCOUNT to "Account",
    Routes.EMAIL to "Email address",
    Routes.PERSONAL to "Personal details",
    Routes.VERIFICATION to "Identity verification",
    Routes.BANK_ACCOUNTS to "Bank accounts",
    Routes.WITHDRAW to "Withdraw",
    Routes.EARNINGS to "Earnings",
    Routes.SUPPORT to "Help & support",
    Routes.NEW_TICKET to "New support request",
    "support-ticket/{id}" to "Support request",
    "support-attachment/{ticket}/{attachment}?name={name}&type={type}" to "Attachment",
    "articles?q={q}&category={category}" to "Help articles",
    "article/{slug}" to "Help article",
    Routes.NOTIFICATION_SETTINGS to "Notifications",
    Routes.PASSWORD to "Password",
    Routes.PRIVACY to "Privacy",
    Routes.STATEMENTS to "Statements",
    "statement-pdf/{from}/{to}" to "Statement",
    Routes.REFERRALS to "Referrals",
    "referral-level/{level}" to "Referral level",
)

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private object Routes {
    const val HOME = "home"
    const val PLANS = "plans"
    const val ACCOUNT = "account"
    const val EMAIL = "email"
    const val PERSONAL = "personal"
    const val VERIFICATION = "verification"
    const val BANK_ACCOUNTS = "bank-accounts"
    const val WITHDRAW = "withdraw"
    const val EARNINGS = "earnings"
    const val SUPPORT = "support"
    const val NEW_TICKET = "support-new"
    const val NOTIFICATION_SETTINGS = "settings-notifications"
    const val PASSWORD = "settings-password"
    const val PRIVACY = "settings-privacy"
    const val STATEMENTS = "statements"
    const val REFERRALS = "referrals"
    const val ORDERS = "orders"
    const val PORTFOLIO = "portfolio"
    const val WITHDRAWALS = "withdrawals"
    const val NOTIFICATIONS = "notifications"
    const val KYC = "kyc"
    const val QUEUE = "withdrawal-queue"
    const val TICKETS = "tickets"
}

/** The tabs a user gets: an investor's own money, or the staff queues their permissions allow. */
private fun tabsFor(user: CurrentUser): List<Tab> = buildList {
    add(Tab(Routes.HOME, "Home", Icons.Filled.Home))
    if (user.isInvestor) {
        add(Tab(Routes.PLANS, "Invest", Icons.AutoMirrored.Filled.TrendingUp))
        add(Tab(Routes.PORTFOLIO, "Portfolio", Icons.Filled.PieChart))
        add(Tab(Routes.WITHDRAWALS, "Withdrawals", Icons.Filled.Payments))
    } else {
        if (user.reviewsKyc()) add(Tab(Routes.KYC, "KYC", Icons.Filled.Badge))
        if (user.seesWithdrawals()) add(Tab(Routes.QUEUE, "Withdrawals", Icons.Filled.Payments))
        if (user.seesTickets()) add(Tab(Routes.TICKETS, "Support", Icons.Filled.SupportAgent))
    }
    add(Tab(Routes.NOTIFICATIONS, "Alerts", Icons.Filled.Notifications))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedInApp(session: Session, api: SeaLeaseApi, user: CurrentUser) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val tabs = remember(user) { tabsFor(user) }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val tab = tabs.firstOrNull { it.route == route }

    // The badge: now, then every POLL_MS while the app is on screen. Failures keep the last count.
    var unread by remember { mutableIntStateOf(0) }
    var unreadVersion by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(unreadVersion) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try { unread = api.unreadCount().unread } catch (_: ApiException) { }
                delay(POLL_MS)
            }
        }
    }

    // A link from an email while signed in: an email confirmation is done here; sign-up links have nothing to do.
    val pendingLink by IncomingLinks.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingLink) {
        when (val link = IncomingLinks.take() ?: return@LaunchedEffect) {
            is IncomingLinks.Link.VerifyEmail -> link.token?.let { token ->
                val confirmed = try { api.verifyEmailToken(token); true } catch (_: ApiException) { false }
                if (confirmed) session.refreshUser()
                snackbar.showSnackbar(if (confirmed) "Your email address is confirmed."
                    else if (user.emailVerified) "Your email address is already confirmed." else "That link is invalid or has expired. Ask for a new email in Account.")
            }
            is IncomingLinks.Link.ResetPassword -> snackbar.showSnackbar("You are signed in. To change your password, use Account › Password.")
            else -> snackbar.showSnackbar("You are already signed in.")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tab?.label?.takeIf { route != Routes.HOME } ?: TITLES[route] ?: "SeaLease") },
                navigationIcon = {
                    if (tab == null && nav.previousBackStackEntry != null) {
                        IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    }
                },
                actions = {
                    if (user.isInvestor) {
                        IconButton(onClick = { nav.navigate(Routes.ACCOUNT) { launchSingleTop = true } }) { Icon(Icons.Filled.AccountCircle, "Account") }
                    } else {
                        IconButton(onClick = { scope.launch { session.signOut() } }) { Icon(Icons.AutoMirrored.Filled.Logout, "Sign out") }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    val badge = t.route == Routes.NOTIFICATIONS && unread > 0
                    NavigationBarItem(
                        selected = t.route == route,
                        onClick = { nav.openTab(t.route) },
                        // The bar hides the icon (and so the badge) from screen readers: say the count on the tab.
                        modifier = if (badge) Modifier.semantics { contentDescription = "${t.label}, $unread unread" } else Modifier,
                        label = { Text(t.label) },
                        icon = {
                            if (badge) {
                                BadgedBox(badge = { Badge { Text(if (unread > 99) "99+" else "$unread") } }) { Icon(t.icon, null) }
                            } else {
                                Icon(t.icon, null)
                            }
                        },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        // Edge to edge, the window is not resized for the keyboard: make room for it here, so the field being typed in
        // scrolls into view above it. consumeWindowInsets keeps the bottom bar's height from being counted twice.
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            composable(Routes.HOME) {
                if (user.isInvestor) InvestorHomeScreen(api, user, snackbar, HomeActions(
                    withdrawals = { nav.openTab(Routes.WITHDRAWALS) },
                    invest = { nav.openTab(Routes.PLANS) },
                    orders = { nav.navigate(Routes.ORDERS) },
                    order = { id -> nav.navigate("order/$id") },
                    agreement = { id -> nav.navigate("agreement/$id") },
                    account = { nav.navigate(Routes.ACCOUNT) },
                    earnings = { nav.navigate(Routes.EARNINGS) },
                    referrals = { nav.navigate(Routes.REFERRALS) },
                ))
                else StaffHomeScreen(api, user, snackbar,
                    openKyc = { nav.openTab(Routes.KYC) }, openWithdrawals = { nav.openTab(Routes.QUEUE) }, openTickets = { nav.openTab(Routes.TICKETS) })
            }
            composable(Routes.NOTIFICATIONS) {
                NotificationsScreen(api, snackbar, onUnreadChanged = { unreadVersion++ }, openLink = { link -> nav.openLink(link, user) })
            }
            // Investor
            composable(Routes.PORTFOLIO) {
                PortfolioScreen(
                    api, snackbar,
                    invest = { nav.openTab(Routes.PLANS) },
                    orders = { nav.navigate(Routes.ORDERS) },
                    openAgreement = { id -> nav.navigate("agreement/$id") },
                    openAgreementPdf = { id -> nav.navigate("agreement-pdf/$id") },
                )
            }
            composable(Routes.PLANS) { PlansScreen(api, snackbar) { id -> nav.navigate("plan/$id") } }
            composable("plan/{id}") {
                PlanScreen(
                    api, it.id(), snackbar,
                    // The plan screen gives way to the order: Back from the order goes to the plans.
                    openOrder = { orderId -> nav.navigate("order/$orderId") { popUpTo("plan/{id}") { inclusive = true } } },
                    openVerification = { nav.navigate(Routes.VERIFICATION) },
                )
            }
            composable(Routes.ORDERS) {
                OrdersScreen(api, snackbar, open = { id -> nav.navigate("order/$id") }, invest = { nav.openTab(Routes.PLANS) })
            }
            composable("order/{id}") {
                val id = it.id()
                OrderScreen(api, id, snackbar, openInvoice = { nav.navigate("invoice/$id") }, openPortfolio = { nav.openTab(Routes.PORTFOLIO) })
            }
            composable("invoice/{id}") {
                val id = it.id()
                InvoiceScreen(api, id, snackbar, openPdf = { nav.navigate("invoice-pdf/$id") })
            }
            composable("invoice-pdf/{id}") { PdfScreen("SeaLease-invoice.pdf", snackbar) { api.invoicePdf(it.id()) } }
            composable("agreement/{id}") {
                val id = it.id()
                AgreementScreen(
                    api, id, snackbar,
                    openPdf = { nav.navigate("agreement-pdf/$id") },
                    accepted = { number ->
                        nav.popBackStack()
                        scope.launch {
                            snackbar.showSnackbar("Agreement $number accepted. Your term starts at the next full hour.")
                        }
                    },
                )
            }
            composable("agreement-pdf/{id}") { PdfScreen("SeaLease-agreement.pdf", snackbar) { api.agreementPdf(it.id()) } }
            composable(Routes.WITHDRAWALS) {
                WithdrawalsScreen(api, snackbar, WithdrawalsActions(
                    open = { id -> nav.navigate("withdrawal/$id") },
                    request = { nav.navigate(Routes.WITHDRAW) },
                    verify = { nav.navigate(Routes.VERIFICATION) },
                    bankAccounts = { nav.navigate(Routes.BANK_ACCOUNTS) },
                ))
            }
            composable(Routes.WITHDRAW) {
                RequestWithdrawalScreen(
                    api, snackbar,
                    // The request gives way to the withdrawal it made: Back goes to the withdrawals.
                    submitted = { id ->
                        nav.navigate("withdrawal/$id") { popUpTo(Routes.WITHDRAW) { inclusive = true } }
                        scope.launch { snackbar.showSnackbar("Withdrawal submitted. We will notify you at every step.") }
                    },
                    addBankAccount = { nav.navigate(Routes.BANK_ACCOUNTS) },
                )
            }
            composable("withdrawal/{id}") {
                val id = it.id()
                WithdrawalDetailScreen(api, id, snackbar, openReceipt = { nav.navigate("withdrawal-receipt/$id") })
            }
            composable("withdrawal-receipt/{id}") { PdfScreen("SeaLease-withdrawal-receipt.pdf", snackbar) { api.withdrawalReceipt(it.id()) } }
            // Earnings, statements, referrals
            composable(Routes.EARNINGS) {
                EarningsScreen(api, snackbar, EarningsActions(
                    withdrawals = { nav.openTab(Routes.WITHDRAWALS) },
                    statements = { nav.navigate(Routes.STATEMENTS) },
                    referrals = { nav.navigate(Routes.REFERRALS) },
                    portfolio = { nav.openTab(Routes.PORTFOLIO) },
                ))
            }
            composable(Routes.STATEMENTS) { StatementsScreen(api, snackbar, openPdf = { from, to -> nav.navigate("statement-pdf/$from/$to") }) }
            composable("statement-pdf/{from}/{to}") {
                val from = it.arguments?.getString("from").orEmpty()
                val to = it.arguments?.getString("to").orEmpty()
                PdfScreen(statementFileName(from, to, "pdf"), snackbar) { api.statementFile(from, to, "pdf") }
            }
            composable(Routes.REFERRALS) { ReferralsScreen(api, snackbar, openLevel = { level -> nav.navigate("referral-level/$level") }) }
            composable("referral-level/{level}") {
                val level = it.arguments?.getString("level")?.toIntOrNull()?.coerceIn(1, 4) ?: 1
                ReferralLevelScreen(api, level, snackbar)
            }
            // Account
            composable(Routes.ACCOUNT) {
                AccountScreen(api, user, snackbar, AccountActions(
                    email = { nav.navigate(Routes.EMAIL) },
                    personal = { nav.navigate(Routes.PERSONAL) },
                    verification = { nav.navigate(Routes.VERIFICATION) },
                    bankAccounts = { nav.navigate(Routes.BANK_ACCOUNTS) },
                    earnings = { nav.navigate(Routes.EARNINGS) },
                    statements = { nav.navigate(Routes.STATEMENTS) },
                    referrals = { nav.navigate(Routes.REFERRALS) },
                    support = { nav.navigate(Routes.SUPPORT) },
                    notifications = { nav.navigate(Routes.NOTIFICATION_SETTINGS) },
                    password = { nav.navigate(Routes.PASSWORD) },
                    privacy = { nav.navigate(Routes.PRIVACY) },
                    signOut = { scope.launch { session.signOut() } },
                ))
            }
            composable(Routes.EMAIL) { EmailScreen(api, session, user, snackbar, done = { nav.popBackStack() }) }
            composable(Routes.PERSONAL) {
                PersonalDetailsScreen(api, snackbar, next = { nav.navigate(Routes.VERIFICATION) { popUpTo(Routes.PERSONAL) { inclusive = true } } })
            }
            composable(Routes.VERIFICATION) {
                VerificationScreen(api, snackbar,
                    openPersonal = { nav.navigate(Routes.PERSONAL) },
                    next = { nav.navigate(Routes.BANK_ACCOUNTS) { popUpTo(Routes.VERIFICATION) { inclusive = true } } })
            }
            // Help and settings
            composable(Routes.SUPPORT) {
                SupportScreen(api, snackbar, SupportActions(
                    ticket = { id -> nav.navigate("support-ticket/$id") },
                    newTicket = { nav.navigate(Routes.NEW_TICKET) },
                    articles = { q, category -> nav.navigate("articles?q=${Uri.encode(q.orEmpty())}&category=${Uri.encode(category.orEmpty())}") },
                    article = { slug -> nav.navigate("article/${Uri.encode(slug)}") },
                ))
            }
            composable("articles?q={q}&category={category}") {
                ArticlesScreen(api, it.arguments?.getString("q")?.ifEmpty { null }, it.arguments?.getString("category")?.ifEmpty { null }, snackbar,
                    open = { slug -> nav.navigate("article/${Uri.encode(slug)}") })
            }
            composable("article/{slug}") {
                ArticleScreen(api, it.arguments?.getString("slug").orEmpty(), snackbar,
                    open = { slug -> nav.navigate("article/${Uri.encode(slug)}") }, ask = { nav.navigate(Routes.NEW_TICKET) })
            }
            composable(Routes.NEW_TICKET) {
                NewTicketScreen(api, snackbar,
                    // The new request takes the form's place: Back goes to Help & support.
                    opened = { id ->
                        nav.navigate("support-ticket/$id") { popUpTo(Routes.NEW_TICKET) { inclusive = true } }
                        scope.launch { snackbar.showSnackbar("Request sent. Our support team will reply here.") }
                    },
                    openArticle = { slug -> nav.navigate("article/${Uri.encode(slug)}") })
            }
            composable("support-ticket/{id}") {
                val id = it.id()
                SupportTicketScreen(api, id, snackbar,
                    openAttachment = { attachment, name, type ->
                        nav.navigate("support-attachment/$id/$attachment?name=${Uri.encode(name)}&type=${Uri.encode(type)}")
                    },
                    newTicket = { nav.navigate(Routes.NEW_TICKET) })
            }
            composable("support-attachment/{ticket}/{attachment}?name={name}&type={type}") {
                val a = it.arguments
                AttachmentScreen(api, a?.getString("ticket").orEmpty(), a?.getString("attachment").orEmpty(),
                    a?.getString("name").orEmpty().ifEmpty { "attachment" }, a?.getString("type").orEmpty(), snackbar)
            }
            composable(Routes.NOTIFICATION_SETTINGS) { NotificationSettingsScreen(api, snackbar) }
            composable(Routes.PASSWORD) { PasswordScreen(api, session, snackbar, done = { nav.popBackStack() }) }
            composable(Routes.PRIVACY) { PrivacyScreen(api, snackbar) }
            composable(Routes.BANK_ACCOUNTS) { BankAccountsScreen(api, snackbar, openVerification = { nav.navigate(Routes.VERIFICATION) }) }
            // Staff
            composable(Routes.KYC) { KycQueueScreen(api, snackbar) { id -> nav.navigate("kyc/$id") } }
            composable("kyc/{id}") { KycDetailScreen(api, user, it.id(), snackbar, done = { nav.popBackStack() }) }
            composable(Routes.QUEUE) { WithdrawalQueueScreen(api, snackbar) { id -> nav.navigate("staff-withdrawal/$id") } }
            composable("staff-withdrawal/{id}") { StaffWithdrawalScreen(api, user, it.id(), snackbar) }
            composable(Routes.TICKETS) { TicketQueueScreen(api, snackbar) { id -> nav.navigate("ticket/$id") } }
            composable("ticket/{id}") { TicketScreen(api, user, it.id(), snackbar) }
        }
    }
}

private fun androidx.navigation.NavBackStackEntry.id(): String = arguments?.getString("id").orEmpty()

/**
 * Switches tab the usual way: one copy of each tab, keeping each tab's place. Two exceptions. Account, opened from the
 * top bar over any tab, belongs to none: it is closed, not kept as that tab's place. And Home always shows Home: popping
 * up to Home with saveState files what was popped under Home too, so restoring Home's "place" brought back whatever had
 * been open over it (Account, Orders) and the Home tab could never reach Home itself.
 */
private fun NavHostController.openTab(route: String) {
    popBackStack(Routes.ACCOUNT, inclusive = true)
    val home = graph.findStartDestination().id
    if (route == Routes.HOME) {
        // Keeps the place of the tab being left, as switching to any other tab does; nothing restores it for Home.
        popBackStack(home, inclusive = false, saveState = true)
        return
    }
    navigate(route) {
        popUpTo(home) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private val ID = "[0-9a-fA-F-]{36}"

/**
 * Opens a notification's web link in the app when there is a screen for it; the rest stay in the list.
 * Investor links are /withdrawals/{id}, /orders/{id}, /invest/{id}, /portfolio/{id}/agreement, /orders, /portfolio, the
 * profile pages, /withdrawals, /earnings, /statements and /referrals (with its levels);
 * staff links are /platform/{kyc,withdrawals,support}/{id}.
 */
private fun NavHostController.openLink(link: String, user: CurrentUser) {
    val path = link.substringBefore('?').trimEnd('/')
    fun match(prefix: String) = Regex("^$prefix/($ID)$").find(path)?.groupValues?.get(1)
    val route = when {
        user.isInvestor -> match("/withdrawals")?.let { "withdrawal/$it" }
            ?: match("/orders")?.let { "order/$it" }
            ?: match("/invest")?.let { "plan/$it" }
            ?: Regex("^/portfolio/($ID)/agreement$").find(path)?.groupValues?.get(1)?.let { "agreement/$it" }
            ?: Routes.ORDERS.takeIf { path == "/orders" }
            ?: Routes.PORTFOLIO.takeIf { path == "/portfolio" }
            ?: Routes.VERIFICATION.takeIf { path == "/profile/verification" }
            ?: Routes.BANK_ACCOUNTS.takeIf { path == "/profile/bank-accounts" }
            ?: Routes.PERSONAL.takeIf { path == "/profile" }
            ?: Routes.WITHDRAWALS.takeIf { path == "/withdrawals" }
            ?: Routes.EARNINGS.takeIf { path == "/earnings" }
            ?: match("/support")?.let { "support-ticket/$it" }
            ?: Routes.SUPPORT.takeIf { path == "/support" }
            ?: Routes.NEW_TICKET.takeIf { path == "/support/new" }
            ?: Regex("^/support/articles/([a-z0-9-]{1,200})$").find(path)?.groupValues?.get(1)?.let { "article/$it" }
            ?: Routes.PRIVACY.takeIf { path == "/settings/privacy" }
            ?: Routes.NOTIFICATION_SETTINGS.takeIf { path == "/settings/notifications" }
            ?: Routes.PASSWORD.takeIf { path == "/settings/password" }
            ?: Routes.STATEMENTS.takeIf { path == "/statements" }
            ?: Routes.REFERRALS.takeIf { path == "/referrals" || path.startsWith("/referrals/members/") }
            ?: Regex("^/referrals/levels/([1-4])$").find(path)?.groupValues?.get(1)?.let { "referral-level/$it" }
        else -> match("/platform/withdrawals")?.takeIf { user.seesWithdrawals() }?.let { "staff-withdrawal/$it" }
            ?: match("/platform/kyc")?.takeIf { user.reviewsKyc() }?.let { "kyc/$it" }
            ?: match("/platform/support")?.takeIf { user.seesTickets() }?.let { "ticket/$it" }
    } ?: return
    if (route == Routes.PORTFOLIO || route == Routes.WITHDRAWALS) openTab(route) else navigate(route)
}
