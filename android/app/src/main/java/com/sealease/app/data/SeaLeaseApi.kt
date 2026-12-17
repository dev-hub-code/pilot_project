package com.sealease.app.data

/** The endpoints the app uses, typed. Paths and permissions as in the backend's controllers. */
class SeaLeaseApi(private val client: ApiClient) {

    // ---------- Auth ----------

    suspend fun login(email: String, password: String): LoginResponse =
        client.postPublic("/api/v1/auth/login", LoginRequest(email.trim(), password))

    suspend fun verifyMfa(mfaToken: String, code: String): LoginResponse =
        client.postPublic("/api/v1/auth/mfa/verify", MfaVerifyRequest(mfaToken, code.filterNot(Char::isWhitespace)))

    suspend fun me(): CurrentUser = client.get("/api/v1/auth/me")

    // ---------------------------------------------------------------------------------------------- sign-up, passwords

    /** Tokens when the account can sign in at once; otherwise emailVerificationRequired with the address. */
    suspend fun register(request: RegisterRequest): LoginResponse = client.postPublic("/api/v1/auth/register", request)

    /** 400 when the invitation link no longer works. */
    suspend fun invitation(token: String): InvitationDetails = client.postPublic("/api/v1/auth/invitations/lookup", TokenRequest(token))

    suspend fun acceptInvitation(request: AcceptInvitationRequest): LoginResponse = client.postPublic("/api/v1/auth/invitations/accept", request)

    /** The link in the verification email. */
    suspend fun verifyEmailToken(token: String) {
        client.postPublic<TokenRequest, Unit>("/api/v1/auth/verify-email", TokenRequest(token))
    }

    /** Emails a reset code; 404 EMAIL_NOT_REGISTERED when no account uses the address. */
    suspend fun requestPasswordReset(email: String) {
        client.postPublic<EmailRequest, Unit>("/api/v1/auth/password-reset/request", EmailRequest(email.trim()))
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String) {
        client.postPublic<ResetPasswordRequest, Unit>("/api/v1/auth/password-reset/confirm",
            ResetPasswordRequest(email.trim(), code.filter(Char::isDigit), newPassword))
    }

    /** The backend signs out the account's other sessions; this one must be renewed after. */
    suspend fun changePassword(current: String, new: String) {
        client.post<ChangePasswordRequest, Unit>("/api/v1/auth/password", ChangePasswordRequest(current, new))
    }

    /** The privacy notice in force, or null while none is published. */
    suspend fun privacyNotice(): TermsVersion? = client.getPublic<PublicPrivacyNotice>("/api/v1/public/privacy-notice").notice

    /** Countries without a session, for the sign-up phone field. */
    suspend fun publicCountries(): List<Country> = client.getPublic("/api/v1/public/locations/countries")

    // ---------------------------------------------------------------------------------------------- settings, privacy

    suspend fun saveNotificationPreferences(email: Boolean, sms: Boolean) {
        client.put<NotificationPreferencesRequest, Unit>("/api/v1/users/me/notification-preferences", NotificationPreferencesRequest(email, sms))
    }

    suspend fun privacy(): PrivacyOverview = client.get("/api/v1/users/me/privacy")

    /** The personal data held about the investor, as a JSON file. */
    suspend fun privacyExport(): Pair<String, ByteArray> = client.download("/api/v1/users/me/privacy/export")

    suspend fun createPrivacyRequest(request: CreatePrivacyRequest) {
        client.post<CreatePrivacyRequest, Unit>("/api/v1/users/me/privacy/requests", request)
    }

    suspend fun cancelPrivacyRequest(id: String) {
        client.post<Unit>("/api/v1/users/me/privacy/requests/${seg(id)}/cancel")
    }

    suspend fun withdrawConsent() {
        client.post<Unit>("/api/v1/users/me/privacy/withdraw-consent")
    }

    suspend fun agreePrivacy(version: Int) {
        client.post<PrivacyConsentRequest, Unit>("/api/v1/users/me/privacy-consent", PrivacyConsentRequest(version))
    }

    suspend fun saveNominee(nominee: Nominee) {
        client.put<Nominee, Unit>("/api/v1/users/me/privacy/nominee", nominee)
    }

    suspend fun removeNominee() = client.delete("/api/v1/users/me/privacy/nominee")

    // ---------------------------------------------------------------------------------------------- support (customer)

    suspend fun myTickets(page: Int = 0): PageResponse<Ticket> =
        client.get("/api/v1/support/tickets", mapOf("page" to "$page", "size" to "20"))

    suspend fun myTicket(id: String): TicketDetail = client.get("/api/v1/support/tickets/${seg(id)}")

    suspend fun supportCategories(): List<SupportCategory> = client.get("/api/v1/support/tickets/categories")

    /** A new request; files are JPEG or PNG images of at most 2 MB, three at most. */
    suspend fun openTicket(
        subject: String, category: String, subcategoryId: String?, relatedType: String?, relatedId: String?,
        message: String, files: List<UploadImage>,
    ): TicketDetail = client.postMultipart("/api/v1/support/tickets", buildList {
        add(Part.Text("subject", subject.trim()))
        add(Part.Text("category", category))
        subcategoryId?.let { add(Part.Text("subcategoryId", it)) }
        if (relatedType != null && relatedId != null) {
            add(Part.Text("relatedType", relatedType))
            add(Part.Text("relatedId", relatedId))
        }
        add(Part.Text("message", message.trim()))
        files.forEach { add(Part.File("files", it.fileName, it.mimeType, it.bytes)) }
    })

    suspend fun replyToTicket(id: String, body: String, files: List<UploadImage>): TicketDetail =
        client.postMultipart("/api/v1/support/tickets/${seg(id)}/messages", buildList {
            add(Part.Text("body", body.trim()))
            files.forEach { add(Part.File("files", it.fileName, it.mimeType, it.bytes)) }
        })

    suspend fun closeTicket(id: String): TicketDetail = client.post("/api/v1/support/tickets/${seg(id)}/close")

    suspend fun reopenTicket(id: String, reason: String): TicketDetail =
        client.post("/api/v1/support/tickets/${seg(id)}/reopen", ReopenRequest(reason.trim()))

    /** The rating given to a ticket, or null when none yet (204). */
    suspend fun ticketFeedback(id: String): TicketFeedback? = client.get("/api/v1/support/tickets/${seg(id)}/feedback")

    suspend fun rateTicket(id: String, rating: Int, comment: String?): TicketFeedback =
        client.post("/api/v1/support/tickets/${seg(id)}/feedback", FeedbackRequest(rating, comment?.trim()?.ifEmpty { null }))

    suspend fun ticketAttachment(ticketId: String, attachmentId: String): Pair<String, ByteArray> =
        client.download("/api/v1/support/tickets/${seg(ticketId)}/attachments/${seg(attachmentId)}")

    suspend fun kbCategories(): List<KbCategory> = client.get("/api/v1/support/knowledge-base/categories")

    /** sort is "recent" or "popular". */
    suspend fun articles(query: String? = null, category: String? = null, sort: String = "recent", size: Int = 20): KbPage<ArticleSummary> =
        client.get("/api/v1/support/knowledge-base/articles",
            mapOf("q" to query?.trim()?.ifEmpty { null }, "category" to category, "sort" to sort, "size" to "$size"))

    suspend fun article(slug: String): Article = client.get("/api/v1/support/knowledge-base/articles/${seg(slug)}")

    suspend fun articleFeedback(slug: String, helpful: Boolean) {
        client.post<ArticleFeedbackRequest, Unit>("/api/v1/support/knowledge-base/articles/${seg(slug)}/feedback", ArticleFeedbackRequest(helpful))
    }

    // ---------- Investor ----------

    suspend fun portfolio(): Portfolio = client.get("/api/v1/portfolio")

    suspend fun earnings(): EarningsSummary = client.get("/api/v1/earnings/summary")

    /** How often returns are credited; null when it cannot be had, so wording falls back to "regularly". */
    suspend fun rentCredit(): RentCredit? = runCatching { client.getPublic<RentCredit>("/api/v1/public/rent-credit") }.getOrNull()

    // ---------------------------------------------------------------------------------------------- statements

    /** The investor's statement for a period of up to a year (dates "yyyy-MM-dd", both included). */
    suspend fun statement(from: String, to: String): ReportDocument =
        client.get("/api/v1/reports/statement", mapOf("from" to from, "to" to to))

    /** The same statement as a file: format "pdf" or "csv". */
    suspend fun statementFile(from: String, to: String, format: String): Pair<String, ByteArray> =
        client.download("/api/v1/reports/statement", mapOf("from" to from, "to" to to, "format" to format))

    // ---------------------------------------------------------------------------------------------- referrals

    suspend fun referralOverview(): ReferralOverview = client.get("/api/v1/referrals/me")

    suspend fun downline(): Downline = client.get("/api/v1/referrals/downline")

    suspend fun referralMonthly(): List<ReferralMonth> = client.get("/api/v1/referrals/monthly")

    suspend fun myWithdrawals(page: Int = 0): PageResponse<Withdrawal> =
        client.get("/api/v1/withdrawals", mapOf("page" to "$page", "size" to "20"))

    suspend fun myWithdrawal(id: String): Withdrawal = client.get("/api/v1/withdrawals/${seg(id)}")

    suspend fun myWithdrawalTimeline(id: String): List<WithdrawalEvent> =
        client.get("/api/v1/withdrawals/${seg(id)}/timeline")

    suspend fun cancelWithdrawal(id: String): Withdrawal = client.post("/api/v1/withdrawals/${seg(id)}/cancel")

    // ---------- Plans ----------

    /** The plans open to this investor (status OPEN) or closed to new investment (CLOSED), shortest tenure first. */
    suspend fun plans(status: String, page: Int = 0): PageResponse<Plan> =
        client.get("/api/v1/plans", mapOf("status" to status, "page" to "$page", "size" to "50"))

    suspend fun plan(id: String): PlanDetail = client.get("/api/v1/plans/${seg(id)}")

    suspend fun quote(id: String, units: Int): PlanQuote = client.get("/api/v1/plans/${seg(id)}/quote", mapOf("units" to "$units"))

    // ---------- Orders and payments ----------

    /** One key per order the investor means to place: a retried or double-tapped request places it once. */
    suspend fun placeOrder(productId: String, units: Int, idempotencyKey: String): Order =
        client.postOnce("/api/v1/orders", CheckoutRequest(productId, units, acceptTerms = true), idempotencyKey)

    suspend fun orders(page: Int = 0): PageResponse<Order> =
        client.get("/api/v1/orders", mapOf("page" to "$page", "size" to "20"))

    suspend fun order(id: String): Order = client.get("/api/v1/orders/${seg(id)}")

    suspend fun cancelOrder(id: String): Order = client.post("/api/v1/orders/${seg(id)}/cancel")

    suspend fun orderPayments(orderId: String): List<Payment> = client.get("/api/v1/orders/${seg(orderId)}/payments")

    suspend fun paymentMethods(): PaymentMethods = client.get("/api/v1/payments/methods")

    suspend fun startPayment(orderId: String, method: String, idempotencyKey: String): Payment =
        client.postOnce("/api/v1/orders/${seg(orderId)}/payments", StartPaymentRequest(method), idempotencyKey)

    /** Online investors: pays the order from the available balance, confirmed with the password. Confirmed at once. */
    suspend fun payFromBalance(orderId: String, password: String, idempotencyKey: String): Payment =
        client.postOnce("/api/v1/orders/${seg(orderId)}/payments/balance", PayFromBalanceRequest(password), idempotencyKey)

    /** The gateway's signed result; the backend checks it with the gateway before confirming the order. */
    suspend fun verifyCheckout(paymentId: String, result: VerifyCheckoutRequest): Payment =
        client.post("/api/v1/payments/${seg(paymentId)}/checkout", result)

    suspend fun submitDeposit(paymentId: String, request: SubmitDepositRequest): Payment =
        client.post("/api/v1/payments/${seg(paymentId)}/deposit", request)

    suspend fun submitReceipt(paymentId: String, receiptNumber: String): Payment =
        client.post("/api/v1/payments/${seg(paymentId)}/receipt", SubmitReceiptRequest(receiptNumber.trim()))

    suspend fun invoice(orderId: String): Invoice = client.get("/api/v1/orders/${seg(orderId)}/invoice")

    suspend fun invoicePdf(orderId: String): Pair<String, ByteArray> =
        client.download("/api/v1/reports/invoices/${seg(orderId)}", mapOf("format" to "pdf"))

    // ---------- Agreements ----------

    suspend fun agreements(): List<LeaseAgreement> = client.get("/api/v1/agreements")

    suspend fun agreement(holdingId: String): LeaseAgreementDocument = client.get("/api/v1/agreements/${seg(holdingId)}")

    /** Starts the term: returns are credited from the next full hour. */
    suspend fun acceptAgreement(holdingId: String): LeaseAgreement = client.post("/api/v1/agreements/${seg(holdingId)}/accept")

    suspend fun agreementPdf(holdingId: String): Pair<String, ByteArray> = client.download("/api/v1/agreements/${seg(holdingId)}/pdf")

    // ---------- Profile and email ----------

    suspend fun profile(): Profile = client.get("/api/v1/users/me")

    suspend fun updateProfile(request: UpdateProfileRequest): Profile = client.put("/api/v1/users/me", request)

    suspend fun countries(): List<Country> = client.get("/api/v1/public/locations/countries")

    suspend fun states(countryCode: String): List<StateRegion> =
        client.get("/api/v1/public/locations/countries/${seg(countryCode)}/states")

    suspend fun cities(stateId: Int): List<City> = client.get("/api/v1/public/locations/states/$stateId/cities")

    suspend fun verifyEmailCode(email: String, code: String) {
        client.postPublic<VerifyEmailCodeRequest, Unit>("/api/v1/auth/verify-email/code", VerifyEmailCodeRequest(email, code.filter(Char::isDigit)))
    }

    suspend fun resendVerification(email: String) {
        client.postPublic<ResendVerificationRequest, Unit>("/api/v1/auth/verify-email/resend", ResendVerificationRequest(email))
    }

    // ---------- Identity verification (KYC) ----------

    /** The latest submission; null when nothing has been uploaded yet (the backend answers 204). */
    suspend fun myKyc(): KycSubmission? = client.get("/api/v1/users/me/kyc")

    /**
     * Uploads one document: Aadhaar with its number (its front and back, in that order), PAN with its number, or the
     * signature; [images] go in [KycDocumentKind.parts] in order. They go for review once all three are in.
     */
    suspend fun uploadKyc(document: KycDocumentKind, number: String?, images: List<UploadImage>): KycSubmission {
        require(images.size == document.parts.size) { "${document.label} takes ${document.parts.size} image(s)" }
        val details = when (document) {
            KycDocumentKind.AADHAAR -> ApiJson.encodeToString(KycNumbers.serializer(), KycNumbers(aadhaarNumber = number))
            KycDocumentKind.PAN -> ApiJson.encodeToString(KycNumbers.serializer(), KycNumbers(panNumber = number))
            KycDocumentKind.SIGNATURE -> "{}"
        }
        return client.postMultipart("/api/v1/users/me/kyc", listOf(
            Part.Json("submission", details),
        ) + document.parts.zip(images) { part, image -> Part.File(part.field, image.fileName, image.mimeType, image.bytes) })
    }

    // ---------- Bank accounts ----------

    suspend fun bankAccounts(): List<BankAccount> = client.get("/api/v1/users/me/bank-accounts")

    suspend fun lookupIfsc(code: String): IfscLookup = client.get("/api/v1/users/me/bank-accounts/ifsc/${seg(code)}")

    suspend fun addBankAccount(request: AddBankAccountRequest, proofType: String, proof: UploadImage): BankAccount =
        client.postMultipart("/api/v1/users/me/bank-accounts", listOf(
            Part.Json("account", ApiJson.encodeToString(AddBankAccountRequest.serializer(), request)),
            Part.Text("proofType", proofType),
            Part.File("proof", proof.fileName, proof.mimeType, proof.bytes),
        ))

    suspend fun removeBankAccount(id: String) = client.delete("/api/v1/users/me/bank-accounts/${seg(id)}")

    suspend fun makePrimary(id: String): List<BankAccount> = client.put("/api/v1/users/me/bank-accounts/${seg(id)}/primary")

    // ---------- Withdrawal requests ----------

    suspend fun withdrawalOverview(): WithdrawalOverview = client.get("/api/v1/withdrawals/overview")

    suspend fun withdrawalPolicy(): WithdrawalPolicy = client.get("/api/v1/withdrawals/policy")

    suspend fun withdrawalQuote(balance: String, amount: String): WithdrawalQuote =
        client.get("/api/v1/withdrawals/quote", mapOf("balance" to balance, "amount" to amount))

    /** Confirmed with the password; one key per request meant, so a retry makes one withdrawal. */
    suspend fun requestWithdrawal(body: WithdrawalRequestBody, idempotencyKey: String): Withdrawal =
        client.postOnce("/api/v1/withdrawals", body, idempotencyKey)

    /** Answers a reviewer's request for more information. */
    suspend fun respondWithdrawal(id: String, message: String): Withdrawal =
        client.post("/api/v1/withdrawals/${seg(id)}/respond", WithdrawalRespondRequest(message.trim()))

    suspend fun withdrawalReceipt(id: String): Pair<String, ByteArray> = client.download("/api/v1/withdrawals/${seg(id)}/receipt")

    suspend fun payoutMode(): ReferralPayoutMode = client.get("/api/v1/withdrawals/referral-mode")

    suspend fun choosePayoutMode(mode: String): ReferralPayoutMode =
        client.put("/api/v1/withdrawals/referral-mode", ReferralPayoutModeRequest(mode))

    // ---------- Notifications (everyone) ----------

    suspend fun notifications(page: Int = 0): PageResponse<AppNotification> =
        client.get("/api/v1/notifications", mapOf("page" to "$page", "size" to "20"))

    suspend fun unreadCount(): UnreadCount = client.get("/api/v1/notifications/unread-count")

    suspend fun markRead(id: String): AppNotification = client.post("/api/v1/notifications/${seg(id)}/read")

    suspend fun markAllRead(): UnreadCount = client.post("/api/v1/notifications/read-all")

    // ---------- Staff: KYC (KYC_REVIEW) ----------

    suspend fun kycQueue(status: String = "PENDING", page: Int = 0): PageResponse<KycSubmission> =
        client.get("/api/v1/admin/kyc", mapOf("status" to status, "page" to "$page", "size" to "25"))

    suspend fun kycDetail(id: String): KycReviewDetail = client.get("/api/v1/admin/kyc/${seg(id)}")

    suspend fun kycDocument(submissionId: String, documentId: String): Pair<String, ByteArray> =
        client.download("/api/v1/admin/kyc/${seg(submissionId)}/documents/${seg(documentId)}")

    suspend fun kycAssign(id: String): KycSubmission = client.post("/api/v1/admin/kyc/${seg(id)}/assign")

    suspend fun kycUnassign(id: String): KycSubmission = client.post("/api/v1/admin/kyc/${seg(id)}/unassign")

    suspend fun kycApprove(id: String): KycSubmission = client.post("/api/v1/admin/kyc/${seg(id)}/approve")

    suspend fun kycReject(id: String, reason: String): KycSubmission =
        client.post("/api/v1/admin/kyc/${seg(id)}/reject", ReasonRequest(reason.trim()))

    // ---------- Staff: withdrawals (WITHDRAWAL_VIEW, _APPROVE, _REJECT) ----------

    suspend fun withdrawalDashboard(): WithdrawalDashboard = client.get("/api/v1/admin/withdrawals/dashboard")

    /** Oldest first for the work queues, as the web console sorts them. */
    suspend fun withdrawalQueue(status: String?, mine: Boolean = false, page: Int = 0): PageResponse<Withdrawal> =
        client.get(
            "/api/v1/admin/withdrawals",
            mapOf(
                "status" to status, "mine" to mine.takeIf { it }?.toString(),
                "page" to "$page", "size" to "25", "sort" to "statusChangedAt,asc",
            ),
        )

    suspend fun withdrawalDetail(id: String): WithdrawalAdminDetail = client.get("/api/v1/admin/withdrawals/${seg(id)}")

    /** Steps with no input: "review" (take it), "review/release" (give it back), "approve", "resume". */
    suspend fun withdrawalStep(id: String, step: WithdrawalStep): Withdrawal =
        client.post("/api/v1/admin/withdrawals/${seg(id)}/${step.path}")

    /** Decisions with a reason the investor sees: "reject", "hold", "request-info". */
    suspend fun withdrawalDecision(id: String, decision: WithdrawalDecision, reason: String): Withdrawal =
        client.post("/api/v1/admin/withdrawals/${seg(id)}/${decision.path}", ReasonRequest(reason.trim()))

    // ---------- Staff: support (SUPPORT_TICKET_VIEW or FINANCE_TICKET_HANDLE) ----------

    /** view: open, unassigned, at-risk, breached, escalated, waiting; assignee "me" for the agent's own. */
    suspend fun ticketQueue(view: String?, assignee: String? = null, page: Int = 0): PageResponse<Ticket> =
        client.get(
            "/api/v1/admin/support/tickets",
            mapOf("view" to view, "assignee" to assignee, "page" to "$page", "size" to "25"),
        )

    suspend fun ticket(id: String): TicketDetail = client.get("/api/v1/admin/support/tickets/${seg(id)}")

    /** A reply the customer sees and is told about, or an internal note only staff see. */
    suspend fun replyTicket(id: String, body: String, internal: Boolean): TicketDetail =
        client.postForm("/api/v1/admin/support/tickets/${seg(id)}/messages", mapOf("body" to body.trim(), "internal" to "$internal"))

    suspend fun assignTicket(id: String, assigneeId: String?): TicketDetail =
        client.post("/api/v1/admin/support/tickets/${seg(id)}/assign", AssignTicketRequest(assigneeId))

    suspend fun setTicketStatus(id: String, status: String): TicketDetail =
        client.post("/api/v1/admin/support/tickets/${seg(id)}/status", StatusRequest(status))

    /** Ids come from the backend, but never trust them into a path unescaped. */
    private fun seg(id: String) = java.net.URLEncoder.encode(id, Charsets.UTF_8.name()).replace("+", "%20")
}

enum class WithdrawalStep(val path: String) { TAKE("review"), RELEASE("review/release"), APPROVE("approve"), RESUME("resume") }

enum class WithdrawalDecision(val path: String) { REJECT("reject"), HOLD("hold"), REQUEST_INFO("request-info") }

/** One image of a document: the multipart field it goes in, its label, and what to ask for when it is missing. */
data class KycPart(val field: String, val label: String, val missing: String)

/** The three documents of identity verification, and their images: the Aadhaar card has two, its front and back. */
enum class KycDocumentKind(val label: String, val parts: List<KycPart>) {
    AADHAAR("Aadhaar", listOf(
        KycPart("aadhaarFront", "Aadhaar card, front", "Choose or take a photo of the front of your Aadhaar card"),
        KycPart("aadhaarBack", "Aadhaar card, back", "Choose or take a photo of the back of your Aadhaar card"),
    )),
    PAN("PAN", listOf(KycPart("panCard", "PAN card", "Choose or take a photo of your PAN card"))),
    SIGNATURE("signature", listOf(KycPart("signature", "Signature", "Choose or take a photo of your signature"))),
}

@kotlinx.serialization.Serializable
private data class KycNumbers(val aadhaarNumber: String? = null, val panNumber: String? = null)

/** An image ready to upload: a JPEG or PNG of at most 2 MB (see ui/common/ImagePicker). */
class UploadImage(val fileName: String, val mimeType: String, val bytes: ByteArray)
