# SeaLease manual test guide (website)

Do the parts **in order**: each one leaves data the next one needs. Tick a box when the result matches **Expect**.
If it does not match, write the step number, what you saw, and take a screenshot (see [Problems found](#problems-found)).

All people, account numbers and ID numbers here are made up. Use this guide only on your own computer, never on the live site.
The Android app is not covered.

| Part | What it covers | Part | What it covers |
|---|---|---|---|
| [0](#part-0-get-ready) | Get ready | [9](#part-9-online-investor-withdraws) | Online investor withdraws |
| [1](#part-1-set-up-the-platform) | Set up the platform | [10](#part-10-ledger-adjustments-and-approvals) | Adjustments and approvals |
| [2](#part-2-create-the-staff) | Create the staff | [11](#part-11-payout-runs) | Payout runs |
| [3](#part-3-create-the-investors) | Create the investors | [12](#part-12-cash-refund) | Cash refund |
| [4](#part-4-kyc-and-bank-verification) | KYC and bank checks | [13](#part-13-close-the-branch-day) | Close the branch day |
| [5](#part-5-branch-opening-cash) | Branch opening cash | [14](#part-14-support-early-exit-and-leads) | Support, early exit, leads |
| [6](#part-6-orders-and-payments) | Orders and payments | [15](#part-15-reports-and-checks) | Reports and checks |
| [7](#part-7-agreements-returns-and-referrals) | Agreements, returns, referrals | [16](#part-16-sign-in-security-and-access) | Security and access |
| [8](#part-8-branch-cash-movements) | Branch cash movements | [17](#part-17-phone-size) | Phone size |

---

## Part 0: Get ready

### Start the app on an empty test database

This keeps your normal local data untouched. Stop your usual backend and website first. Run from the project folder:

```bash
docker compose up -d
docker compose exec postgres sh -c 'createdb -U "$POSTGRES_USER" sealease_manual'
```

Terminal 1, the backend. The port must match `DB_PORT` in your `.env` (5433 on this computer):

```bash
cd backend
DB_URL=jdbc:postgresql://localhost:5433/sealease_manual ./mvnw spring-boot:run
```

Terminal 2, the website:

```bash
cd frontend
npm run dev
```

`BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` must be set in `.env`: they create the first Super Admin.

| What | Address |
|---|---|
| Investor sign-in | http://localhost:3000/login |
| Staff sign-in | http://localhost:3000/platform/login |
| All emails the app sends | http://localhost:8025 |

- [ ] **0.1** Open all three addresses. **Expect:** each one opens.

### Things to have ready

- An authenticator app (Google Authenticator or similar). Every staff account needs its own entry, so name them clearly.
- Any five small pictures (PNG or JPG) to use as Aadhaar front, Aadhaar back, PAN card, signature and cancelled cheque.
- A separate browser window for each person. Use private windows or browser profiles: one window holds only one sign-in.

### Good to know

- **"Confirm"** in a step means: a small window asks "Please confirm", and you press its right-hand button.
- An order must have a payment method chosen within 30 minutes, or it expires.
- An investment's term starts as soon as the agreement is accepted. The first returns come when the current credit interval ends.
- Investor IDs look like `SL03504`. Yours will differ. Write them in the table in Part 3.

---

## Part 1: Set up the platform

Sign in as the **Super Admin** at the staff address.

- [ ] **1.1** Enter the email and password, scan the QR code, and enter the 6-digit code. **Expect:** recovery codes are shown once, then the console home opens.
- [ ] **1.2** **Branches** → add `Satara Branch`, code `BR001`, address `12 Powai Naka, Satara 415001`. **Expect:** "Satara Branch added."
- [ ] **1.3** Add `Pune Branch`, code `BR002`, address `8 FC Road, Pune 411004`. **Expect:** it is added.
- [ ] **1.4** Add another branch with code `BR001`. **Expect:** refused, "There is already a branch with this code".
- [ ] **1.5** **Company Bank Accounts** → add IFSC `HDFC0000001`, account number `50100123456789`, name `Leasefleet Solutions`. **Expect:** "Account added. Investors can now pay into it."
- [ ] **1.6** **Referral Configuration** → levels 1 to 4: `5`, `3`, `2`, `1`; Online scheme, once: `2`; reason `Launch rates` → **Schedule rates** → confirm. **Expect:** "New rates are in force."
- [ ] **1.7** **Withdrawal Configuration** → minimum `10`, flat charge `0`, charge `1`%, tax `5`%, second approver above `5000`, processing days `2` → **Save settings** → confirm. **Expect:** "Withdrawal settings saved."
- [ ] **1.8** **Return Configuration** → choose **Every 5 minutes** and save. **Expect:** the page says returns are credited every 5 minutes.
- [ ] **1.9** **Investment Products** → new plan: offered to **Online investors**, name `Harbour 3`, any summary, tenure `3`, annual return `12`, minimum units `2` → **Create draft** → **Publish plan** → confirm. **Expect:** the plan is published and its terms can no longer be edited.
- [ ] **1.10** Create and publish a second plan: **Network investors**, `Fleet Network 2`, tenure `2`, annual return `15`, minimum units `2`. **Expect:** published.
- [ ] **1.11** Try to create a plan with annual return `-5`. **Expect:** refused, with a message under the field.

---

## Part 2: Create the staff

As the Super Admin, open **Staff Management** and add each person. For branch jobs, press **Branch** first and tick the branch.

| Name | Email | Job | Branch |
|---|---|---|---|
| Priya | `ops@staff.example` | Operations Manager | – |
| Farhan | `comp@staff.example` | Compliance Executive | – |
| Pooja | `pay@staff.example` | Payment Executive | – |
| Leela | `wd@staff.example` | Withdrawal Executive | – |
| Manish | `fe@staff.example` | Finance Executive | – |
| Rajesh | `acc@staff.example` | Accounts Executive | – |
| Amit | `fm@staff.example` | Finance Manager | – |
| Sunita | `fm2@staff.example` | Finance Manager | – |
| Tanvi | `sup@staff.example` | Support Executive | – |
| Ritu | `aud@staff.example` | Auditor | – |
| Sachin | `bm@staff.example` | Branch Manager | Satara |
| Kiran | `bfe@staff.example` | Branch Finance Executive | Satara |
| Nita | `rm@staff.example` | Branch Relationship Manager | Satara |
| Vijay | `bm2@staff.example` | Branch Manager | Pune |

- [ ] **2.1** Choose a Branch Manager job without ticking a branch, then create. **Expect:** refused, "Choose at least one branch".
- [ ] **2.2** Create all 14 people. **Expect:** each time, "Employee account created and sign-in details emailed." A temporary password is shown, and is also in the email inbox.
- [ ] **2.3** Sign in as each person: temporary password, scan the QR code, save the recovery codes, set a new password. **Expect:** the console home opens.
- [ ] **2.4** Compare menus. **Expect:** Pooja sees Payments but not Withdrawals. Leela sees Withdrawals but not Payments. Kiran sees Cash Desk. Farhan sees KYC & Bank Verification. Only the Super Admin sees everything.

---

## Part 3: Create the investors

| Name | Type | Email | Branch | Aadhaar | PAN | My notes: investor ID |
|---|---|---|---|---|---|---|
| Zoya | Online | `zoya@investor.example` | – | `234567890111` | `ABCPE1231F` | |
| Kabir | Online, invited by Zoya | `kabir@investor.example` | – | `234567890124` | `ABCPE1232F` | |
| Suresh | Network | `suresh@investor.example` | Satara | `234567890130` | `ABCPE1233F` | |
| Asha | Network, under Suresh | `asha@investor.example` | Satara | `234567890148` | `ABCPE1234F` | |
| Ravi | Network, by invitation | `ravi@investor.example` | Head Office | `234567890153` | `ABCPE1235F` | |

### Online sign-up

- [ ] **3.1** Open http://localhost:3000/register and press **Create account** with everything empty. **Expect:** each missing field says what is needed.
- [ ] **3.2** Sign up Zoya, mobile `9876543210`. **Expect:** "Check your inbox".
- [ ] **3.3** Enter a wrong code, then the right one from the email inbox. **Expect:** the wrong one is refused, the right one takes you to sign-in.
- [ ] **3.4** Sign in as Zoya → **Referrals** → **Copy link**. **Expect:** a link ending in an 8-character code.
- [ ] **3.5** Open that link in another window and sign up Kabir, mobile `9876543211`; confirm the email. **Expect:** he can sign in.

### Network investors

- [ ] **3.6** As **Priya**: **Investor Management** → new investor → Suresh, mobile `9822012340`, **Satara Branch** → **Create investor account** → confirm. **Expect:** a temporary password is shown and emailed.
- [ ] **3.7** Sign in as Suresh and set a new password. Copy the referral code from **Referrals**.
- [ ] **3.8** As **Priya**, create Asha, mobile `9822012341`, **Satara Branch**, with Suresh's referral code. **Expect:** created. Sign in as Asha and set a new password.
- [ ] **3.9** As **Priya**: **Invite Investor** → Ravi. If you are asked whether people he brings join the network, tick it. → **Send invitation**. **Expect:** "The link works once, for 7 days."
- [ ] **3.10** Open the link from Ravi's email and finish the account, mobile `9822012342`. **Expect:** Ravi's dashboard opens. Opening the link again is refused.

### Complete each profile

Do this for all five investors.

- [ ] **3.11** **Profile** → date of birth `15/06/1990`, address `12 MG Road`, India, Maharashtra, Satara, `415001` → save. **Expect:** it moves on to identity verification.
- [ ] **3.12** For Zoya only, enter PAN `ABC`. **Expect:** "Enter your PAN, e.g. ABCDE1234F".
- [ ] **3.13** Enter the Aadhaar number with front and back pictures, then the PAN with its picture, then the signature. **Expect:** each part is accepted.
- [ ] **3.14** Bank account: IFSC `SBIN0000300`, account number `309876543211` for Zoya (end in 12, 13, 14, 15 for the others), proof **Cancelled cheque** with a picture → finish. **Expect:** "Your account setup is complete."
- [ ] **3.15** Before approval, open a plan as Zoya. **Expect:** she cannot invest yet.

---

## Part 4: KYC and bank verification

Sign in as **Farhan** (Compliance).

- [ ] **4.1** **KYC & Bank Verification**. **Expect:** 5 people waiting.
- [ ] **4.2** Open Kabir → **Assign to me** → open one document. **Expect:** the picture opens in a new tab.
- [ ] **4.3** Reject Kabir's **identity** with the reason `The PAN card picture is not readable`. **Expect:** it leaves the queue.
- [ ] **4.4** As Kabir, open **Notifications**. **Expect:** he sees the reason and a link to fix it. He uploads the documents again.
- [ ] **4.5** As Farhan, for everyone: **Assign to me** → **Approve identity** → confirm → **Verify** the bank account → confirm. **Expect:** the bank account can only be verified after the identity. All five end up approved.

---

## Part 5: Branch opening cash

- [ ] **5.1** As **Sachin** (Satara manager): **Branch Cash** → Satara → **Ask for cash**, `10000`, reason `Opening float` → **Send for approval**. **Expect:** refused, Head Office must set the cash limit first.
- [ ] **5.2** As **Amit** (Finance Manager), for **both** branches: most cash it may hold `50000`, most per investor in a day `20000`, tick **Takes its investors' cash** and **Pays its investors in cash** → **Save settings**. **Expect:** "Settings saved."
- [ ] **5.3** As Sachin, ask for `10000` again, then ask for `60000`. **Expect:** both say "Sent to Head Office for approval."
- [ ] **5.4** As Sachin, open **Cash Movements**. **Expect:** he can cancel his requests but not approve them.
- [ ] **5.5** As Amit, **Approve…** the 60,000. **Expect:** refused, over the branch's limit. Then **Reject…** it with a reason.
- [ ] **5.6** As Amit, approve the 10,000. **Expect:** it now waits to be sent.
- [ ] **5.7** As **Manish** (Finance Executive): **Mark as sent…**, choose the HDFC account, leave the cheque number empty. **Expect:** refused. Enter `CHQ-1001`. **Expect:** sent.
- [ ] **5.8** As Sachin: **Record count…** `10000` → confirm. **Expect:** Satara holds ₹10,000.00.

---

## Part 6: Orders and payments

### Place the orders

- [ ] **6.1** As **Kabir**, open Harbour 3 and enter `1` unit. **Expect:** "Buy at least 2 units of this plan".
- [ ] **6.2** As Kabir, order `2` units, then **Cancel order** → confirm. **Expect:** Cancelled, and it can no longer be paid.
- [ ] **6.3** As **Zoya**, order `4` units of Harbour 3. **Expect:** total ₹2,000.00, monthly ₹20.00.
- [ ] **6.4** As Zoya, choose **Bank transfer to SeaLease** and submit with no transaction ID. **Expect:** refused.
- [ ] **6.5** Enter `HDFCN001` → **I have paid — submit details**. **Expect:** she is told finance will verify the payment.
- [ ] **6.6** As **Kabir**, order `10` units (₹5,000.00), pay by bank transfer, ID `SBIN000777`.
- [ ] **6.7** As **Asha**, order `10` units of Fleet Network 2 → **Pay now** → ID `HDFCN002`.
- [ ] **6.8** As **Suresh**, order `10` units → **Pay in cash**. **Expect:** a reference starting `OF-` and the **Satara Branch** address.
- [ ] **6.9** As **Ravi**, order `4` units → **Pay in cash**. **Expect:** the **Head Office** address. Enter receipt number `OFF-2201` and submit.

### Take the cash at the branch

- [ ] **6.10** As **Kiran** (Satara): **Cash Desk**. **Expect:** Suresh is listed. Ravi is not.
- [ ] **6.11** **Receive cash…** `4500`. **Expect:** refused, "The amount due is exactly ₹5,000.00".
- [ ] **6.12** Enter `5000`. **Expect:** a receipt number `CR-…` that you can print. The cash book shows ₹15,000.00.

### Confirm the payments

Sign in as **Pooja** (Payments). Press **Review** on a payment before deciding it.

- [ ] **6.13** Zoya: bank reference `HDFCN001`, amount `1900`. **Expect:** refused, the amount due is ₹2,000.00.
- [ ] **6.14** Zoya: amount `2000`. **Expect:** the order is confirmed.
- [ ] **6.15** Asha: use Zoya's reference `HDFCN001`. **Expect:** refused, already recorded. Use `HDFCN002`, `5000`. **Expect:** confirmed.
- [ ] **6.16** Kabir: `SBIN000777`, `5000`. **Expect:** confirmed.
- [ ] **6.17** Tab **Cash expected** → Suresh `5000`, with the branch's receipt number already filled in; Ravi `2000`, receipt `OFF-2201`. **Expect:** both confirmed.

### Online payment (only with working Razorpay test keys)

- [ ] **6.18** As Kabir, place another order and choose **Pay online**. **Expect:** the Razorpay window opens, and a test payment confirms the order by itself. With wrong keys it says "The payment gateway refused: Authentication failed".

---

## Part 7: Agreements, returns and referrals

- [ ] **7.1** As each investor: **Portfolio** → open the agreement → press **Accept and start my term** without ticking the box. **Expect:** refused. Tick it and accept. **Expect:** an agreement number `AGR-…`.
- [ ] **7.2** As Kabir, open the order's invoice → **Download PDF**. **Expect:** the PDF has his name and ₹5,000.00.
- [ ] **7.3** As Zoya, open **Referrals**. **Expect:** ₹100.00 commission (2% of Kabir's ₹5,000), one person invited.
- [ ] **7.4** About 10 minutes after accepting, with returns credited every 5 minutes, open **Earnings** as Zoya. **Expect:** small returns have started to appear.
- [ ] **7.5** As Suresh, open **Referrals**. **Expect:** Asha is in his network. He starts earning commission on her returns or investment once her term runs.

---

## Part 8: Branch cash movements

- [ ] **8.1** As **Sachin**, in Satara's cash page: **Ask to pay an expense** `1200`, any category, reason `Office rent share`. **Expect:** sent for approval.
- [ ] **8.2** Ask for an expense of `99999`. **Expect:** refused, only the free cash can be used.
- [ ] **8.3** **Record a bank deposit** `3000` into HDFC, slip `SLIP-77`, note `Cash banked`. **Expect:** recorded, waiting for accounts.
- [ ] **8.4** Record another deposit with slip `SLIP-77`. **Expect:** refused, already recorded.
- [ ] **8.5** **Send cash to another branch** `2000`, to Pune. **Expect:** sent for approval.
- [ ] **8.6** As **Amit**, approve the expense and the transfer.
- [ ] **8.7** As Sachin, **Mark as paid…** the expense (bill `BILL-9`), and **Mark as sent…** the transfer.
- [ ] **8.8** As **Vijay** (Pune): **Record count…** `1900` with no note. **Expect:** refused, "It should be ₹2,000.00". Add the note `One 100 note missing`. **Expect:** recorded with a difference.
- [ ] **8.9** As Amit: **Settle difference…** → **Some or all of it arrived**, `2000`, note `Found in the bag`. **Expect:** settled.
- [ ] **8.10** As **Rajesh** (Accounts): **Confirm deposit…** `3000`. **Expect:** confirmed.
- [ ] **8.11** As Sachin, open Satara's cash page. **Expect:** it holds **₹8,800.00**.

---

## Part 9: Online investor withdraws

- [ ] **9.1** As **Zoya**: **Withdrawals** → referral wallet → amount `5`. **Expect:** refused, the minimum is ₹10.00.
- [ ] **9.2** Enter `100` and continue. **Expect:** charges ₹1.00, tax ₹5.00, you receive **₹94.00**.
- [ ] **9.3** Enter a wrong password and submit. **Expect:** refused. Use the right one. **Expect:** a number `WD-…`.
- [ ] **9.4** As **Leela**: **Withdrawals** → open it → **Review** → **Ask the investor**, `Is this your account?`. **Expect:** on hold.
- [ ] **9.5** As Zoya, open the withdrawal, write an answer → **Send answer**.
- [ ] **9.6** As Leela: **Review** if shown → **Forward for approval**. **Expect:** she cannot approve it herself.
- [ ] **9.7** As **Amit**: **Approve** → confirm. **Expect:** "1 of 1 approval given".
- [ ] **9.8** As **Manish**: **Withdrawals** → **Ready to pay** → tick it → **Check and total** → **Initiate payment** → confirm. **Expect:** it moves to **Processing**.
- [ ] **9.9** In **Processing**: **Assign to me** → **Paid** with no reference. **Expect:** refused. Enter `UTR-PAY-1`. **Expect:** paid.
- [ ] **9.10** As Zoya, open the withdrawal. **Expect:** Paid, with **Receipt (PDF)**. **Statements** lists it too, as PDF and CSV.

---

## Part 10: Ledger adjustments and approvals

- [ ] **10.1** As **Rajesh**: **Financial Ledger** → Post adjustment → investor `SL99999`, amount `10`, any reason. **Expect:** "No investor has this ID or email".
- [ ] **10.2** Post these three, each as a **Credit**, reason `Correction`:

  | Investor | Balance | Amount |
  |---|---|---|
  | Suresh's `SL…` ID | Returns (cash) | `800.75` |
  | `asha@investor.example` | Returns (bank) | `700` |
  | Kabir's `SL…` ID | Returns (bank) | `6000` |

  **Expect:** each says "Sent for approval: a second person must approve this adjustment", and nothing is added yet.
- [ ] **10.3** As Rajesh, look for **Approvals** in the menu. **Expect:** it is not there.
- [ ] **10.4** As **Amit**: **Approvals**. **Expect:** each one reads like "Add ₹800.75 to Suresh Patel's (SL…) returns wallet" and says who asked.
- [ ] **10.5** Press **Reject** with no reason. **Expect:** refused. Then **Approve and run** all three. **Expect:** the money is in each wallet.

### Large withdrawal needs two approvers

- [ ] **10.6** As **Kabir**, withdraw `5500` from the returns wallet. As **Leela**, review it and forward it for approval.
- [ ] **10.7** As **Amit**, approve it. **Expect:** 1 of 2 approvals given, and it is not ready to pay.
- [ ] **10.8** As Amit, try to approve again. **Expect:** not possible.
- [ ] **10.9** As **Sunita**, approve it. **Expect:** it is now in **Ready to pay**. Leave it there.

---

## Part 11: Payout runs

Network investors are paid by runs. They do not send requests.

- [ ] **11.1** As **Suresh**: **Withdrawals** → **In cash at the office** → **Save my choice**. **Expect:** saved.
- [ ] **11.2** As **Manish**: **Withdrawal Configuration** → **Generate returns payout** → confirm. **Expect:** a number `WR-…`: 1 investor by bank, 1 in cash, "paid once someone else approves it". If returns have been credited, Ravi may be included too, once he has at least ₹10.
- [ ] **11.3** As Manish: **Withdrawals** → **Payout runs** → open it. **Expect:** Waiting for approval; "You made this run, so someone else must approve it"; no approve button.
- [ ] **11.4** Check the amounts. **Expect:** Suresh gets whole rupees, **₹800.00**; the 75 paise stay in his wallet. Asha gets ₹700.00 or slightly more if returns have been credited.
- [ ] **11.5** As Manish: **Withdrawals** → **Processing**. **Expect:** this run's payments are not there yet.
- [ ] **11.6** As **Amit**, open the console home. **Expect:** a task "Payout runs to approve". **Approvals** also mentions the waiting run.
- [ ] **11.7** Open the run → **Reject run** with no reason. **Expect:** "Say why this is rejected".
- [ ] **11.8** Reject it with `Wrong month`. **Expect:** Rejected. As Suresh and Asha, check the money is back in their wallets and the reason is shown on the withdrawal.
- [ ] **11.9** As Manish, generate the returns payout again. As Amit, open one withdrawal of the run. **Expect:** it cannot be approved alone, only with the run.
- [ ] **11.10** As Amit: **Approve run** → confirm. **Expect:** "Finance can pay it."
- [ ] **11.11** As Amit, look at **Withdrawals → Processing**. **Expect:** he cannot record these as paid.
- [ ] **11.12** As Manish, Asha's row: **Assign to me** → **Failed**, reason `Account closed at bank`. **Expect:** it moves to **Needs attention**.
- [ ] **11.13** Open it there → return the money to the investor's balance → **Resolve**. **Expect:** Asha's wallet has the money again.
- [ ] **11.14** As **Kiran**: **Cash Desk** → Suresh → **Pay cash…** without choosing an ID. **Expect:** refused, "Choose what the investor showed". Choose one. **Expect:** paid, with a receipt to print.
- [ ] **11.15** As Manish, **Generate referral payout**. **Expect:** either a new run waiting for approval, or "No referral commission to withdraw this time."

---

## Part 12: Cash refund

- [ ] **12.1** As **Suresh**, order `4` more units of Fleet Network 2 (₹2,000.00) → **Pay in cash**.
- [ ] **12.2** As **Kiran**, receive `2000`.
- [ ] **12.3** As **Pooja**: **Payments** → **Cash expected** → **Review** → **Reject payment**, reason `Investor asked to cancel`. **Expect:** rejected, and the branch still holds the cash.
- [ ] **12.4** As Kiran, open **Cash Desk**. **Expect:** it is listed, waiting for Head Office to approve the refund.
- [ ] **12.5** As **Rajesh**: **Orders & Agreements** → open that order → **Ask to refund** with a reason. **Expect:** "Sent for approval: a second person must approve this refund."
- [ ] **12.6** As **Amit**: **Approvals**. **Expect:** it names Suresh, the amount and Rajesh. **Approve and run**.
- [ ] **12.7** As Kiran: **Hand back cash…**, choose the ID shown. **Expect:** handed back, with a receipt `RF-…`.
  As Suresh, open the order. **Expect:** Cancelled, "Payment refunded".

---

## Part 13: Close the branch day

Do this on the same day as Parts 5 to 12.

- [ ] **13.1** As **Sachin**: **Daily Closing** → **Close the day**. **Expect:** a list of the day's cash, and expected cash of **₹8,000.00**.
- [ ] **13.2** Enter `15` × ₹500 notes. **Expect:** Counted ₹7,500.00, Difference ₹500.00 short.
- [ ] **13.3** Press **Close the day** with no reason. **Expect:** refused. Add `One 500 note not found` → close → confirm. **Expect:** closed.
- [ ] **13.4** As Sachin, record a bank deposit of `100`. **Expect:** refused, the day is closed.
- [ ] **13.5** As **Rajesh**, open **Daily Closing**. **Expect:** he cannot accept a closing that has a difference.
  Open Satara's cash page. **Expect:** it holds ₹8,000.00, and **Free to use** is ₹500.00 less than holds, minus what is reserved or owed.
- [ ] **13.6** As **Amit**: **Settle difference…** with a note. **Expect:** settled.
- [ ] **13.7** As **Vijay**, close Pune with `4` × ₹500. **Expect:** no difference. As Rajesh, **Accept** it.
- [ ] **13.8** As Amit: **Branches by Day**. **Expect:** both branches show the day as closed.

### Move waiting cash (do this before closing a day, or on the next day)

- [ ] **13.9** As **Suresh**, order `2` units → **Pay in cash**. As an administrator, move Suresh to **Pune**. **Expect:** the order is still on **Satara's** Cash Desk, not on Pune's.
- [ ] **13.10** As **Amit**, open Satara's cash page and untick **Takes its investors' cash** → **Save settings**. **Expect:** a warning that 1 waits here. As Kiran, **Cash Desk** says Head Office must move it.
- [ ] **13.11** As Amit: Satara's **Cash Desk** → **Move to another branch…** → Pune, with no reason. **Expect:** refused. Add a reason. **Expect:** moved, and Pune's desk lists it.
  As Suresh, open a cash withdrawal under **Withdrawals**. **Expect:** it names the branch and address where that one is collected. While the branch is short of cash it says the branch is still arranging it.
- [ ] **13.12** As Amit, tick **Takes its investors' cash** for Satara again.

### Old roles

- [ ] **13.13** As the Super Admin: **Staff Management**. If anyone still has an old role, a notice links to **Old roles**. **Expect:** each person, their old role and a suggested new one.

---

## Part 14: Support, early exit and leads

### Support ticket

- [ ] **14.1** As **Kabir**: **Support** → new request → category **A payment**, a subject, a message and a picture → **Send to support**. **Expect:** a ticket number `SUP-…`.
- [ ] **14.2** As **Tanvi**, open it. Send an **internal note**, then a normal reply. **Expect:** as Kabir, only the reply is visible, never the note.
- [ ] **14.3** As Tanvi, set it to **Resolved**. As Kabir, give 5 stars → **Send rating**, then **Reopen request**. **Expect:** both work.

### Early exit

- [ ] **14.4** As **Zoya**: **Portfolio** → early exit on Harbour 3 → give a reason → **Request early exit**. **Expect:** a support ticket is opened.
- [ ] **14.5** As Tanvi, open that ticket → **Hand to finance**.
- [ ] **14.6** As **Amit**: **Support Tickets** → open it (**Assign to me** if asked) → settlement `1800.50` → **Send offer**. **Expect:** refused, whole rupees only. Enter `1800`. **Expect:** the offer is sent.
- [ ] **14.7** As Zoya, open the early exit page, enter the password → **Accept ₹1,800.00** → confirm. **Expect:** the investment ends, and a new withdrawal of ₹1,800.00 is made with no charges or tax.

### Leads and announcements

- [ ] **14.8** Signed out, fill in the enquiry form on the home page. **Expect:** a thank-you message.
- [ ] **14.9** As **Priya**: **CRM & Leads** → open the enquiry → assign it to Nita. **Expect:** "Lead assigned."
- [ ] **14.10** As **Nita**, open the lead → **Log activity** → change the stage. Set it to **Lost** with no reason. **Expect:** "Say why the lead was lost".
- [ ] **14.11** As Priya: **Announcements** → all investors → **Send** → confirm. **Expect:** it says how many accounts it went to, and Zoya sees it in **Notifications**.

---

## Part 15: Reports and checks

- [ ] **15.1** As **Amit**, open several **Reports** and download one as CSV, Excel and PDF. **Expect:** all open and show the amounts you entered.
- [ ] **15.2** As **Sachin**, open **Reports**. **Expect:** only branch reports, only Satara's data, no download.
- [ ] **15.3** As **Rajesh**: **Reconciliation**. **Expect:** "Everything reconciles", and the trial balance says Balanced.
- [ ] **15.4** As **Ritu** (Auditor): **Audit Logs**. **Expect:** your payout run rejection and approval are listed with who did them. Ritu can look but not change anything.

---

## Part 16: Sign-in, security and access

- [ ] **16.1** On investor sign-in, enter a wrong password for **Ravi** 5 times. **Expect:** "Your account is temporarily locked".
- [ ] **16.2** Use **Forgot password** for Kabir, with the code from the email inbox. **Expect:** the old password stops working and the new one works.
- [ ] **16.3** As the **Super Admin**, open Asha in **Investor Management** → **Suspend** with a reason. **Expect:** Asha is signed out and cannot sign in. **Reactivate** with a reason. **Expect:** she can sign in again.
- [ ] **16.4** As **Zoya**, open `/platform` in the address bar. **Expect:** she does not get the staff console.
- [ ] **16.5** Copy the address of one of Suresh's orders and open it as Zoya. **Expect:** Page not found.
- [ ] **16.6** As **Vijay** (Pune), open the address of Satara's cash page. **Expect:** Page not found.
- [ ] **16.7** As **Nita**, open **Investor Management**. **Expect:** only Satara's investors (Suresh and Asha).
- [ ] **16.8** Open http://localhost:3000/no-such-page signed out, then as an investor. **Expect:** a page with the logo, "Page not found" and a button back.
- [ ] **16.9** As a staff member, open `/platform/nope`. **Expect:** the same kind of page.
- [ ] **16.10** Sign out, then press the browser's Back button. **Expect:** no private information can be opened.

---

## Part 17: Phone size

In Chrome press F12, then Ctrl+Shift+M, and choose a width of 360.

- [ ] **17.1** As Zoya, open the dashboard, Plans, Portfolio, Orders, Withdrawals, Profile and Support. **Expect:** nothing is cut off and no page scrolls sideways.
- [ ] **17.2** As Kiran, open **Cash Desk**. **Expect:** the buttons are easy to press.

---

## Known small things (not new problems)

- An Aadhaar number with a wrong last digit is accepted.
- A branch can send a cash request above its limit. It is refused only when Head Office tries to approve it (5.5).
- "Pay in cash" is still offered after an investor has submitted bank payment details.
- One approval covers a payout run of any size, even above the two-approver limit.
- Payout run numbers can skip: a run with nobody to pay still uses a number.

## Problems found

| Step | Signed in as | What I expected | What happened | Screenshot |
|---|---|---|---|---|
| | | | | |
| | | | | |
| | | | | |

## Finish and clean up

Stop the backend and the website with Ctrl+C. To delete the test database (this deletes only what you made in this test):

```bash
docker compose exec postgres sh -c 'dropdb -U "$POSTGRES_USER" sealease_manual'
```

Then start the backend the usual way to get your normal local data back.
