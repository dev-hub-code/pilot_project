package com.sealease.backend.audit;

/** Every auditable action. Stored by name, so constants must never be renamed once released. */
public enum AuditAction {

	USER_REGISTERED,
	EMAIL_VERIFIED,
	EMAIL_VERIFICATION_SENT,
	PASSWORD_RESET_REQUESTED,
	PASSWORD_RESET,
	LOGIN,
	LOGIN_FAILED,
	ACCOUNT_LOCKED,
	LOGOUT,
	LOGOUT_ALL,
	TOKEN_REFRESH_REUSE_DETECTED,
	PASSWORD_CHANGE,

	ROLE_CREATED,
	ROLE_UPDATED,
	ROLE_DELETED,
	ROLE_DASHBOARD_CARDS_CHANGED,
	DEPARTMENT_CREATED,
	DEPARTMENT_UPDATED,
	DEPARTMENT_STAFF_CHANGED,
	APPROVAL_REQUESTED,
	APPROVAL_APPROVED,
	APPROVAL_REJECTED,
	USER_ROLES_CHANGED,

	PROFILE_UPDATED,
	/** An employee opened another person's account page, with their contact details. */
	USER_PROFILE_VIEWED,
	TAX_INFO_UPDATED,
	USER_SUSPENDED,
	USER_REACTIVATED,
	USER_DISABLED,
	USER_ENABLED,
	INVESTOR_CLASSIFIED,

	KYC_SUBMITTED,
	KYC_DOCUMENT_UPLOADED,
	KYC_APPROVED,
	KYC_REJECTED,
	KYC_DOCUMENT_VIEWED,
	KYC_SUBMISSION_VIEWED,
	KYC_ASSIGNED,
	KYC_UNASSIGNED,

	BANK_ACCOUNT_ADDED,
	BANK_ACCOUNT_REMOVED,
	BANK_ACCOUNT_PRIMARY_CHANGED,
	BANK_ACCOUNT_VERIFIED,
	BANK_ACCOUNT_REJECTED,
	BANK_ACCOUNT_CHANGE_REQUESTED,
	BANK_ACCOUNT_CHANGED,
	BANK_ACCOUNT_PROOF_VIEWED,
	BANK_ACCOUNT_ASSIGNED,
	BANK_ACCOUNT_UNASSIGNED,

	PRODUCT_CREATED,
	PRODUCT_UPDATED,
	PRODUCT_PUBLISHED,
	PRODUCT_CANCELLED,
	PRODUCT_CLOSED,
	PRODUCT_REOPENED,
	PRODUCT_LEASE_ACTIVATED,
	PRODUCT_MATURED,
	HOLDING_MATURED,
	/** An investor asked to leave an investment early. */
	EARLY_EXIT_REQUESTED,
	/** Finance offered a settlement amount for an early exit. */
	EARLY_EXIT_OFFERED,
	/** The investor accepted the settlement: the investment ended and its withdrawal was made. */
	EARLY_EXIT_ACCEPTED,
	/** The investor declined the settlement, or withdrew the request: the investment carries on. */
	EARLY_EXIT_DECLINED,
	/** Staff turned an early exit request down: the investment carries on. */
	EARLY_EXIT_REJECTED,
	HOLDING_EXITED,
	AGREEMENT_TEMPLATE_UPDATED,
	/** A super administrator saved a new version of the terms and conditions. */
	TERMS_UPDATED,
	/** An administrator sent an announcement to every user, every investor or all staff. */
	ANNOUNCEMENT_PUBLISHED,
	LEASE_AGREEMENT_ISSUED,
	LEASE_AGREEMENT_ACCEPTED,
	AGREEMENT_REVIEW_ASSIGNED,
	AGREEMENT_REVIEW_UNASSIGNED,
	AGREEMENT_REVIEW_COMPLETED,
	PLAN_PHOTO_ADDED,
	PLAN_PHOTO_REMOVED,
	PAYOUT_PAID,
	PAYOUT_DAY_CHANGED,
	RENT_CREDIT_INTERVAL_CHANGED,
	RENT_RATE_TIERS_CHANGED,
	MINIMUM_ORDER_CHANGED,

	ORDER_PLACED,
	ORDER_CANCELLED,
	ORDER_EXPIRED,
	ORDER_CONFIRMED,

	PAYMENT_STARTED,
	PAYMENT_DETAILS_SUBMITTED,
	PAYMENT_SUCCEEDED,
	PAYMENT_FAILED,
	PAYMENT_REJECTED,
	PAYMENT_TASK_ASSIGNED,
	PAYMENT_TASK_UNASSIGNED,
	PAYMENT_REFUND_REQUIRED,
	PAYMENT_REFUNDED,
	PAYMENT_UNMATCHED_RECEIVED,
	PAYMENT_UNMATCHED_RESOLVED,
	PAYMENT_GATEWAY_SETTINGS_CHANGED,
	/** An admin set or cleared the Razorpay API keys, webhook secret or merchant name (never with the secrets). */
	PAYMENT_GATEWAY_KEYS_CHANGED,

	INVOICE_ISSUED,

	COMPANY_BANK_ACCOUNT_CREATED,
	COMPANY_BANK_ACCOUNT_UPDATED,
	COMPANY_BANK_ACCOUNT_ACTIVATED,
	COMPANY_BANK_ACCOUNT_DEACTIVATED,

	BRANCH_CREATED,
	BRANCH_UPDATED,
	BRANCH_ACTIVATED,
	BRANCH_DEACTIVATED,
	STAFF_BRANCHES_CHANGED,
	STAFF_MANAGER_CHANGED,
	INVESTOR_BRANCH_CHANGED,
	INVESTOR_NOTE_ADDED,
	INVESTOR_FOLLOW_UP_ADDED,
	INVESTOR_FOLLOW_UP_DONE,

	RENTAL_RECORDED,
	RENTAL_DISTRIBUTED,
	RENTAL_REJECTED,
	LEDGER_ADJUSTMENT_POSTED,

	REFERRAL_LINKED,
	/** An investor joined the network referral scheme: made by an administrator, or through a network investor's code. */
	REFERRAL_NETWORK_JOINED,
	/** An administrator switched an investor between the online and network schemes. */
	INVESTOR_TYPE_CHANGED,
	INVESTOR_ACCOUNT_CREATED,
	/** An employee emailed a client a link to open a network investor account. */
	INVESTOR_INVITATION_SENT,
	/** A client opened their network investor account from an invitation link. */
	INVESTOR_INVITATION_ACCEPTED,
	/** A super administrator moved a member (and their downline) to another referrer. */
	REFERRAL_MOVED,
	/** A super administrator marked or unmarked a demo account, or changed its dummy orders or downline. */
	DEMO_ACCOUNT_CHANGED,
	REFERRAL_RATES_SCHEDULED,
	REFERRAL_RATES_CANCELLED,
	REFERRAL_COMMISSIONS_PAID,

	WITHDRAWAL_REQUESTED,
	WITHDRAWAL_CANCELLED,
	WITHDRAWAL_APPROVED,
	WITHDRAWAL_REJECTED,
	WITHDRAWAL_PAID,
	WITHDRAWAL_FAILED,
	WITHDRAWAL_BATCH_CREATED,
	WITHDRAWAL_BATCH_CANCELLED,
	WITHDRAWAL_BATCH_EXPORTED,
	FINANCE_TASKS_VIEWED,
	FINANCE_TASK_ASSIGNED,
	FINANCE_TASK_UNASSIGNED,
	WITHDRAWAL_BATCH_SENT,
	WITHDRAWAL_BATCH_CLOSED,
	WITHDRAWAL_BATCH_RECONCILED,
	WITHDRAWAL_DAY_CHANGED,
	WITHDRAWAL_MINIMUM_CHANGED,
	/** Charges, tax withheld, the second-approval threshold or the processing time changed. */
	WITHDRAWAL_SETTINGS_CHANGED,
	WITHDRAWAL_REVIEW_STARTED,
	WITHDRAWAL_REVIEW_RELEASED,
	WITHDRAWAL_REVIEWED,
	WITHDRAWAL_SENT_BACK,
	WITHDRAWAL_ON_HOLD,
	WITHDRAWAL_INFO_REQUESTED,
	WITHDRAWAL_INFO_PROVIDED,
	WITHDRAWAL_RESUMED,
	WITHDRAWAL_PAYMENT_INITIATED,
	WITHDRAWAL_NOTE_ADDED,
	WITHDRAWAL_RECEIPT_DOWNLOADED,
	PAYOUT_WEBHOOK_RECEIVED,
	SCHEDULED_WITHDRAWALS_RUN,
	WITHDRAWAL_RETURNED,
	REFERRAL_PAYOUT_MODE_CHOSEN,

	LEAD_CREATED,
	/** An employee opened a lead, with its contact details and history. */
	LEAD_VIEWED,
	LEAD_ASSIGNED,
	LEAD_WON,

	TICKET_OPENED,
	TICKET_ASSIGNED,
	TICKET_TEAM_CHANGED,
	TICKET_STATUS_CHANGED,
	TICKET_REOPENED,
	TICKET_PRIORITY_CHANGED,
	TICKET_ATTACHMENT_VIEWED,
	TICKET_CATEGORY_CHANGED,
	TICKET_ESCALATED,
	TICKET_SLA_BREACHED,
	TICKET_REPLIED,
	TICKET_NOTE_ADDED,
	TICKET_FEEDBACK_GIVEN,
	SUPPORT_SETTINGS_CHANGED,
	KB_ARTICLE_SAVED,
	KB_ARTICLE_PUBLISHED,
	KB_ARTICLE_ARCHIVED,

	STAFF_ACCOUNT_CREATED,
	TEMPORARY_PASSWORD_ISSUED,

	/** An account added an authenticator app (multi-factor sign-in). */
	MFA_ENROLLED,
	/** A wrong authenticator or recovery code at sign-in. */
	MFA_VERIFICATION_FAILED,
	/** A sign-in used a one-time recovery code instead of the authenticator. */
	MFA_RECOVERY_CODE_USED,
	/** An administrator removed an account's authenticator; staff must set one up again at next sign-in. */
	MFA_RESET,
	/** An investor who cannot use their authenticator was emailed a code to turn two-step sign-in off. */
	MFA_RESET_REQUESTED,
	/** An investor turned two-step sign-in off (with which kind of code). */
	MFA_DISABLED,

	REPORT_GENERATED,
	AUDIT_LOG_EXPORTED,
	/** Sign-in events past their retention period were deleted (how many, and up to when). */
	AUDIT_LOG_PURGED,

	/** A new version of the privacy notice was published. */
	PRIVACY_NOTICE_UPDATED,
	/** A person agreed to the privacy notice (which version, and where). */
	PRIVACY_CONSENT_GIVEN,
	PRIVACY_CONSENT_WITHDRAWN,
	/** Requests about personal data: made, taken back, and answered by an employee. */
	PRIVACY_REQUEST_CREATED,
	PRIVACY_REQUEST_CANCELLED,
	PRIVACY_REQUEST_CLOSED,
	/** An employee corrected a name, date of birth or nationality (which of them, not the values). */
	FIXED_DETAILS_CORRECTED,
	/** A person downloaded everything held about them. */
	PERSONAL_DATA_EXPORTED,
	NOMINEE_CHANGED,
	NOMINEE_VIEWED,
	/** The retention job deleted an enquiry, a support conversation, or a closed account's profile or records. */
	PERSONAL_DATA_ERASED,
	/** A breach notice was sent to the people affected. */
	BREACH_NOTICE_SENT

}
