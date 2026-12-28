# SeaLease Android app

The investors' app (native: Kotlin, Jetpack Compose). Staff work on the website only: the app refuses a staff account as
it would a wrong password, as the website's investor sign-in does.

- **Home**: total invested, returns received, annual return, monthly and total rent, referral earnings, the next payout, a chart of returns, the investments; orders to pay, agreements to accept and account setup when they need attention.
- **Portfolio**: investments, term progress, accept and download agreements, ask to exit an investment early and accept or decline the settlement offered.
- **Explore**: open plans (closed ones are not listed), live quote, place an order.
- **More**: Withdrawals (wallets, request with a quote and password, cancel, answer a reviewer, receipt, payout choice); Earnings (wallet, returns by investment); Orders (pay, cancel, invoice); Statements (any period; view the PDF, save the CSV); Referrals (share link, levels, a chart of the last six months' commission, monthly commission); Account; Help & support (articles, requests with photos, replies, reopen, close, rating).
- **Top bar**: Alerts (with the unread count) and Account (email confirmation, personal details, identity verification with Aadhaar and PAN as a photo or PDF, and a signature photo, bank accounts, notifications, password, privacy rights).

Identity and bank documents may be a PDF. Document photos (KYC, bank proof) are taken or chosen
in the app and saved as JPEGs under the backend's 2 MB limit, which also drops their metadata.

## Paying for an order

As on the website: online investors pay through Razorpay's checkout (the `com.razorpay:checkout` SDK; its
`standard-core` is pinned in `gradle/libs.versions.toml` because the SDK asks for `latest.integration`), by bank transfer
to an account made for the order, or from their available balance with their password; network investors pay by bank
(and tell us the UTR or cheque number) or in cash at the office (and give the receipt number) or at
the investor's branch (which records the cash and its receipt itself). The SDK reports to
`MainActivity`, which hands the result to `payments/GatewayCheckout`; the order screen sends it to
`POST /payments/{id}/checkout`, where the backend checks the signature with Razorpay. Placing an order and starting a
payment send an `Idempotency-Key`, so a double tap or a retry does one thing. Invoices and agreements open as PDFs drawn
in the app (`PdfRenderer`) and can be saved where the investor chooses.

## Alerts

On screen, the app asks for the unread count every 15 seconds. Closed, there is no push service (by choice: no Firebase):
WorkManager runs `alerts/AlertsWorker` about every 15 minutes, Android's shortest interval, and it posts a phone
notification with the phone's notification sound for each new alert. Android delays the checks when it saves battery
unless the investor allows the app in the background (asked for on the Alerts screen), and stops them when the app is
force-stopped. Signing in anywhere else signs the phone out, and with it stops the checks.

## How it talks to the backend

Directly to the Spring Boot API (`/api/v1`), with the same tokens as the web app's server: `POST /auth/login`,
`/auth/refresh` (rotating refresh token, renewed one at a time — see `data/ApiClient.kt`),
`/auth/logout`. Tokens are kept encrypted with an Android Keystore key (`data/TokenStore.kt`); backups are off.
Screens are not captured in screenshots or the recent-apps preview (`FLAG_SECURE`).

**The live server does not expose the API yet**: Caddy (`infra/lightsail/Caddyfile`) only routes the website. Before a
release build can work, the API needs a public HTTPS address, e.g. `api.sealease.in → backend:8080` in Caddy plus a DNS
record. The release address is `sealeaseApiUrlRelease` in `gradle.properties`.

## Build and run

Needs JDK 17+ and the Android SDK (platform 37.2, build tools 37) — Android Studio installs both, or:

```bash
sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew testDebugUnitTest     # API client tests (token renewal, errors)
./gradlew assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
```

A debug build talks to the backend on your computer at `http://localhost:8080/`. Forward that port to the emulator or a
USB phone first: `adb reverse tcp:8080 tcp:8080`. (`10.0.2.2` does not work: Android 17 blocks apps from local-network
addresses unless they hold a permission, and connections just time out.) Release builds allow HTTPS only.

On the emulator, connections from apps over its virtual Wi-Fi can also time out; `adb shell svc wifi disable` makes it
use its mobile connection.

## Signing up and email links

Signed out, the app has the website's account screens: create an account (with a referral code), confirm the email
address with its 6-digit code, forgotten password, and opening an account from a SeaLease invitation (paste the link
from the email). A temporary password from SeaLease is replaced in the app before anything else.

Links in SeaLease emails (`/invitation`, `/verify-email`, `/reset-password`, `/register`) open in the app once
`https://www.sealease.in/.well-known/assetlinks.json` lists the app's signing certificate; until then Android opens
them in the browser, unless the user turns on Settings › Apps › SeaLease › Open by default › Add link.
