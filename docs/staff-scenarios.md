# SeaLease staff and investor test scenarios

A cast of employees, one or two per job role, and the work each of them does. Run the scenarios in order: each one
leaves data the next one needs, and together they cover every staff page and every investor workflow.

The roles and permissions here are the defaults the database is seeded with (`V9__departments_roles_and_permissions.sql`
and later migrations). Admins can change them on **Roles**, so if a step is refused, check the role first.

Every person and email below is made up. Use your own test addresses (Mailpit locally) when you create the accounts.

> **Current jobs.** New employees are given one of the jobs in the table below. The older roles used by the cast in
> section 1 are retired: whoever has one keeps it until an admin gives them a new job, and nobody new can be given it.
> To run these scenarios with new accounts, give each person the job named in the last column.

| Job | Role | What they can do | Stands in for |
|---|---|---|---|
| Super Admin | `SUPER_ADMIN` | Everything, including staff, products, agreements, referral rates and settings | Arjun, Neha, Vikram, Meera, Rohan, Siddharth, Kavita, Varun |
| Operations Manager | `HO_OPERATIONS_MANAGER` | Branches, investors, leads, support | Priya, Sneha, Karan, Imran, Aditya, Gaurav |
| Finance Manager | `HO_FINANCE_MANAGER` | Approves withdrawals and corrections | Amit, Sunita |
| Payment Executive | `HO_PAYMENT_EXECUTIVE` | Checks and confirms payments | Pooja |
| Withdrawal Executive | `HO_WITHDRAWAL_EXECUTIVE` | Reviews withdrawal requests and forwards them for approval | Leela |
| Finance Executive | `HO_FINANCE_EXECUTIVE` | Pays approved withdrawals and payouts | Manish, Divya |
| Accounts Executive | `HO_ACCOUNTS_EXECUTIVE` | Keeps the ledger, prepares corrections | Rajesh |
| Compliance Executive | `HO_COMPLIANCE_EXECUTIVE` | Verifies identities and bank accounts | Farhan, Lakshmi, Deepak |
| Support Executive | `HO_SUPPORT_EXECUTIVE` | Answers tickets | Tanvi, Nikhil |
| Auditor | `HO_AUDITOR` | Views records | Ritu |
| Branch Manager | `BRANCH_MANAGER` | Views their branches' investors, orders, withdrawals and employees | |
| Branch Finance Executive | `BRANCH_FINANCE_EXECUTIVE` | Views their branches' investors and withdrawals | |
| Branch Relationship Manager | `BRANCH_RELATIONSHIP_MANAGER` | Looks after their branches' investors (overview, notes, follow-ups, maturities) and leads | |

Some pages are kept to the jobs that need them:

- **Invite Investor**: Super Admin, Operations Manager, Branch Manager, Branch Relationship Manager.
- **Returns credit, Referral rates, Payment gateway**: Super Admin.
- **Withdrawals** settings: only the Super Admin changes them. The Finance Executive sees them and generates payouts.
- **Withdrawal files**: Super Admin, Finance Manager, Finance Executive, Accounts Executive, Auditor.
- **Support Settings**: Super Admin, Operations Manager.

---

## 1. The cast

### Platform Administration

| Person | Role | What they can do |
|---|---|---|
| **Arjun Mehta** | `SUPER_ADMIN` (protected) | Everything enforced. The only role that can manage demo accounts. |
| **Neha Kulkarni** | `PLATFORM_ADMIN` | Users, staff, roles (`ROLE_MANAGE`), role assignment, departments, system settings (which also opens support settings and the knowledge base), terms, audit log, announcements, disabling and enabling accounts |
| **Vikram Rao** | `SECURITY_ADMIN` | Audit log, security dashboard, view roles and staff, suspend accounts |

### Investor Relations

| Person | Role | What they can do |
|---|---|---|
| **Priya Nair** | `INVESTOR_RELATIONS_MANAGER` | View, update and suspend investors, see full phone numbers, create network investors, view orders |
| **Rahul Joshi** | `INVESTOR_RELATIONS_EXECUTIVE` | View investors and orders (read only) |
| **Sneha Patil** | `INVESTOR_ONBOARDING_EXECUTIVE` | View investors, create network investors |
| **Karan Shah** | `INVESTOR_RELATIONS_SUPERVISOR` | View and update investors, full phone numbers, view orders |

### Investment Operations

| Person | Role | What they can do |
|---|---|---|
| **Meera Iyer** | `INVESTMENT_MANAGER` | View, create and update investment products, view orders |
| **Rohan Desai** | `PRODUCT_EXECUTIVE` | View, create and update investment products |
| **Anjali Gupta** | `ORDER_EXECUTIVE` | View products and orders, browse all orders (`RECORD_BROWSE`) |
| **Siddharth Menon** | `AGREEMENT_EXECUTIVE` | View orders, write the investment agreement wording |
| **Kavita Reddy** | `INVESTMENT_APPROVER` | View products, approve investments |

### Finance

| Person | Role | What they can do |
|---|---|---|
| **Amit Verma** | `FINANCE_MANAGER` | Finance overview, ledger, payouts view, payment search, withdrawals view, company bank accounts, reports, finance-team support tickets |
| **Pooja Singh** | `PAYMENT_EXECUTIVE` | Find payments by exact search, confirm or reject bank transfers, view company bank accounts |
| **Rajesh Kumar** | `ACCOUNTS_EXECUTIVE` | Ledger, post adjustments (each one needs a second person) |
| **Divya Pillai** | `PAYOUT_EXECUTIVE` | See and pay investor payouts that have fallen due |
| **Manish Agarwal** | `WITHDRAWAL_EXECUTIVE` | Withdrawals, generate payout runs, Processing (mark paid or failed) |
| **Leela Fernandes** | `WITHDRAWAL_OFFICER` | Review, approve or reject withdrawals (never review and approve the same one); cannot pay them or adjust the ledger |
| **Sunita Bose** | `FINANCE_APPROVER` | Ledger, adjustments, approvals queue (decide), approve or reject withdrawals |

### Compliance

| Person | Role | What they can do |
|---|---|---|
| **Farhan Sheikh** | `COMPLIANCE_MANAGER` | KYC review, bank account verification, view investors, audit log |
| **Lakshmi Krishnan** | `KYC_EXECUTIVE` | KYC review only |
| **Deepak Yadav** | `BANK_VERIFICATION_EXECUTIVE` | Bank account verification only |
| **Ritu Malhotra** | `COMPLIANCE_AUDITOR` | Audit log, reports (read only) |

### Customer Support

| Person | Role | What they can do |
|---|---|---|
| **Imran Khan** | `SUPPORT_MANAGER` | View and manage tickets, view investors, support settings, knowledge base, support analytics, announcements |
| **Tanvi Jain** | `SUPPORT_EXECUTIVE` | View and manage tickets |
| **Nikhil Bhat** | `SENIOR_SUPPORT_EXECUTIVE` | View and manage tickets, find payments by exact search, write knowledge-base articles |

### Sales & CRM

| Person | Role | What they can do |
|---|---|---|
| **Aditya Chopra** | `SALES_MANAGER` | View, create, update and assign leads |
| **Shreya Das** | `SALES_EXECUTIVE` | View, create and update leads |
| **Gaurav Saxena** | `CRM_ADMINISTRATOR` | View, create, update and assign leads |

### Partner Operations

| Person | Role | What they can do |
|---|---|---|
| **Harish Pandey** | `PARTNER_MANAGER` | Finance overview, any investor's downline, move members to another referrer |
| **Nisha Thakur** | `REFERRAL_EXECUTIVE` | Finance overview (referral commissions) |
| **Varun Kapoor** | `REFERRAL_CONFIGURATION_MANAGER` | Schedule and cancel referral rates |

### Business Intelligence

| Person | Role | What they can do |
|---|---|---|
| **Swati Mishra** | `BI_MANAGER` | View and generate reports, statements, report history, support analytics |
| **Rakesh Nanda** | `FINANCIAL_ANALYST` | Reports, finance overview |
| **Pallavi Ghosh** | `BUSINESS_ANALYST` | Reports (read only) |

### Investors (the customers in the story)

| Person | Type | How they arrive |
|---|---|---|
| **Suresh Patel** | Network investor | Created by Sneha (onboarding). Earns referral commission every month on four levels. Can pay in cash at the office. |
| **Asha Patel** | Network investor | Suresh's downline (level 1) |
| **Ravi Patel** | Network investor | Asha's downline (level 2 under Suresh) |
| **Zoya Ali** | Online investor | Signs up on the website. Pays online. Earns a one-time commission on the first order of each person she refers directly. |
| **Kabir Ali** | Online investor | Signs up through Zoya's referral link |
| **Demo Investor** | Network investor | Turned into a demo account by Arjun |

---

## 2. Setting up (Day 0)

### S0.1 Super admin prepares the platform (Arjun)

1. Sign in as the bootstrap super admin.
2. **Departments**: check that the nine seeded departments are active. Create a test department, then deactivate it.
3. **Roles**: open each department section and check the seeded roles and their permission counts. Create a custom
   role `FIELD_AGENT` (Sales & CRM: `LEAD_VIEW`, `LEAD_UPDATE`) and confirm it shows the "Custom" badge.
   Try to edit `SUPER_ADMIN`: it is protected and must refuse.
4. **Permissions**: filter by Sensitive and by Reserved, search "withdraw", and jump between categories.
5. **Staff Management → New employee**: create every employee in section 1. Choose **Head Office** or
   **Branch** (and which branches), then their job, and check what it can and cannot do. Copy or email the temporary password shown on the credentials card.
6. Sign in once as each employee. Each one must change the temporary password, and the menu shows only their pages.

   Staff can give roles to, reset the password of, or suspend only staff whose permissions they hold all of. With
   the seeded roles that leaves only the super admin able to do it for most employees, so steps 7 and 8 are Arjun's.
7. **Staff → an employee** (Arjun): change Tanvi's roles from Support executive to Senior support executive. Her menu
   changes the next time she signs in, and the audit log has "Roles changed". Neha (`USER_ROLE_ASSIGN`) is refused,
   because she lacks Senior support's permissions, and nobody can change their own roles.
8. **Investor Management → an employee → Password** (Arjun): issue a new temporary password for an employee who forgot
   theirs. It is emailed to them, and they must change it at their next sign-in.
9. **Departments → Finance** (Neha, `DEPARTMENT_MANAGE`):
   - **Assign an employee** to the department, then check they appear under its employees.
   - Assign **Sunita** to Finance first (only a member can be head), then set her as **Department head**.
   - Edit the department's **Details**, then check the change in the department's history.
   - Check the department's roles list shows the seven finance roles.

**Check:** a role chip and a department chip appear on each staff row. **Audit log → Access control** shows one
"Staff account created" and one "Roles changed" entry per employee.

### S0.2 Platform configuration (Neha, Arjun)

1. **Platform config → Overview**: every card shows live values. A card with an amber "Needs a look" edge
   (no API keys, no webhook secret, no active company account, no referral rates) must be fixed before going on.
2. **Company accounts** (Amit): add two company bank accounts. The IFSC fills in the bank name. Deactivate one, then
   reactivate it. With none active, a warning appears and investors cannot pay by bank.
3. **Returns credit** (Neha): pick an interval (for example every hour) and save. The banner shows the new interval
   and "Last changed … by Neha".
4. **Withdrawals** (Neha): set the minimum, flat and % charges, TDS, the second-approver threshold and the
   processing days shown to investors.
5. **Referral rates** (Varun): schedule levels 1 to 4 and the online one-time rate, starting now. Schedule a second
   change for next week, then cancel it. The history shows one "In force" and one "Cancelled".
6. **Payment gateway** (Neha): check the key and webhook status, turn online payments on, set the checkout limit and
   the holds.
7. **Terms** (Neha): save a new version of the terms. The version number goes up, and "View page" opens `/terms`.
8. **Agreement** (Siddharth): edit the investment agreement wording using the placeholders, then download the sample PDF.

**Negative checks:** Rahul (read-only investor relations) cannot see Platform config at all. Amit sees only
Company accounts there. Manish can generate payouts but not change the withdrawal settings.

---

## 3. Products and onboarding (Day 1)

### S1.1 Create and publish an investment product (Rohan, Meera, Kavita)

1. Rohan creates a plan: who it is offered to (online or network investors), name, summary, tenure in years, annual
   return %, unit price and minimum units. It starts as **Draft**.
2. Meera reviews the draft and edits the return % with **Edit draft**. Only drafts can be edited.
3. Kavita (`INVESTMENT_APPROVE`) opens the plan and clicks **Publish plan** (**Open**). The terms become binding.
   Rohan and Meera do not see the Publish button.
4. An online plan appears on the landing page carousel and on `/plans`, and **View as investor** opens it as an
   investor sees it. A network plan is offered only to network investors.

**Check:** the Investment Products list shows the plan as Open. The audit log has "Product created", then
"Product updated", then "Product published".

### S1.1b Plan life cycle (Rohan, Kavita)

1. Rohan creates a second draft. Kavita **cancels** it with a reason. It shows as **Cancelled**, with the reason under
   Terms, and cannot be published.
2. After S3, Kavita **closes** the first plan to new investors (**Closed**). Investors who already invested keep their
   term and keep earning returns. New investors can no longer order it.
3. Kavita **reopens** the closed plan with **Reopen plan** (**Open** again, on the same terms). New investors can
   order it again. Rohan and Meera do not see the button.

### S1.2 Invite and create a network investor (Sneha, Priya)

1. Sneha uses **Invite Investor** to send Suresh an invitation. Suresh opens the email and accepts the invitation,
   setting his password.
2. Sneha creates Asha as a network investor with Suresh as her referrer, then Ravi with Asha as his referrer.
3. Priya opens Suresh in **Investor Management**. She sees his full phone number (`PHONE_NUMBER_VIEW`) and updates
   his address. Rahul opening the same page sees only the last four digits of the phone number, and no edit buttons.

### S1.3 Online sign-up through a referral (Zoya, Kabir)

1. Zoya registers on the website, accepts the terms, verifies her email with the code, and signs in.
2. Zoya copies her referral link from her account. Kabir opens it and registers.
3. **Referral Commissions** (Nisha) shows Zoya with Kabir as a direct referral on the online scheme.

**Negative check:** Zoya mistypes her password at sign-in five times. The account is locked, Vikram sees it on
**Security → Locked accounts**, and it unlocks by itself at the time shown.

### S1.4 A lead becomes an investor (Shreya, Aditya, Gaurav)

1. A website enquiry arrives as a **New** lead (source: Website). Shreya creates another lead by hand (source: Staff).
2. Aditya assigns both leads to Shreya. Gaurav reassigns one of them to himself.
3. Shreya logs a call, sets a follow-up for tomorrow and moves the lead through the stages:
   **Contacted → Qualified → Proposal**. The next day, the overdue follow-up chip shows on the Leads list.
4. The lead signs up, and Shreya marks it **Won**. The other lead is marked **Lost** with a reason.

**Check:** the stage cards show the counts moving. The "Mine" and "Due" filters work.

---

## 4. Verification (Day 1 to 2)

### S2.1 KYC (Zoya, Lakshmi, Farhan)

1. Zoya fills in her personal details first (date of birth, nationality, address): no document can be uploaded
   before they are complete. She opens **Profile → Verification**, uploads her signature and leaves. The submission is
   saved as a **Draft** (a draft may start with just the signature). She comes back, uploads PAN and Aadhaar
   ("3 of 3 uploaded"), and submits (**Pending**).
   - Try a 3 MB image first: the upload is refused with the 2 MB limit, and **everything she typed and picked stays
     filled in**.
2. Lakshmi opens **KYC & Bank Verification** and **takes** the submission from the Pending tab, so nobody else works
   on it at the same time ("KYC review taken" in the audit log). She opens each document and **rejects** it:
   "Aadhaar photo is blurred".
3. Zoya sees the rejection reason, uploads all three documents again (a rejected submission is not reused; the page
   says so), and resubmits.
4. Lakshmi approves. If the name on the documents does not match the account name, a mismatch card warns her first.
5. Farhan checks the Approved tab and returns one of his own taken reviews to the queue.

**Check:** **Security → Staff access to personal data** counts Lakshmi's opened KYC documents. The audit log has
"KYC submission opened", "KYC rejected", "KYC submitted" and "KYC approved".

### S2.2 Bank account (Zoya, Deepak)

1. Zoya adds a bank account with a passbook or cheque photo as proof.
2. Deepak opens it from the bank-to-verify chip on the verification page, checks the holder name, number and IFSC
   against the proof, and **verifies** it.
3. Zoya adds a second account, and Deepak **rejects** it with a reason. Zoya adds a third account; once Deepak
   verifies it, she makes it her **primary** account herself (only a verified account can be primary).

**Negative check:** Lakshmi (KYC only) cannot open bank verification, and Deepak cannot decide KYC.

Repeat S2.1 and S2.2 for Suresh, Asha, Ravi and Kabir so that every investor can withdraw later.

---

## 5. Orders and payments (Day 2 to 3)

### S3.1 Online payment (Zoya)

1. Zoya opens **Invest**, picks the plan and a quantity, and pays through Razorpay checkout.
2. The order goes from **Pending payment** to **Confirmed** when the payment succeeds, and an invoice is issued.
3. The investment agreement is issued. Zoya reads and **accepts** it, and the holding goes from **Awaiting acceptance**
   to **Active**. The term starts when she accepts.

### S3.1b Bank transfer into a virtual account (Zoya, Neha)

Needs Smart Collect activated on the Razorpay account and **Bank transfer into a Razorpay virtual account** switched
on in Platform config → Payment gateway.

1. Zoya orders and chooses bank transfer. She is shown her own virtual account number and IFSC, and the order is held
   for the bank-transfer hold (in hours).
2. She transfers the amount from her bank. Razorpay's signed notification arrives, the payment is matched to the
   order without anyone confirming it, and the order becomes **Confirmed**.
3. She transfers less than the order total on a second order. The order is **not** confirmed: the money is flagged
   **Refund required** instead of being kept, and is refunded as in S3.6. A second transfer into a virtual account
   that is already settled is recorded as its own payment: it pays the order if the order is still waiting,
   otherwise it is also flagged for refund.
4. Neha switches the virtual account option off. New orders no longer offer it, and orders already started still
   complete.

### S3.1c Gateway money with no matching order (Pooja)

1. A Razorpay payment arrives for an order or virtual account that is not ours (for example a stale checkout).
   It is recorded once on **Unmatched Receipts**, even if Razorpay sends the notification again ("Payment
   unmatched received" in the audit log).
2. Pooja traces it and resolves it: matched to an order, or marked for refund.

### S3.2 Bank transfer (Suresh, Pooja)

Bank transfer and office cash are for network investors. Online investors pay through the gateway (or a virtual
account); they are offered bank transfer and wallet only while online payments are switched off.

1. Suresh orders and chooses bank transfer. He picks one of the active company accounts and enters his transaction ID.
2. Pooja (`PAYMENT_CONFIRM`) sees it in the pending queue on **Payments**, **takes** it so nobody else works on it,
   compares the amount with the bank statement and **confirms** the payment. Staff who may only search payments
   (Nikhil) see nothing until they search for the exact reference.
3. Suresh places a second order and enters a wrong transaction ID. Pooja takes and **rejects** that payment with a
   reason.

**Negative checks** when Pooja confirms a transfer:
- She enters an amount received that differs from the amount due. It is refused: partial or excess transfers must
  be returned to the investor.
- She enters a bank reference already recorded for another payment. It is refused, naming the other payment.
- Rahul (no `PAYMENT_CONFIRM`) cannot open Payments at all.
4. Kabir pays his first order online, and Zoya earns the one-time online referral commission for him (**Referral
   Commissions**).

### S3.3 Cash at the office (Suresh, Asha, Ravi)

1. Suresh, Asha and Ravi place orders and pay in cash at the office. Pooja confirms each payment.
2. Each one accepts their agreement, and their holdings become Active.

### S3.4 Order that expires (Kabir)

1. Kabir places an order and does not pay before the hold ends (set in Platform config → Payment gateway). The order
   becomes **Expired** and no longer reserves anything on the plan.

### S3.5 Unmatched receipt (Pooja, Amit)

1. A bank credit arrives that matches no order. It appears on **Unmatched Receipts**.
2. Pooja matches it to the right order, or Amit marks it resolved with a note.

### S3.6 Refund that needs a second person (Rajesh, Sunita)

1. A payment that was taken twice is marked **Refund required**. Rajesh (`FINANCE_ADJUST`) requests the refund.
   Pooja cannot: confirming payments does not include refunding them.
2. The request appears on **Approvals → Pending** as a "Payment refund". Whoever made the request sees
   "You made this request, so someone else must decide it".
3. Sunita approves it ("Approve and run"), so the refund runs. A second refund request is rejected with a reason,
   and the reason shows on the Rejected tab.

### S3.7 Orders desk (Anjali, Siddharth, Rahul)

1. Anjali browses all orders, filters by status (including Cancelled), and opens an order and its invoice.
2. Siddharth opens a confirmed order and checks the agreement issued and accepted.
3. Rahul can view orders but not change anything.

---

## 6. Earnings and referrals (Day 3 to 30)

### S4.1 Returns credited (Zoya, Suresh)

1. When each interval ends, returns are credited to the investor's wallet (see S0.2 step 3).
2. Zoya's **Dashboard** and **Earnings** pages show the returns earned, upcoming returns and term progress.
3. **Portfolio** lists each holding with its term. **Orders** lists each order with its invoice.

### S4.2 Network commission (Suresh, Harish, Nisha)

1. As Asha and Ravi earn returns, Suresh earns level 1 and level 2 commission every term month.
2. Nisha checks **Referral Commissions**: the in-force rates are shown, and the commission list includes Suresh.
3. Harish opens **Referral Management**, finds Suresh, and drags Ravi to sit directly under Suresh.
   The tree updates, and the audit log has "Referrer changed".

### S4.3 Monthly payouts (Divya, Amit)

1. Payouts that have fallen due show on **Investor Payouts** (a green or amber panel showing what is due).
2. Divya pays them. Amit can view them but not pay.

### S4.3b A holding reaches maturity (Suresh, Divya)

Use a plan with a one-year tenure, or a demo account, to reach the end of a term.

1. At the end of the term, the last payout falls due. Capital is paid back only on holdings whose plan returns it
   (holdings sold before capital returns ended); the Capital column shows on **Investor Payouts** only when a payout
   includes capital. Under the current agreement ("the investment amount is not repaid") the last payout is rent only.
2. Divya pays it. The holding becomes **Matured** ("Holding matured" in the audit log).
3. Suresh's **Portfolio** shows the holding as matured, with no more returns to come.

### S4.4 Reinvest from balance (Zoya)

1. Zoya uses the reinvest button on her dashboard to place a new order paid from her wallet balance.

---

## 7. Withdrawals (Day 30)

### S5.1 Online withdrawal request (Zoya, Leela, Sunita, Manish)

1. Zoya requests a withdrawal of her returns. Charges and TDS are shown before she confirms.
   - Try an amount below the minimum: it is refused.
   - Only one withdrawal per wallet can be open at a time: a second request waits until the first is settled.
2. Leela (`WITHDRAWAL_REVIEW`) opens **Withdrawals → New**, presses **Review** (**Under review**), puts it
   **On hold**, and asks Zoya for information. Manish (`WITHDRAWAL_PROCESS`) cannot review.
3. Zoya provides the information, and the withdrawal goes back to review by itself. (**Resume** is for a hold made
   without asking the investor anything.)
4. Leela presses **Forward for approval**, with an optional note, and can no longer approve this one.
   Sunita finds it under **New → Awaiting approval**, reads the note, and **approves** it, or **sends it back** to be
   reviewed again. If the amount is above the second-approver threshold, it stays **Awaiting approval** until a second,
   different approver (another finance approver, or the super admin) also approves.
5. Manish opens **Withdrawals → Ready to pay**, ticks the withdrawal, presses **Check and total** (it shows the
   totals, and anything that cannot be paid and why), then **initiates the payment**. It is batched and goes straight to **Processing**, under
   **Withdrawals → Processing**. Sunita cannot initiate payments. Nobody can pay a
   withdrawal they approved, not even the super admin.
6. Manish takes the task and marks it **Paid** with the bank reference. A second test withdrawal is marked
   **Failed** with a reason; Manish then resolves it as **Returned**, and the money is back in Zoya's wallet.
7. Zoya sees each status change and downloads her receipt.

**Negative checks:** Sunita rejects one request with a reason, and Zoya cancels another while it is still Submitted.

### S5.1b How a network investor is paid (Suresh, Asha, Manish)

1. An investor with no verified bank account who has not chosen a payout method is paid **in cash** at the office by
   default (Asha, if she has not added a bank account by now). Suresh, who has a verified primary account, is paid **by bank** by default.
2. Suresh opens **Withdrawals** on his account and chooses cash at the office ("Referral payout mode chosen" in the
   audit log). The choice applies to withdrawals made from then on.
3. Manish (`WITHDRAWAL_PROCESS`) opens Asha in **Investor Management → Withdrawals** and sets her to bank on her
   behalf, after her bank account is verified.
4. Zoya (online) sees that she is always paid by bank and cannot change it. Staff cannot change it for her either.

### S5.1c Payout provider notification (Manish, Amit)

1. Manish initiates a withdrawal payment through the payout provider (**Processing**).
2. The provider's signed notification arrives and settles it as **Paid** ("Payout webhook received" in the audit
   log). Nothing is marked paid on a staff member's word alone: only a verified notification, a reconciled bank
   sheet, or the bank reference entered by finance does that.
3. A notification that is unclear (still processing, unknown, or with an amount that does not match) is recorded and
   left for Amit to reconcile. It is never retried automatically, so nothing is paid twice.

### S5.2 Network payout run (Manish, Amit)

1. Manish opens **Platform config → Withdrawals** and clicks **Generate returns payout**. Every eligible network
   investor's returns move into withdrawal in progress, and the run waits for approval. Cash is in whole rupees; the
   paise stay in the wallet.
2. He runs **Generate referral payout** separately.
3. The runs appear in **Runs** as "Waiting for approval", with "N left out" (for example an investor without a verified
   bank account), each with a reason. Manish cannot approve his own runs, and there is nothing to pay yet.
4. Amit (a Finance Manager) opens **Withdrawals → Payout runs**, checks who each run pays, and approves it. Bank payees
   then go on a bank sheet, and cash payees on a cash batch. Rejecting it, with a reason, puts the money back in the wallets.
5. Under **Withdrawals → Withdrawal files**, Manish opens the batch and downloads the Excel bank sheet to pay from.
6. He fills in Status (PAID or FAILED), UTR and Remarks in that sheet and uploads it on the same page. **Check the sheet**
   shows what will be paid and failed, and any row to correct; **Record results** then records the whole batch at once.
7. Or, one by one, Manish works **Withdrawals → Processing**: To do → mark each one paid, or failed with the reason. **Done** shows the outcomes,
   and **All** shows both. Whoever approved a run cannot pay it.

---

## 8. Ledger and reconciliation (Day 30)

### S6.1 Ledger adjustment (Rajesh, Sunita)

1. Rajesh opens **Financial Ledger**. He checks that the trial balance balances and filters by Investors, Platform,
   and Cash and deposits.
2. He posts an adjustment to correct a wrong credit. It goes to **Approvals** as a "Ledger adjustment".
3. Rajesh cannot approve his own request. Sunita approves it, and the entry posts.

### S6.2 Reconciliation (Amit)

1. Amit opens **Reconciliation**. Sections with no issues are compact, and sections with issues have an amber edge
   and action links. He follows each link and clears the issue.

### S6.3 Branch cash (a Branch Manager, a second branch's manager, Head Office finance)

1. The Finance Manager opens **Branch Cash**, chooses a branch and saves the **Most cash it may hold** under **Settings**. Before that, nobody can ask
   for or send cash there.
2. The Branch Manager opens **Branch Cash** and asks for cash. The Finance Manager approves it under **Cash
   Movements**, a Finance Executive marks it as sent, from the bank with the cheque number or from Head Office's cash,
   and the Branch Manager counts it. Only then is it in the branch's book.
3. The Branch Manager asks to pay an expense. Once it is approved, the amount is **Reserved** and no longer **Free**.
   They pay it and enter the bill number.
4. They record a bank deposit with its slip number. It leaves the book at once, and an Accounts Executive confirms it.
5. They send cash to the second branch, whose manager counts less than was sent and says why. It shows **Count
   differs** until the Finance Manager settles it.
6. **Reconciliation → Branch cash** agrees.

**Negative checks:** asking for more than is free, using a slip number twice, approving one's own request, counting
cash one sent, and opening another branch's book are all refused.

### S6.4 Investors' cash at a branch (a Branch Finance Executive, Head Office finance, a network investor)

1. The Finance Manager opens the branch under **Branch Cash**, sets both limits and ticks **Takes its investors' cash**
   and **Pays its investors in cash**.
2. An investor of that branch chooses **Pay in cash** on an order. The page shows the branch's address and asks for no
   receipt number.
3. The Branch Finance Executive opens **Cash Desk**, finds the investor under **To receive**, enters the cash counted and
   prints the `CR-` receipt. The amount is in the cash book at once; the order is still not confirmed.
4. A Payment Executive opens **Payments → Cash expected**, sees the branch, the receipt and who took the cash, and
   confirms it. The order is confirmed.
5. For another order they reject the payment instead. The cash stays in the book under **Owed to investors**. Finance asks
   for the refund on the order, a second person approves it, and only then can the desk hand the cash back.
6. An approved cash withdrawal appears under **To pay**. The Branch Finance Executive checks identity, pays it and prints
   the `CP-` receipt.
7. While another cash order and an approved cash withdrawal wait, move the investor to a second branch. Both stay on the
   first branch's desk and still count under **Owed to investors**; only what the investor starts after that goes to the second.
8. The Finance Manager switches off **Pays its investors in cash**. The withdrawal stays on the desk, blocked, and the Finance
   Manager's **Today** and the branch's page warn about it. On **Cash Desk** they choose **Move to another branch…** with a
   reason, and the second branch can pay it. The audit log shows who moved it, from where to where, and why.
9. **Reconciliation → Branch cash** agrees.

**Negative checks:** moving cash without a reason, moving it to a branch that does not handle it, moving it as a branch
employee, moving it after it was paid, deactivating a branch that has any unfinished cash withdrawal, even one not approved yet, or an unpaid refund, taking a different amount, going over the investor's daily limit, paying more than the branch has,
confirming cash one took, handing back cash before the refund is approved, marking a branch's payout paid from Head
Office, and serving another branch's investor are all refused.

### S6.5 Daily closing (a Branch Manager, Head Office accounts and finance)

1. The Branch Manager opens **Daily Closing** and presses **Close the day**. They enter how many of each note they have.
   The page shows the total and any difference while they type.
2. When it agrees they close the day. From then on nobody can record cash at the branch that day.
3. An Accounts Executive opens **Daily Closing** and accepts it.
4. On another day the count is ₹500 short. The branch must say why. The book does not change, and the difference shows on
   the branch's page until the Finance Manager chooses **Settle difference**, which records a correction. Until then the
   missing ₹500 is taken off **Free to use**, and nobody can spend, send or pay it out.
5. The Finance Manager can reopen the latest closing while no cash has moved since. The branch then counts again.

6. A day without cash is closed too, holidays included: the next morning the branch counts and closes each missed day in turn.
7. When the Branch Manager is away, the Branch Finance Executive closes the day. The closing shows who counted.

**Negative checks:** recording cash after closing, recording cash while an earlier day is open, accepting a closing that
has a difference, deciding on one's own closing, and closing another branch's day are all refused.

### S6.6 Overview and reports (a Branch Manager, a Relationship Manager, Head Office)

1. The Branch Manager signs in. **Today** shows their own branch's cash in and out, what waits for Head Office and what is
   to be handed over. A Finance Manager sees the same figures added up over all branches, and the bank's.
2. A Finance Manager opens **Branches by Day** and chooses yesterday: each branch's cash and whether it closed the day.
3. They open **Reports → Branch reports → Cash received, by date approved**, choose a branch and download it.
4. The Branch Manager opens **Reports** and finds only branch reports, with their own branch's rows and no download.
5. The Relationship Manager finds the reports on investors, investments, payments and withdrawals, not the cash book.

**Negative checks:** a branch employee opening a company-wide report, or putting another branch's id in the address, sees
nothing of it.

---

## 9. Support (any day)

### S7.1 Ticket life cycle (Kabir, Tanvi, Nikhil, Imran)

1. Kabir opens a ticket, **Payments → Payment pending**, with a screenshot attached.
2. Tanvi takes it (**Open → In progress**) and replies asking for the transaction ID. A public reply puts the ticket
   in **Waiting on customer** by itself.
3. Kabir replies, and the ticket goes back to **Open**. Tanvi adds an internal note that Kabir cannot see.
4. Tanvi escalates it to Nikhil (**Escalated**). Nikhil finds the payment by exact search and hands the ticket to the
   finance team (**Waiting on internal**). Amit, who holds `FINANCE_TICKET_HANDLE`, picks it up.
5. The ticket is **Resolved**. Kabir rates it, and the star rating shows on the ticket.
6. Kabir reopens it: it is **Open** again, with "Reopened" in its history. Tanvi resolves it again and then
   **closes** it.

**Check:** the SLA bar on the ticket shows the time left. Imran uses the queue tabs, search, "More filters" and the
bulk actions to reassign or close several tickets at once.

### S7.2 Support configuration (Imran, Nikhil, Swati, Tanvi)

1. **Support Settings** (Imran, `SUPPORT_CONFIG_MANAGE`): SLA policies, business hours, categories, auto-assignment
   and escalation. Tanvi can read the settings but not change them.
2. **Knowledge Base** (Nikhil, `KNOWLEDGE_BASE_MANAGE`): write an article, publish it, then archive it. Kabir finds a
   published customer article when he searches before opening a ticket; internal articles stay staff-only. Tanvi can
   read articles but not edit or archive them.
3. **Support dashboard and feedback** (Swati, `SUPPORT_ANALYTICS_VIEW`): change the period and check the ticket
   volumes and ratings. Swati sees the analytics without being able to work tickets.

### S7.3 Announcements (Imran, Neha)

1. Send an announcement to each audience in turn: everyone, investors, online investors, network investors, and
   staff. The "Before you send" card is shown. The right people see each announcement in their notifications.

---

## 10. Reports (Day 31)

### S8.1 Reports and statements (Swati, Rakesh, Pallavi, Ritu)

1. Swati opens **Reports**. She changes the period (pill presets or dates), opens a report, and changes its filters,
   columns and page. She downloads it as CSV and as Excel or PDF.
2. Under **Documents**, she downloads an investor's statement.
3. **History** lists every download, with who made it and when.
4. Rakesh and Pallavi can view reports. Pallavi cannot download (no `REPORT_GENERATE`).
5. Ritu (auditor) can view reports, the audit log and the security dashboard (`AUDIT_VIEW`), and nothing else.

**Check:** each download counts under **Security → Staff access to personal data → Reports**.

---

## 11. Security and audit (every day)

### S9.1 Security dashboard (Vikram)

1. Vikram opens **Security** and switches between 24 hours, 7 days, 30 days and 90 days.
2. The banner shows "All quiet", or lists the issues: failed sign-ins (amber), locked accounts or stolen-token
   alerts (red).
3. He opens the failed sign-ins by account and by IP, the locked accounts, the staff access to personal data, the
   access and settings changes, and the security events.
4. He suspends a staff account that should not be signing in (only staff whose permissions he holds all of), then
   reactivates it. Reactivating needs `USER_SUSPEND`, so Neha cannot.

### S9.2 Audit log (Farhan, Ritu)

1. They filter by category, by who did it, by action, by IP, by record and by dates. Each active filter shows as a
   chip, and removing a chip removes that filter.
2. They open an entry to see the old and new values, the IP and the device.
3. Farhan downloads the filtered log as CSV. The download itself is audited ("Audit log exported").

---

## 12. Demo accounts (Arjun)

1. **Demo accounts**: find "Demo Investor" and make them a demo account with a one-year time frame.
2. Add two dummy orders of real plans, three dummy downline members on two levels, and one order for a member.
3. Check the month-by-month figures and the payouts list. Sign in as the demo investor: their pages show the dummy
   figures, and each order has an invoice (`INV-D…`) that says it is a demonstration.
4. Change the time frame, remove a member (which also removes everyone below them), then **Stop the demo**. Their
   pages show their real figures again.

**Check:** the network payout run in S5.2 leaves demo accounts out.

---

## 13. Account housekeeping (any day)

1. **Forgot password** (Kabir): request a reset, open the email, and set a new password. Vikram sees
   "Password reset" on the security dashboard.
2. **Change password** (any staff member): change it from the profile.
3. **Sign out everywhere** (Zoya): every other session ends.
4. **Disable and enable** (Neha): disable a user who has left, then enable them again.
5. **Profile** (Suresh): update his profile and tax information. Only Priya and Karan can edit his details from the
   staff side.

---

## 14. Investor self-service (any day)

### S10.1 Onboarding and email (Zoya)

1. Right after sign-up, Zoya's dashboard shows a "confirm your email" reminder. She closes it, and it does not come
   back for the rest of that session.
2. **Profile → Email**: she confirms her email address with the emailed code, and the page shows it verified.
   She asks for the code to be sent again once, and the new code works. (Check and note whether the earlier code
   still works.)
3. She clicks **Complete onboarding** on the dashboard. It takes her to the first step still to do, in this order:
   email, personal details, identity verification, then a bank account. With all four done, it opens her verification
   status instead.

### S10.2 Notifications (Zoya, Kabir)

1. As S2 to S5 happen (KYC decided, payment confirmed with the agreement to accept, withdrawal paid, ticket replied to), the bell
   shows an unread count, and the list under it shows the latest items.
2. **Notifications** lists them all. Opening one marks it read, and the count goes down.
3. **Settings → Notifications**: Kabir turns email notifications off. The next event still shows in his bell, but no
   email arrives in Mailpit. He turns them back on, and emails arrive again. Save the SMS switch too, and check that
   it is kept (only the setting is tested: this setup sends no SMS).
4. **Settings → Password**: Kabir changes his password, and then signs in with the new one.

### S10.3 My referrals (Zoya, Suresh)

1. **Referrals**: Zoya copies her referral link and sees Kabir under level 1, with the commission she earned for him.
2. Suresh (network) opens each level (1 to 4). Asha is on level 1, and Ravi is on level 1 or 2 depending on S4.2.
3. He opens a member's page and sees that member's investment and the commission it earned him.
4. Before anyone has joined through her link, Kabir's referrals page shows "No referrals yet".

### S10.4 Statements and downloads (Zoya)

1. **Statements**: Zoya picks a period of up to a year. The page lists her withdrawals, where each was paid and its
   status. She views the statement, then downloads it. A period longer than a year is refused.
2. From **Orders → an order** she downloads the invoice PDF.
3. From **Portfolio → a holding** she opens and downloads the agreement she accepted.
4. From **Withdrawals → a paid withdrawal** she downloads the receipt. An unpaid withdrawal has no receipt.

### S10.5 Help articles (Kabir)

1. **Support → Articles**: Kabir browses the published customer articles from S7.2 and opens one.
2. While typing a new ticket's subject ("withdrawal not received"), matching articles are suggested before he
   submits. Internal articles never appear.
3. He rates an article once. A second rating of the same article is refused.

---

## 15. More staff pages (any day)

### S11.1 Staff dashboard (Arjun, Amit, Tanvi)

1. Each employee's **Dashboard** shows only the sections their permissions allow. Arjun sees all of them, Amit sees
   finance, and Tanvi sees support.
2. Each figure links to the page behind it (for example pending KYC → the verification queue). The numbers match
   those pages.

### S11.2 Ticket for a customer (Tanvi)

1. A customer phones in. Tanvi opens **Support → New ticket**, searches for the customer by email or ID, and opens a
   ticket for them with a category and priority.
2. The ticket shows on the customer's own **Support** page, and they can reply to it.

### S11.3 Escalations record (Imran)

1. After S7.1, **Support → Escalations** lists every escalation: who or what raised it (a person, or an automatic
   rule such as an SLA breach), why, and to which level.
2. Escalating a ticket a second time to the same level is refused: escalation only goes up.

### S11.4 One ledger account (Rajesh)

1. From **Financial Ledger**, Rajesh opens one account (for example an investor's returns wallet). The page lists
   every entry with its date, its transaction and the running balance.
2. Rajesh's adjustment from S6.1 appears on both accounts it touched. An account with no entries shows "No entries".

### S11.5 Withdrawal files and one withdrawal (Amit, Manish)

1. **Withdrawals → Withdrawal files → a batch**: Amit sees the batch's withdrawals and totals, and downloads its
   Excel sheet and any files attached to it.
2. **Withdrawals → one withdrawal**: Manish sees the whole history of that withdrawal (each status, who changed it
   and when, notes), and downloads the receipt once it is paid.

### S11.6 Staff document downloads (Anjali, Lakshmi, Deepak, Tanvi)

1. Anjali downloads an order's invoice PDF and the agreement for one of its holdings.
2. Lakshmi opens a KYC document, Deepak opens a bank proof, and Tanvi opens a ticket attachment.
3. Every one of these opens appears on **Security → Staff access to personal data** under that person.

---

## 16. Public website (no sign-in)

### S12.1 Pages anyone can open

1. The landing page shows live figures (from the public stats) and the open online plans in the carousel.
2. `/plans` lists the online plans, and each plan page shows its terms. Network plans never appear here.
3. `/terms` shows the terms in force from S0.2, and `/credits` lists the photo credits.

### S12.2 Website enquiry becomes a lead (visitor, Shreya)

1. A visitor fills in the enquiry form on the landing page. A **New** lead with source **Website** appears on
   **CRM & Leads**, with the visitor's details.
2. The form always gives the same reply, so it never reveals whether an email is known. Sending it with a
   registered investor's email creates no lead (they are already a customer). A bot that fills the hidden honeypot
   field is dropped silently.
3. Sending the form many times in a row from one address is stopped by the rate limit.

### S12.3 Open plans API

1. `GET /api/open/v1/plans` returns the open online plans as JSON without signing in. `?status=CLOSED` returns the
   closed ones. `GET /api/open/v1/plans/{code}` returns one plan.
2. Nothing about investors, and no way to buy or change anything, is available here.
3. Calling it many times a minute from one address is limited.

### S12.4 Address pickers (Zoya)

1. On the profile form, choosing a country loads its states, and choosing a state loads its cities.

---

## 17. Background jobs

These run on their own. Locally you can shorten the intervals with the settings named below; on the server they use
the defaults.

| Job | Default timing | Scenario |
|---|---|---|
| Order expiry | every 60 s | S3.4: an unpaid order expires when its hold ends |
| Returns crediting | hourly sweep | S4.1: returns for every ended hour are credited |
| SLA monitor | every minute | S12.5 below |
| Ticket auto-close | every 15 min, after 24 h resolved (`APP_SUPPORT_AUTO_CLOSE_AFTER`) | S12.6 below |
| KYC follow-up | every 15 min, 24 h after sign-up (`APP_KYC_FOLLOW_UP_AFTER`) | S12.7 below |
| Reconciliation | daily at 06:00 IST | S12.8 below |
| Event and email sender | every second | S12.9 below |

### S12.5 SLA breach (Tanvi, Imran)

1. Leave an **Urgent** ticket unassigned and unanswered past its first-response target.
2. Within a minute the ticket shows the target as breached, the SLA bar turns red, and the escalation and automation
   rules from S7.2 run once (for example notifying Imran). Waiting longer does not repeat them.

### S12.6 Resolved ticket closes by itself (Kabir)

1. Tanvi resolves a ticket and Kabir does nothing. After the auto-close time, the ticket becomes **Closed** on its own.
2. If Kabir replies before then, the ticket is reopened instead and is not closed.

### S12.7 KYC follow-up (Kabir)

1. Register an investor and leave KYC undone. After a day (or the shortened setting), the system opens one support
   ticket for them about verifying their identity. Support can follow up on it, and the investor can reply.
2. Running the job again opens no second ticket. When the investor submits their documents, the ticket is resolved
   on its own.

### S12.8 Daily reconciliation (Amit)

1. The next morning, **Reconciliation** shows that day's result. Anything that needs attention appears there with its
   action links, and is written to the server log as a warning.

### S12.9 Emails arrive (everyone)

1. Locally, open Mailpit (http://localhost:8025) while running S1 to S7. Check that each of these arrives once, to
   the right person: invitation, email code, password reset, temporary staff password, KYC decision, payment
   confirmed (it carries the agreement to accept), withdrawal status changes and ticket replies. Announcements are
   shown in the app only and are not emailed.
2. Stop Kafka briefly while placing an order, then start it again. The emails for that order still arrive, once each.

---

## 18. Sessions

1. Leave a signed-in tab idle until the session runs out. The next click opens the "session expired" page, then
   sign-in, and after signing in you return to the page you were on.
2. **Sign out** ends the session. Reloading a signed-in page afterwards goes to sign-in.
3. Sign in on two browsers, and sign out everywhere from one (section 13). The other is signed out on its next click.

---

## 19. Coverage: page → scenario

| Page | Scenarios |
|---|---|
| Dashboard (staff) | every scenario, menu per role in S0.1 |
| Invite Investor | S1.2 |
| Investor Management (incl. payout method, staff password) | S0.1, S1.2, S5.1b, S9.1, section 13 |
| Investment Products | S1.1, S1.1b |
| Orders & Agreements | S3.1 to S3.7, S4.3b |
| Payments, Unmatched Receipts | S3.1b, S3.1c, S3.2, S3.3, S3.5, S3.6 |
| Investor Payouts | S4.3, S4.3b |
| Withdrawals (including Processing, the former Finance Tasks), Withdrawal files | S5.1, S5.1b, S5.1c, S5.2 |
| Financial Ledger | S6.1 |
| Reconciliation | S6.2 |
| KYC & Bank Verification | S2.1, S2.2 |
| CRM & Leads | S1.4 |
| Support Tickets, Knowledge Base, Support Settings | S7.1, S7.2 |
| Announcements | S7.3 |
| Referral Management, Referral Commissions | S1.3, S4.2 |
| Reports | S8.1 |
| Staff Management (list, new, employee page), Departments (list, department page), Roles, Permissions | S0.1 |
| Approvals | S3.6, S6.1 |
| Demo Accounts | section 12 |
| Platform config (all tabs, Terms, Agreement) | S0.2, S5.2 |
| Security Dashboard, Audit Logs | S9.1, S9.2 |
| Investor pages (dashboard, invest, portfolio, earnings, orders, profile, verification, support) | S1.3, S2.1, S3.1, S4.1, S4.4, S5.1, S7.1 |
| Investor: onboarding, email, notifications, settings, referrals, statements, help articles, downloads | S10.1 to S10.5 |
| Staff dashboard, new ticket for a customer, escalations, ledger account, withdrawal files, document downloads | S11.1 to S11.6 |
| Public: landing, `/plans`, `/terms`, `/credits`, enquiry form, open plans API, address pickers | S12.1 to S12.4 |
| Background jobs and emails | S12.5 to S12.9 (and S3.4, S4.1) |
| Sessions: expiry, sign out, sign out everywhere | section 18 |

---

## 20. Gaps to know before testing

- **Demo accounts** are the super admin's alone, on purpose.
- **Access added in migration V28:** support settings, knowledge base and support analytics (Support manager),
  knowledge base (Senior support), support analytics (BI manager), announcements (Support manager, Platform admin)
  and disabling accounts (Platform admin). Employees who already hold these roles get the new pages at their next
  sign-in.
- **Publishing, closing and cancelling a plan** need `INVESTMENT_APPROVE` (Kavita). The product team can create
  and edit drafts but not publish them.
- **Reserved permissions** (shown as "Reserved" on Permissions) have no feature behind them yet. Granting them
  changes nothing, so they need no scenario.
- **Retired actions.** The audit log filter still lists these for old entries, but no feature records them any
  more, so they need no scenario: plan photos added or removed, rent rate tiers, minimum order, investor classified,
  agreement review assigned, returned or completed, product lease activated, product matured, rental recorded,
  distributed or rejected, payout day changed and withdrawal day changed.
- **Two-person rules:** the person who requests a ledger adjustment or refund can never decide it. Withdrawals above
  the threshold need two different approvers. Each test needs at least two finance people signed in.
