package com.sealease.app.data

import kotlinx.serialization.Serializable

/*
 * Mirrors of the backend's API contracts, only the fields the app shows. Unknown fields are ignored (see Json in
 * ApiClient), and fields the backend may leave out or send as null default to null, so a newer backend does not break
 * an older app. The frontend's src/types/ hold the same shapes in TypeScript.
 */

// ---------- Common ----------

@Serializable
data class Money(val amount: String, val currency: String)

/** The platform's public track record (GET /api/v1/public/stats), counted from the books. */
@Serializable
data class PlatformStats(
    val paidToInvestors: Money,
    val investors: Long = 0,
    val units: Long = 0,
    /** Missing from an older backend. */
    val invested: Money? = null,
)

@Serializable
data class PageResponse<T>(
    val content: List<T> = emptyList(),
    val page: Int = 0,
    val size: Int = 0,
    val totalElements: Long = 0,
    val totalPages: Int = 0,
    val first: Boolean = true,
    val last: Boolean = true,
)

@Serializable
data class ApiFieldError(val field: String, val message: String)

@Serializable
data class ApiErrorBody(
    val status: Int = 0,
    val code: String? = null,
    val message: String? = null,
    val correlationId: String? = null,
    val fieldErrors: List<ApiFieldError>? = null,
)

// ---------- Auth ----------

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RefreshTokenRequest(val refreshToken: String)

/** The answer to a sign-in: tokens, or (two-step sign-in is on) mfaRequired with the second step's token and no tokens. */
@Serializable
data class LoginResponse(
    // Tokens
    val accessToken: String? = null,
    val accessTokenExpiresAt: String? = null,
    val refreshToken: String? = null,
    val refreshTokenExpiresAt: String? = null,
    val mfaRequired: Boolean = false,
    val mfaToken: String? = null,
    /** An investor, who may reset a lost authenticator by email; false for staff, who sign in on the website only. */
    val emailReset: Boolean = false,
    // Registration that must confirm its email address first: no tokens yet.
    val emailVerificationRequired: Boolean = false,
    val email: String? = null,
)

// ------------------------------------------------------------------------------------------------- sign-up and passwords

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val phoneCountry: String,
    val referralCode: String? = null,
    /** Always sent: a default would be left out of the JSON, and the backend requires it. */
    val acceptTerms: Boolean,
    /** The privacy notice version shown and agreed to; required once one is published. */
    val privacyNoticeVersion: Int? = null,
)

@Serializable
data class TokenRequest(val token: String)

/** Who an investor invitation is for, and from whom. */
@Serializable
data class InvitationDetails(val email: String, val firstName: String = "", val lastName: String = "", val invitedBy: String = "SeaLease", val expiresAt: String? = null)

@Serializable
data class AcceptInvitationRequest(
    val token: String,
    val password: String,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val phoneCountry: String,
    /** Always sent: a default would be left out of the JSON, and the backend requires it. */
    val acceptTerms: Boolean,
    val privacyNoticeVersion: Int? = null,
)

/** The account's own two-step sign-in. */
@Serializable
data class MfaStatus(val enabled: Boolean = false, val required: Boolean = false, val enrolledAt: String? = null, val recoveryCodesLeft: Int = 0)

@Serializable
data class MfaVerifyRequest(val mfaToken: String, val code: String)

@Serializable
data class MfaTokenRequest(val mfaToken: String)

@Serializable
data class MfaPasswordRequest(val password: String)

/** A new secret to add to an authenticator app; two-step sign-in is on once a code from it is confirmed. */
@Serializable
data class MfaSetup(val mfaToken: String, val secret: String, val otpauthUri: String)

@Serializable
data class MfaRecoveryCodes(val recoveryCodes: List<String> = emptyList())

@Serializable
data class EmailRequest(val email: String)

@Serializable
data class ResetPasswordRequest(val email: String, val code: String, val newPassword: String)

@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

/** A published version of a legal text (the privacy notice). */
@Serializable
data class TermsVersion(val id: String? = null, val version: Int, val title: String = "", val body: String? = null, val createdAt: String? = null)

@Serializable
data class PublicPrivacyNotice(val notice: TermsVersion? = null)

// ------------------------------------------------------------------------------------------------- settings and privacy

@Serializable
data class NotificationPreferencesRequest(val emailNotifications: Boolean, val smsNotifications: Boolean)

@Serializable
data class Correction(val firstName: String? = null, val lastName: String? = null, val dateOfBirth: String? = null, val nationality: String? = null)

/** CORRECTION, DELETION, CONSENT_WITHDRAWAL or COMPLAINT; OPEN, COMPLETED, DECLINED or CANCELLED. */
@Serializable
data class PrivacyRequest(
    val id: String,
    val type: String,
    val status: String,
    val details: String? = null,
    val correction: Correction? = null,
    val createdAt: String? = null,
    val dueAt: String? = null,
    val closedAt: String? = null,
    val response: String? = null,
    /** How it reached SeaLease when staff recorded it (EMAIL, PHONE, LETTER, IN_PERSON); null if made in the app. */
    val channel: String? = null,
)

@Serializable
data class Nominee(val name: String, val relationship: String, val phone: String? = null, val email: String? = null)

@Serializable
data class PrivacyConsentStatus(val version: Int? = null, val agreed: Boolean = false, val agreedAt: String? = null, val withdrawnAt: String? = null)

@Serializable
data class PrivacyOverview(val consent: PrivacyConsentStatus = PrivacyConsentStatus(), val requests: List<PrivacyRequest> = emptyList(), val nominee: Nominee? = null)

@Serializable
data class CreatePrivacyRequest(val type: String, val details: String? = null, val correction: Correction? = null)

@Serializable
data class PrivacyConsentRequest(val version: Int)

// ------------------------------------------------------------------------------------------------- support (customer)

@Serializable
data class TicketAttachment(val id: String, val filename: String, val contentType: String = "", val sizeBytes: Long = 0)

/** One update in a ticket's history, as the customer sees it. */
@Serializable
data class TicketEvent(
    val id: String,
    val type: String,
    val fromValue: String? = null,
    val toValue: String? = null,
    val byStaff: Boolean = false,
    val actorName: String? = null,
    val agentName: String? = null,
    val createdAt: String,
)

/** A category (parentId null) or subcategory for new requests. */
@Serializable
data class SupportCategory(
    val id: String,
    val parentId: String? = null,
    val category: String,
    val code: String = "",
    val name: String,
    val description: String? = null,
    val active: Boolean = true,
    val sortOrder: Int = 0,
)

@Serializable
data class TicketFeedback(val ticketId: String? = null, val rating: Int, val comment: String? = null, val createdAt: String? = null)

@Serializable
data class ReopenRequest(val reason: String)

@Serializable
data class FeedbackRequest(val rating: Int, val comment: String? = null)

@Serializable
data class ArticleFeedbackRequest(val helpful: Boolean)

@Serializable
data class KbCategory(val id: String, val code: String, val name: String, val description: String? = null, val sortOrder: Int = 0, val articles: Long = 0)

@Serializable
data class ArticleSummary(
    val id: String,
    val slug: String,
    val title: String,
    val summary: String = "",
    val categoryCode: String? = null,
    val categoryName: String? = null,
    val tags: List<String> = emptyList(),
    val publishedAt: String? = null,
    val updatedAt: String? = null,
    val views: Long = 0,
    val helpful: Int = 0,
    val notHelpful: Int = 0,
)

@Serializable
data class Article(val summary: ArticleSummary, val body: String = "", val related: List<ArticleSummary> = emptyList())

@Serializable
data class KbPage<T>(val content: List<T> = emptyList(), val totalElements: Long = 0, val page: Int = 0, val size: Int = 0)

@Serializable
data class CurrentUser(
    val id: String,
    val userCode: String? = null,
    val email: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val status: String? = null,
    val roles: Set<String> = emptySet(),
    val permissions: Set<String> = emptySet(),
    val passwordChangeRequired: Boolean = false,
    val emailVerified: Boolean = true,
    val demo: Boolean = false,
) {
    val displayName: String
        get() = listOfNotNull(firstName, lastName).joinToString(" ").trim().ifEmpty { email }

    /** Only investors use the app; staff, who never hold this permission, work on the website. */
    val isInvestor: Boolean get() = "INVESTOR_PORTAL" in permissions
}

// ---------- Investor ----------

@Serializable
data class Holding(
    val id: String,
    val productId: String? = null,
    val orderId: String? = null,
    val productCode: String? = null,
    val productTitle: String? = null,
    val amount: Money,
    val monthlyPayout: Money? = null,
    val monthlyRent: Money? = null,
    val monthlyCapitalReturn: Money? = null,
    val monthlyRentPercent: Double = 0.0,
    val tenureMonths: Int = 0,
    val totalPayout: Money? = null,
    val leaseStartsOn: String? = null,
    val leaseEndsOn: String? = null,
    val status: String,
    val confirmedAt: String? = null,
)

/**
 * Asking to exit an investment early: REQUESTED (its returns on hold) → OFFERED (finance set a settlement) → ACCEPTED
 * (investment ended, the settlement paid as a withdrawal) or DECLINED. Staff may turn a request down: REJECTED.
 */
@Serializable
data class EarlyExit(
    val id: String,
    val holdingId: String,
    val productTitle: String? = null,
    val ticketId: String,
    val status: String,
    val reason: String = "",
    val requestedAt: String,
    val offer: Money? = null,
    val offerNote: String? = null,
    val offeredAt: String? = null,
    val decidedAt: String? = null,
    val decisionNote: String? = null,
    val withdrawalId: String? = null,
) {
    val open: Boolean get() = status == "REQUESTED" || status == "OFFERED"
}

@Serializable
data class EarlyExitRequestBody(val reason: String)

@Serializable
data class AcceptSettlementBody(val password: String)

@Serializable
data class DeclineEarlyExitBody(val note: String? = null)

@Serializable
data class Portfolio(
    val totalsByCurrency: List<Money> = emptyList(),
    val activeHoldings: Int = 0,
    val holdings: List<Holding> = emptyList(),
)

/** The returns of one investment, credited each interval from the start of its term to its end. */
@Serializable
data class LeaseRent(
    val holdingId: String,
    val productCode: String? = null,
    val productTitle: String? = null,
    val tenureMonths: Int = 0,
    val startsAt: String? = null,
    val endsAt: String? = null,
    /** Credited up to this time. */
    val creditedUntil: String? = null,
    val monthlyRent: Money? = null,
    /** Monthly returns × term: what the whole term pays. */
    val totalRent: Money? = null,
    val rentCredited: Money? = null,
    /** Capital returned over the term (units sold before plans became returns-only); zero otherwise. */
    val capitalTotal: Money? = null,
    val capitalCredited: Money? = null,
    /** RUNNING or COMPLETED. */
    val status: String = "RUNNING",
    val completedAt: String? = null,
)

/** One earnings balance of the wallet (RENT_BANK, RENT_CASH, REFERRAL) in one currency. */
@Serializable
data class WalletAmount(val balance: String, val amount: Money)

/** How often returns are credited, as admins set it: "every hour". */
@Serializable
data class RentCredit(val intervalMinutes: Int = 60, val label: String = "regularly")

/** A report as the backend lays it out for screen, PDF and CSV alike: sections of four-column rows. */
@Serializable
data class ReportRow(val c1: String = "", val c2: String = "", val c3: String = "", val c4: String = "", val emphasis: Boolean = false)

@Serializable
data class ReportSection(val name: String, val headers: List<String> = emptyList(), val rows: List<ReportRow> = emptyList())

@Serializable
data class ReportDocument(
    val title: String = "",
    val subtitle: String = "",
    val filename: String = "statement",
    val generatedAt: String? = null,
    val sections: List<ReportSection> = emptyList(),
    val footnote: String? = null,
)

/** NETWORK: made by an administrator, paid monthly on four levels. ONLINE: registered online, paid once on level 1. */
@Serializable
data class ReferralOverview(
    val code: String,
    val referredBy: String? = null,
    val scheme: String = "ONLINE",
    val oneTimePercent: Double = 0.0,
    val eligible: Boolean = true,
    val ineligibleReason: String? = null,
    val levels: List<ReferralLevel> = emptyList(),
    val totalEarned: List<Money> = emptyList(),
    val ratesEffectiveFrom: String? = null,
) {
    val online get() = scheme == "ONLINE"
}

@Serializable
data class ReferralLevel(val level: Int, val ratePercent: Double = 0.0, val members: Long = 0)

/** Ids are opaque ("m12"); parentId is null for the investor's own invitees. */
@Serializable
data class DownlineMember(
    val id: String,
    val parentId: String? = null,
    val level: Int,
    val displayName: String,
    val joinedAt: String? = null,
    val earned: List<Money> = emptyList(),
)

@Serializable
data class Downline(val members: List<DownlineMember> = emptyList(), val truncated: Boolean = false)

/** Commission earned in one month ("yyyy-MM"); levels holds levels 1-4 in order. */
@Serializable
data class ReferralMonth(val month: String, val levels: List<Money> = emptyList(), val total: Money)

@Serializable
data class EarningsSummary(
    /** The wallet: what the platform owes the investor now, per currency. */
    val balances: List<Money> = emptyList(),
    /** The wallet per earnings balance and currency. */
    val wallet: List<WalletAmount> = emptyList(),
    val rentPaid: List<Money> = emptyList(),
    val capitalReturned: List<Money> = emptyList(),
    val referralEarned: List<Money> = emptyList(),
    val leases: List<LeaseRent> = emptyList(),
    val withdrawalInProgress: List<Money> = emptyList(),
    val totalWithdrawn: List<Money> = emptyList(),
    val nextCreditAt: String? = null,
)

/** The returns of one calendar month ("yyyy-MM", UTC): credited so far, and still to come. */
@Serializable
data class PayoutMonth(val month: String, val rentPaid: Money, val capitalPaid: Money, val rentScheduled: Money, val capitalScheduled: Money)

@Serializable
data class Withdrawal(
    val id: String,
    val reference: String,
    val amount: Money,
    val status: String,
    val payoutMethod: String? = null,
    /** The wallet it draws from: RENT_BANK, RENT_CASH or REFERRAL. */
    val balance: String? = null,
    val bankName: String? = null,
    val bankAccountMasked: String? = null,
    val requiredApprovals: Int = 0,
    val approvals: Int = 0,
    val rejectionReason: String? = null,
    val failureReason: String? = null,
    val holdReason: String? = null,
    val infoRequested: Boolean = false,
    val payoutReference: String? = null,
    val fee: Money? = null,
    val tax: Money? = null,
    val net: Money? = null,
    val createdAt: String,
    val closedAt: String? = null,
    val statusChangedAt: String? = null,
    /** Set when it pays an early exit's settlement: the investment has ended, so it cannot be cancelled. */
    val earlyExitId: String? = null,
    /** Where its cash is collected; null for a bank payment. */
    val cashPoint: CashPoint? = null,
) {
    /**
     * The investor may still cancel it, until it is approved, unless it is an early exit's settlement. Mirrors
     * CANCELLABLE in frontend features/withdrawals/labels.ts.
     */
    val cancellable: Boolean get() = earlyExitId == null && status in setOf("SUBMITTED", "UNDER_REVIEW", "ON_HOLD", "PENDING_APPROVAL")
}

/**
 * [address]: null once the withdrawal is finished. [ready]: approved, and handed over there now. [awaitingCash]: approved,
 * but the branch does not have enough cash for it yet.
 */
@Serializable
data class CashPoint(
    val name: String,
    val address: String? = null,
    val hours: String = "",
    val ready: Boolean = false,
    val awaitingCash: Boolean = false,
)

@Serializable
data class WithdrawalEvent(
    val from: String? = null,
    val to: String,
    val actorName: String? = null,
    val reason: String? = null,
    val at: String,
)

// ---------- Plans (frontend types/plan.ts) ----------

/** A plan's published terms: one tenure for one investor type, bought in units at the plan's price. */
@Serializable
data class Plan(
    val id: String,
    val code: String,
    val title: String,
    val summary: String = "",
    val status: String,
    /** The investor type it is offered to (ONLINE or NETWORK): network plans show their rate by the month. */
    val audience: String? = null,
    val tenureYears: Int,
    /** Returns a year, as a percentage of the investment; paid monthly. */
    val annualReturnPercent: Double,
    val unitPrice: Money,
    val minUnits: Int = 1,
)

@Serializable
data class Eligibility(val eligible: Boolean = false, val reasons: List<String> = emptyList())

@Serializable
data class PlanDetail(val plan: Plan, val eligibility: Eligibility = Eligibility())

/** What buying a number of units of a plan costs and pays, worked out by the backend. */
@Serializable
data class PlanQuote(
    val units: Int,
    val unitPrice: Money,
    val amount: Money,
    val annualReturnPercent: Double,
    val monthlyReturns: Money,
    val payouts: Int,
    val totalReturns: Money,
    val valid: Boolean = false,
    val problems: List<String> = emptyList(),
)

// ---------- Orders and payments (frontend types/order.ts) ----------

@Serializable
data class CheckoutRequest(val productId: String, val units: Int, val acceptTerms: Boolean)

@Serializable
data class OrderItem(
    val id: String,
    val productId: String,
    val productCode: String,
    val productTitle: String,
    val amount: Money,
    /** Null on orders placed before units. */
    val units: Int? = null,
    val unitPrice: Money? = null,
    val monthlyPayout: Money,
    val tenureMonths: Int,
)

@Serializable
data class Order(
    val id: String,
    val orderNumber: String,
    val status: String,
    val total: Money,
    val expiresAt: String,
    val confirmedAt: String? = null,
    val closedAt: String? = null,
    val closeReason: String? = null,
    val createdAt: String,
    val items: List<OrderItem> = emptyList(),
) {
    val payable: Boolean get() = status == "PENDING_PAYMENT"
    val closed: Boolean get() = status == "EXPIRED" || status == "CANCELLED"
}

/** Payment methods: see PaymentMethod in frontend types/order.ts. */
object PaymentMethod {
    const val BANK_TRANSFER = "BANK_TRANSFER"
    const val OFFICE_CASH = "OFFICE_CASH"
    const val GATEWAY = "GATEWAY"
    const val VIRTUAL_ACCOUNT = "VIRTUAL_ACCOUNT"
    const val WALLET = "WALLET"
}

/** How this investor can pay, what they can pay from their balance, and the most one online checkout may be. */
@Serializable
data class PaymentMethods(
    val methods: List<String> = emptyList(),
    val availableBalance: Money? = null,
    val checkoutLimit: Money? = null,
)

@Serializable
data class StartPaymentRequest(val method: String)

@Serializable
data class PayFromBalanceRequest(val password: String)

@Serializable
data class VerifyCheckoutRequest(val gatewayOrderId: String, val gatewayPaymentId: String, val signature: String)

@Serializable
data class SubmitDepositRequest(val companyBankAccountId: String, val mode: String, val reference: String)

@Serializable
data class SubmitReceiptRequest(val receiptNumber: String)

/** What the gateway's checkout needs while an online payment is pending. */
@Serializable
data class CheckoutInstructions(
    val keyId: String,
    val orderId: String,
    val amountPaise: Long,
    val currency: String,
    val merchantName: String,
    val description: String,
    val prefillName: String? = null,
    val prefillEmail: String? = null,
)

/** An account for this order only: confirmed automatically when the exact amount lands. */
@Serializable
data class VirtualAccountInstructions(
    val amount: Money,
    val accountNumber: String,
    val ifsc: String,
    val accountName: String? = null,
    val bankName: String? = null,
    val upiId: String? = null,
    val payBy: String,
)

/** Where to pay in cash. [branch]: the investor's branch, when it takes the cash and gives the receipt itself; null for the office. */
@Serializable
data class OfficeCashInstructions(
    val reference: String,
    val amount: Money,
    val address: String,
    val hours: String = "",
    val payBy: String,
    val branch: String? = null,
)

@Serializable
data class CompanyBankAccount(
    val id: String,
    val accountName: String,
    val bankName: String,
    val branch: String? = null,
    val accountNumber: String,
    val ifscCode: String,
    val upiId: String? = null,
)

@Serializable
data class BankTransferInstructions(val reference: String, val amount: Money, val accounts: List<CompanyBankAccount> = emptyList())

/** How the investor says they paid a bank payment, for finance to verify. */
@Serializable
data class DepositDetails(val mode: String, val reference: String, val submittedAt: String? = null, val companyBankAccountId: String)

@Serializable
data class Payment(
    val id: String,
    val orderId: String,
    val method: String,
    val providerReference: String? = null,
    val amount: Money,
    val status: String,
    val failureReason: String? = null,
    val settledAt: String? = null,
    val refundedAt: String? = null,
    val createdAt: String,
    val bankTransfer: BankTransferInstructions? = null,
    val deposit: DepositDetails? = null,
    val officeCash: OfficeCashInstructions? = null,
    val receiptNumber: String? = null,
    val receiptSubmittedAt: String? = null,
    /** The branch that took the cash, when one did. */
    val cashBranch: String? = null,
    val checkout: CheckoutInstructions? = null,
    val virtualAccount: VirtualAccountInstructions? = null,
)

@Serializable
data class InvoiceParty(val name: String, val address: String? = null, val taxId: String? = null, val email: String? = null)

@Serializable
data class InvoiceLine(val lineNumber: Int, val description: String, val amount: Money)

@Serializable
data class Invoice(
    val id: String,
    val invoiceNumber: String,
    val orderId: String,
    val orderNumber: String,
    val issuedAt: String,
    val issuer: InvoiceParty,
    val buyer: InvoiceParty,
    val lines: List<InvoiceLine> = emptyList(),
    val total: Money,
    val notes: String? = null,
) {
    /** A demo account's: nothing was paid. Its number starts INV-D, a real one INV- and the year. */
    val demonstration: Boolean get() = invoiceNumber.startsWith("INV-D")
}

// ---------- Agreements (frontend types/agreement.ts) ----------

/** An investment agreement, issued when its order was confirmed. The term starts once the investor accepts it. */
@Serializable
data class LeaseAgreement(
    val id: String,
    val agreementNumber: String,
    val holdingId: String,
    val orderId: String? = null,
    val title: String,
    val generatedAt: String,
    val acceptanceRequired: Boolean = false,
    val acceptedAt: String? = null,
)

@Serializable
data class LeaseAgreementDocument(val agreement: LeaseAgreement, val body: String)

// ---------- Profile (frontend types/user.ts) ----------

@Serializable
data class Address(
    val line1: String? = null,
    val line2: String? = null,
    val city: String? = null,
    val stateRegion: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
)

@Serializable
data class Profile(
    val id: String,
    val userCode: String? = null,
    val email: String,
    val firstName: String = "",
    val lastName: String = "",
    /** International form, e.g. "+919876543210". */
    val phone: String? = null,
    val phoneCountry: String? = null,
    val dateOfBirth: String? = null,
    val nationality: String? = null,
    val address: Address = Address(),
    val kycStatus: String? = null,
    val emailNotifications: Boolean = true,
    val smsNotifications: Boolean = false,
) {
    val fullName: String get() = "$firstName $lastName".trim()

    /** Personal details still to fill in before identity verification; mirrors the backend's check. */
    val missingPersonalDetails: List<String>
        get() = buildList {
            if (phone.isNullOrBlank()) add("mobile phone")
            if (dateOfBirth == null) add("date of birth")
            if (nationality.isNullOrBlank()) add("nationality")
            val a = address
            if (listOf(a.line1, a.city, a.stateRegion, a.postalCode, a.country).any { it.isNullOrBlank() }) add("address")
        }
}

@Serializable
data class UpdateProfileRequest(
    val firstName: String,
    val lastName: String,
    val phone: String?,
    val phoneCountry: String,
    val dateOfBirth: String?,
    /** Null keeps the saved one. */
    val nationality: String?,
    val address: Address,
)

@Serializable
data class Country(val code: String, val name: String, val phoneCode: String? = null)

@Serializable
data class StateRegion(val id: Int, val name: String, val code: String? = null)

@Serializable
data class City(val id: Int, val name: String)

@Serializable
data class VerifyEmailCodeRequest(val email: String, val code: String)

@Serializable
data class ResendVerificationRequest(val email: String)

// ---------- Bank accounts ----------

@Serializable
data class BankAccount(
    val id: String,
    val accountHolderName: String? = null,
    val bankName: String? = null,
    val country: String? = null,
    val currency: String? = null,
    val accountNumber: String? = null,
    val ifsc: String? = null,
    val accountNumberMasked: String? = null,
    val status: String,
    val primary: Boolean = false,
    val rejectionReason: String? = null,
    val createdAt: String? = null,
    val verifiedAt: String? = null,
    /** Set when it was added as a change of another account. */
    val replacesAccountId: String? = null,
    val proofType: String? = null,
) {
    val verified: Boolean get() = status == "VERIFIED"
}

@Serializable
data class AddBankAccountRequest(val country: String, val currency: String, val accountNumber: String, val routingCode: String)

/** The bank an IFSC code belongs to; bank is set when the status is FOUND. */
@Serializable
data class IfscLookup(val status: String, val bank: String? = null)

// ---------- Withdrawal requests (frontend types/withdrawal.ts) ----------

@Serializable
data class WalletBalance(
    /** RENT_BANK, RENT_CASH or REFERRAL. */
    val balance: String,
    val available: Money,
    val openWithdrawalId: String? = null,
    val openWithdrawalReference: String? = null,
)

@Serializable
data class WithdrawalInvestment(
    val holdingId: String,
    val productCode: String? = null,
    val productTitle: String? = null,
    val status: String,
    val invested: Money,
    val earned: Money,
    val lockedPrincipal: Money,
    val lockReason: String? = null,
    val leaseEndsOn: String? = null,
    val nextUnlock: String? = null,
)

@Serializable
data class PayoutAccount(val id: String, val holderName: String? = null, val bankName: String? = null, val accountMasked: String, val primary: Boolean = false)

@Serializable
data class WithdrawalOverview(
    val currency: String = "INR",
    val totalInvestment: Money,
    val totalEarned: Money,
    val available: Money,
    val locked: Money,
    val pending: Money,
    val withdrawn: Money,
    val activePlans: Int = 0,
    /** Online investors request their own withdrawals; network investors are paid by withdrawal runs. */
    val canRequest: Boolean = false,
    /** BANK_TRANSFER or OFFICE_CASH. */
    val payoutMethod: String = "BANK_TRANSFER",
    val minimum: Money,
    val feeFlat: Double = 0.0,
    val feePercent: Double = 0.0,
    val taxPercent: Double = 0.0,
    val processingDays: Int? = null,
    val wallets: List<WalletBalance> = emptyList(),
    val investments: List<WithdrawalInvestment> = emptyList(),
    val bankAccounts: List<PayoutAccount> = emptyList(),
)

/** What withdrawing an amount would pay, worked out by the backend. */
@Serializable
data class WithdrawalQuote(
    val balance: String,
    val available: Money,
    val amount: Money,
    val fee: Money,
    val tax: Money,
    val net: Money,
    val remaining: Money,
    val minimum: Money,
    val allowed: Boolean = false,
    val problem: String? = null,
)

/** Only the amount is sent: the backend works out charges, tax and what is paid again. */
@Serializable
data class WithdrawalRequestBody(val balance: String, val amount: String, val bankAccountId: String?, val password: String)

@Serializable
data class WithdrawalRespondRequest(val message: String)

@Serializable
data class WithdrawalPolicy(val minimumAmount: Double = 0.0, val officeAddress: String = "", val officeHours: String = "")

/** How returns and referral earnings are paid; network investors may change it. */
@Serializable
data class ReferralPayoutMode(val mode: String, val chosen: Boolean = false, val chosenAt: String? = null, val changeable: Boolean = false)

@Serializable
data class ReferralPayoutModeRequest(val mode: String)

// ---------- Notifications ----------

@Serializable
data class AppNotification(
    val id: String,
    val type: String? = null,
    val title: String,
    val body: String? = null,
    val link: String? = null,
    val read: Boolean = false,
    val createdAt: String,
)

@Serializable
data class UnreadCount(val unread: Int = 0)

// ---------- Identity verification (KYC) ----------

@Serializable
data class KycSubmission(
    val id: String,
    val userId: String,
    val status: String,
    val legalFirstName: String,
    val legalLastName: String,
    val dateOfBirth: String? = null,
    val nationality: String? = null,
    val aadhaarNumber: String? = null,
    val panNumber: String? = null,
    val documentType: String? = null,
    val documentNumber: String? = null,
    /** Null on a draft (not every document uploaded yet). */
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
    val rejectionReason: String? = null,
    val documents: List<KycDocument> = emptyList(),
) {
    val name: String get() = "$legalFirstName $legalLastName".trim()
}

@Serializable
data class KycDocument(val id: String, val purpose: String)

// ---------- Support requests ----------

@Serializable
data class Ticket(
    val id: String,
    val reference: String,
    val subject: String,
    val category: String? = null,
    val status: String,
    val lastMessageAt: String? = null,
    val createdAt: String,
    val firstRespondedAt: String? = null,
    val subcategoryName: String? = null,
    val relatedType: String? = null,
    val relatedId: String? = null,
    val relatedLabel: String? = null,
    val resolvedAt: String? = null,
    val closedAt: String? = null,
    /** Set only while a resolved or closed ticket can still be reopened by its customer. */
    val reopenableUntil: String? = null,
    /** Resolved: the customer is invited to rate the help they got. */
    val feedbackRequested: Boolean = false,
)

@Serializable
data class TicketMessage(
    val id: String,
    val fromStaff: Boolean = false,
    val authorName: String? = null,
    val body: String,
    val createdAt: String,
    val attachments: List<TicketAttachment> = emptyList(),
)

@Serializable
data class TicketDetail(val ticket: Ticket, val messages: List<TicketMessage> = emptyList(), val events: List<TicketEvent> = emptyList())
