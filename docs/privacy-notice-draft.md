<!--
DRAFT for a lawyer to review. Not published, and not legal advice.

How to publish it: fill in every "[TO CONFIRM ...]" (the app refuses wording that still has one), get it approved, then
paste everything below this comment into Platform config > Privacy, in the admin console. Publishing it at once:
  - shows the notice at /privacy, linked from the footer, sign-up, the enquiry form and identity verification;
  - makes new accounts and enquiries agree to it, and asks every existing investor to agree when they next sign in.

Format: a blank line separates paragraphs; "# " starts a heading.

Questions for the lawyer:
  1. Is consent the right basis for everything here? KYC, tax and payment records may rest on a legal duty instead (DPDP
     Act, section 7), and then withdrawing consent does not stop that use.
  2. How long must KYC, agreement, payment and tax records be kept (PMLA, Companies Act, Income-tax Act)? Is SeaLease a
     reporting entity under PMLA?
  3. May SeaLease collect and store Aadhaar numbers and card images from investors, or should it take masked Aadhaar or
     another document? (The app stores the full number and the card image, encrypted.)
  4. The Act gives people the choice of reading the notice in English or any Eighth Schedule language. Which translations
     are needed, and by when?
  5. Emails go through SendGrid, a company in the United States. Is the wording on transfers enough?
  6. Referrers see the first name and last initial of each person in their referral network, and people see their
     referrer's the same way. Is telling them here enough?
  7. Does the agreement investors sign need a matching privacy clause?
  8. Please confirm four retention periods: enquiries without an account; support conversations; the profile of a closed
     account; and its identity, bank, agreement and payment records. The app accepts none under a year, following our
     reading of rule 8(3) of the DPDP Rules, 2025. Is that reading right, and does it fit a person asking for deletion?
     The periods entered in the app (backend application.yaml, app.privacy.retention) must match this notice.
  9. When a closed account's data is deleted, its orders, payments, withdrawals and ledger entries stay without the name,
     contact or bank details. The audit log keeps what was done and when, but not the email or network address. Is that
     enough to count as erasure?
 10. Payment files sent to the bank list several investors each, and are not deleted yet. How long must they be kept?
 11. Is the breach notice's content right under rule 7, and who tells the Data Protection Board?
-->

# Who we are

SeaLease is run by Leasefleet Solutions Pvt. Ltd., Akhade, Humgaon, Satara 415514, Maharashtra, India ("SeaLease", "we"). We decide why and how your personal data is used. This notice covers the SeaLease website, your SeaLease account and your dealings with our team.

It explains what we collect, why, who we share it with, how long we keep it, and what you can ask us to do. It is separate from our Terms and Conditions.

# What we collect, and why

When you send us an enquiry: your name, email address, phone number, country, what you are interested in and your message. We use these to answer you and to follow up on your enquiry.

When you open an account: your name, email address, mobile number, password (stored only in a scrambled form we cannot read) and, if you were referred, the referral code. We use these to create your account, sign you in, confirm your email address and contact you about your account.

When you complete your profile: your date of birth, nationality, address and, if you give it, your tax residency and tax number. We use these to check that you are 18 or older, to prepare your agreements and invoices, and for tax records.

When you verify your identity (KYC): your Aadhaar number and card, your PAN and card, and an image of your signature. We use these to confirm who you are, to prevent fraud, to make sure each person has one account, and to put your signature on your agreements.

When you add a bank account: the account holder's name, account number, IFSC, bank name and a proof of the account such as a passbook page or cancelled cheque. We use these to check that the account is yours and to pay you.

When you invest or withdraw: your orders, payments, agreements, returns, withdrawals and invoices. We use these to run your investments, pay you, issue documents and keep our accounts. If you pay online, your card, UPI or net-banking details go to our payment provider; we do not receive your full card details.

When you contact support: your messages and any files you attach. We use these to help you.

When you use the website: your IP address, the type of browser and device you use, the times you sign in or fail to, and a record of important actions on your account. We use these to keep accounts secure, investigate misuse and meet our legal duties.

# Cookies

We use only the cookies needed to keep you signed in and secure. We do not use advertising or analytics cookies. When you pay online, our payment provider may set its own cookies in the payment window.

# Who we share it with

Amazon Web Services stores our database and your documents, in its Mumbai region in India.

Razorpay processes online payments. It receives your name, email address and the payment details you enter.

SendGrid (Twilio), in the United States, delivers our emails. It receives your name, your email address and the content of the email.

Banks receive your name, account details and the amount when we pay you.

People in your referral network: if you joined with a referral code, those who can earn commission on your investment see your first name, the first letter of your last name, when you joined and the commission they earned. You see your referrer's name in the same short form. No one in the network sees contact details, documents or bank accounts.

Authorities: we share data with a court, regulator, tax authority or the police when the law requires it.

We do not sell your personal data. Our own staff see only what their role needs, and we record when they open your account page or your identity documents.

# How long we keep it

Enquiries that do not lead to an account: [TO CONFIRM: period, for example 12 months after the last contact].

Your account and profile: for as long as your account is open, and then [TO CONFIRM: period].

Identity documents, bank details, agreements, payments and tax records: [TO CONFIRM: period required by law, for example 5 or 8 years] after your last investment ends or your account closes, whichever is later.

Support conversations: [TO CONFIRM: period].

Sign-in records: one year. Our servers' technical logs: about 13 months. Records of important actions on your account: [TO CONFIRM: period].

Nightly copies of the database are deleted after 14 days, so something deleted from our systems may stay in a copy for up to that long.

# How we protect it

Aadhaar and PAN numbers, bank account details, tax numbers and uploaded documents are encrypted. Staff sign in with a second step and can open only what their role allows. If a breach affects your personal data, we will tell you and the Data Protection Board of India as the law requires.

# Your rights

You can ask us to:

• tell you what personal data we hold about you, what we do with it and who we have shared it with;
• correct, complete or update it;
• delete it, unless we have to keep it by law;
• name someone to use these rights for you if you die or become unable to;
• look into a complaint about how we handled your data.

# Withdrawing your consent

You can withdraw your consent at any time, as easily as you gave it. We will then stop using your data for what you had agreed to, and delete it unless the law makes us keep it. We cannot run an account or an investment without some of this data, so withdrawing consent may mean closing your account. It does not affect what we did before you withdrew it, or your existing agreements and the payments due under them.

# How to reach us

If you have an account, open Settings, then Privacy: you can download your data, ask for a correction or deletion, name someone to act for you, withdraw your consent and send a complaint there. Anyone can write to [TO CONFIRM: privacy email address].

Grievance officer: [TO CONFIRM: name or title], Leasefleet Solutions Pvt. Ltd., Akhade, Humgaon, Satara 415514, Maharashtra, India.

We may ask you to confirm who you are. We will answer within 90 days at most.

If you are not satisfied with our answer, you can complain to the Data Protection Board of India at [TO CONFIRM: the Board's website for complaints].

# Age

SeaLease is only for people aged 18 or older. We do not knowingly collect children's data.

# Changes to this notice

When we change this notice we publish a new version here and ask you to read and agree to it. You can ask us for this notice in [TO CONFIRM: the languages offered].
