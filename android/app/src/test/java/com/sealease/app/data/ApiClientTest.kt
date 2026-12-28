package com.sealease.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

private const val ORDER = """{"id":"o-1","orderNumber":"ORD-1","status":"PENDING_PAYMENT","total":{"amount":"150000.00","currency":"INR"},
"expiresAt":"2026-12-15T10:00:00Z","createdAt":"2026-12-15T09:30:00Z","items":[]}"""

class ApiClientTest {

    private val server = MockWebServer()
    private val refreshes = AtomicInteger()
    private var ended = 0

    /** What /auth/refresh answers; the other paths accept only the current access token. */
    private var refreshAnswer: () -> MockResponse = {
        json(200, """{"accessToken":"access-2","refreshToken":"refresh-2"}""")
    }

    /** What /auth/login answers: by default as for a staff account, which needs a second step. */
    private var loginAnswer: () -> MockResponse = { json(202, """{"mfaRequired":true,"mfaToken":"m1","enrollmentRequired":true}""") }
    private var permissions = "INVESTOR_PORTAL"

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> {
                    refreshes.incrementAndGet()
                    Thread.sleep(100) // Long enough for concurrent requests to pile up behind it.
                    refreshAnswer()
                }
                "/api/v1/auth/login" -> loginAnswer()
                "/api/v1/auth/mfa/verify", "/api/v1/auth/mfa/reset/confirm" ->
                    if (request.body!!.utf8() == """{"mfaToken":"m1","code":"123456"}""") json(200, """{"accessToken":"access-1","refreshToken":"refresh-1","recoveryCodes":null}""")
                    else json(401, """{"status":401,"code":"MFA_CODE_INVALID","message":"That code is not right; try again"}""")
                "/api/v1/auth/mfa/reset/request" -> MockResponse.Builder().code(202).build()
                "/api/v1/auth/me" -> json(200, """{"id":"u-1","email":"a@example.test","permissions":["$permissions"]}""")
                "/api/v1/auth/logout" -> MockResponse.Builder().code(204).build()
                "/api/v1/notifications/unread-count" ->
                    if (request.headers["Authorization"] == "Bearer access-2") json(200, """{"unread":3,"extra":"ignored"}""")
                    else json(401, """{"status":401,"code":"UNAUTHORIZED","message":"Token expired"}""")
                "/api/v1/orders" -> json(201, ORDER)
                "/api/v1/orders/unreadable" -> json(200, ORDER.replace("\"2026-12-15T10:00:00Z\"", "null"))
                "/api/v1/auth/register" -> json(202, """{"emailVerificationRequired":true,"email":"new@example.com"}""")
                "/api/v1/public/privacy-notice" -> json(200, """{"notice":{"id":"n-1","version":3,"title":"Privacy notice","body":null,"createdAt":"2026-01-01T00:00:00Z"}}""")
                "/api/v1/support/tickets" -> json(201, """{"ticket":{"id":"t-1","reference":"SR-1","subject":"Help","category":"PAYMENT","status":"NEW","createdAt":"2026-12-15T10:00:00Z"},"messages":[],"events":[]}""")
                "/api/v1/support/tickets/t-1/feedback" -> MockResponse.Builder().code(204).build()
                "/api/v1/reports/statement" -> if (request.url.queryParameter("format") == "csv")
                    MockResponse.Builder().code(200).setHeader("Content-Type", "text/csv").body("Date,Reference\n").build()
                    else json(200, """{"title":"Statement","subtitle":"1 Dec – 15 Dec","filename":"s","sections":[{"name":"Withdrawals","headers":["Date","Reference","Paid to","Amount"],"rows":[{"c1":"1 Dec","c2":"WD-1","c3":"HDFC","c4":"₹500.00","emphasis":false}]}],"footnote":null}""")
                "/api/v1/referrals/me" -> json(200, """{"code":"ABC123","referredBy":null,"scheme":"NETWORK","oneTimePercent":0,"eligible":true,"ineligibleReason":null,"levels":[{"level":1,"ratePercent":1.5,"members":3}],"totalEarned":[{"amount":"120.00","currency":"INR"}],"ratesEffectiveFrom":"2026-01-01T00:00:00Z"}""")
                "/api/v1/users/me/kyc" -> if (request.method == "GET") MockResponse.Builder().code(204).build()
                    else json(201, """{"id":"k-1","userId":"u-1","status":"DRAFT","legalFirstName":"A","legalLastName":"B","documents":[{"id":"d-1","purpose":"KYC_AADHAAR_CARD"}]}""")
                "/api/v1/withdrawals" -> json(201, """{"id":"w-1","reference":"WD-1","amount":{"amount":"500.00","currency":"INR"},"status":"SUBMITTED","createdAt":"2026-12-15T09:30:00Z"}""")
                "/api/v1/reports/invoices/o-1" -> MockResponse.Builder().code(200).addHeader("Content-Type", "application/pdf").body("%PDF").build()
                else -> json(404, "{}")
            }
        }
        server.start()
    }

    @After
    fun stop() = server.close()

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private fun client(store: TokenStore) = ApiClient(server.url("/").toString(), store, onSessionEnded = { ended++ })

    @Test
    fun `an order is placed with its idempotency key and the terms accepted`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })

        val order = api.placeOrder("p-1", 10, "key-12345678")

        assertEquals("o-1", order.id)
        val request = server.takeRequest()
        assertEquals("key-12345678", request.headers["Idempotency-Key"])
        assertEquals("""{"productId":"p-1","units":10,"acceptTerms":true}""", request.body?.utf8())
    }

    @Test
    fun `an answer the app cannot read is a failed call, not a crash`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })
        try {
            api.order("unreadable")
            fail("An order without its expiry should not be read")
        } catch (e: ApiException) {
            assertEquals("The app couldn't read SeaLease's answer. Update the app, or try again later.", e.message)
        }
    }

    @Test
    fun `a PDF is fetched with its format as a query parameter`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })

        val (type, bytes) = api.invoicePdf("o-1")

        assertEquals("application/pdf", type)
        assertEquals("%PDF", bytes.decodeToString())
        assertEquals("format=pdf", server.takeRequest().url.encodedQuery)
    }

    @Test
    fun `no KYC yet (204) reads as null`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })
        assertNull(api.myKyc())
    }

    @Test
    fun `the Aadhaar card goes as a JSON part with its number and both sides`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })

        val result = api.uploadKyc(KycDocumentKind.AADHAAR, "234567890124", listOf(
            UploadImage("front.jpg", "image/jpeg", byteArrayOf(1, 2, 3)), UploadImage("back.png", "image/png", byteArrayOf(4, 5))))

        assertEquals("DRAFT", result.status)
        val request = server.takeRequest()
        assertTrue(request.headers["Content-Type"]!!.startsWith("multipart/form-data"))
        val body = request.body!!.utf8()
        assertTrue(body.contains("name=\"submission\""))
        assertTrue(body.contains("""{"aadhaarNumber":"234567890124"}"""))
        assertTrue(body.contains("name=\"aadhaarFront\"; filename=\"front.jpg\""))
        assertTrue(body.contains("name=\"aadhaarBack\"; filename=\"back.png\""))
        assertTrue(body.contains("Content-Type: image/jpeg"))
        assertTrue(body.indexOf("aadhaarFront") < body.indexOf("aadhaarBack"))
    }

    @Test
    fun `a withdrawal is requested once, with its key, sending only the amount`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })

        val w = api.requestWithdrawal(WithdrawalRequestBody("RENT_BANK", "500.00", "b-1", "secret"), "key-abcdefgh")

        assertEquals("WD-1", w.reference)
        val request = server.takeRequest()
        assertEquals("key-abcdefgh", request.headers["Idempotency-Key"])
        assertEquals("""{"balance":"RENT_BANK","amount":"500.00","bankAccountId":"b-1","password":"secret"}""", request.body?.utf8())
    }

    @Test
    fun `a statement is asked for by period, as JSON or as a file`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })

        val report = api.statement("2026-12-01", "2026-12-15")
        assertEquals("WD-1", report.sections.single().rows.single().c2)
        assertEquals("/api/v1/reports/statement?from=2026-12-01&to=2026-12-15", server.takeRequest().target)

        val (_, bytes) = api.statementFile("2026-12-01", "2026-12-15", "csv")
        assertEquals("Date,Reference\n", bytes.decodeToString())
        assertEquals("csv", server.takeRequest().url.queryParameter("format"))
    }

    @Test
    fun `referral rates arrive as numbers`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })
        val o = api.referralOverview()
        assertEquals(1.5, o.levels.single().ratePercent, 0.0)
        assertEquals(false, o.online)
    }

    @Test
    fun `a sign-up that must confirm its email gets no session`() = runBlocking {
        val store = MemoryTokenStore()
        val api = SeaLeaseApi(client(store))
        val answer = api.register(RegisterRequest("new@example.com", "Sea-Lease1", "Asha", "Rao", "9876543210", "IN", acceptTerms = true, privacyNoticeVersion = 3))
        assertTrue(answer.emailVerificationRequired)
        assertEquals("new@example.com", answer.email)
        assertNull(answer.accessToken)
        val request = server.takeRequest()
        assertNull(request.headers["Authorization"])
        val body = request.body!!.utf8()
        assertTrue(body.contains("\"acceptTerms\":true"))
        assertTrue(body.contains("\"privacyNoticeVersion\":3"))
        assertTrue(!body.contains("referralCode"))
    }

    @Test
    fun `public reads go without the session's token`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })
        assertEquals(3, api.privacyNotice()?.version)
        assertNull(server.takeRequest().headers["Authorization"])
    }

    @Test
    fun `a support request is a multipart form with its photos`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore(Tokens("access-2", "refresh-2"))).apply { restore() })
        val detail = api.openTicket("Help", "PAYMENT", null, "ORDER", "o-1", "My payment", listOf(UploadImage("attachment-1.jpg", "image/jpeg", byteArrayOf(9))))
        assertEquals("SR-1", detail.ticket.reference)
        val body = server.takeRequest().body!!.utf8()
        listOf("name=\"subject\"", "name=\"category\"", "name=\"relatedType\"", "name=\"relatedId\"", "name=\"message\"",
            "name=\"files\"; filename=\"attachment-1.jpg\"").forEach { assertTrue(it, body.contains(it)) }
        assertTrue(!body.contains("subcategoryId"))
        assertNull(api.ticketFeedback("t-1"))
    }

    @Test
    fun `an expired token is renewed once and the request retried`() = runBlocking {
        val store = MemoryTokenStore(Tokens("access-1", "refresh-1"))
        val api = SeaLeaseApi(client(store).apply { restore() })

        assertEquals(3, api.unreadCount().unread)
        assertEquals(1, refreshes.get())
        assertEquals(Tokens("access-2", "refresh-2"), store.load())
    }

    @Test
    fun `requests that expire together share one renewal`() = runBlocking {
        val store = MemoryTokenStore(Tokens("access-1", "refresh-1"))
        val api = SeaLeaseApi(client(store).apply { restore() })

        val counts = (1..5).map { async(kotlinx.coroutines.Dispatchers.IO) { api.unreadCount().unread } }.awaitAll()

        assertEquals(listOf(3, 3, 3, 3, 3), counts)
        // A second refresh would reuse refresh-1, which the backend treats as theft.
        assertEquals(1, refreshes.get())
    }

    @Test
    fun `a refused renewal signs out`() = runBlocking {
        refreshAnswer = { json(401, """{"status":401,"message":"Refresh token revoked"}""") }
        val store = MemoryTokenStore(Tokens("access-1", "refresh-1"))
        val client = client(store).apply { restore() }

        try {
            SeaLeaseApi(client).unreadCount()
            fail("expected the call to fail")
        } catch (e: ApiException) {
            assertEquals(401, e.status)
        }
        assertEquals(1, ended)
        assertFalse(client.signedIn)
        assertNull(store.load())
    }

    @Test
    fun `a server error during renewal keeps the session`() = runBlocking {
        refreshAnswer = { json(503, "{}") }
        val store = MemoryTokenStore(Tokens("access-1", "refresh-1"))
        val client = client(store).apply { restore() }

        assertTrue(runCatching { SeaLeaseApi(client).unreadCount() }.isFailure)

        assertEquals(0, ended)
        assertTrue(client.signedIn)
        assertEquals(Tokens("access-1", "refresh-1"), store.load())
    }

    @Test
    fun `a staff account is refused at sign-in as a wrong password is`() = runBlocking {
        val store = MemoryTokenStore()
        val client = client(store)
        val session = Session(SeaLeaseApi(client), client)

        val error = runCatching { session.signIn(" staff@example.test ", "pw") }.exceptionOrNull() as ApiException

        assertEquals(401, error.status)
        assertEquals("INVALID_CREDENTIALS", error.error?.code)
        assertFalse(session.state.value is SessionState.SignedIn)
        assertNull(store.load())
        val request = server.takeRequest()
        assertNull(request.headers["Authorization"])
        assertTrue(request.body!!.utf8().contains("\"email\":\"staff@example.test\""))
    }

    @Test
    fun `an investor signs in`() = runBlocking {
        val store = MemoryTokenStore()
        val client = client(store)
        val session = Session(SeaLeaseApi(client), client)
        loginAnswer = { json(200, """{"accessToken":"access-1","refreshToken":"refresh-1"}""") }

        session.signIn("investor@example.test", "pw")

        assertEquals("u-1", (session.state.value as SessionState.SignedIn).user.id)
        assertEquals(Tokens("access-1", "refresh-1"), store.load())
    }

    @Test
    fun `an investor with two-step sign-in needs a code after the password`() = runBlocking {
        val store = MemoryTokenStore()
        val client = client(store)
        val session = Session(SeaLeaseApi(client), client)
        loginAnswer = { json(202, """{"mfaRequired":true,"mfaToken":"m1","enrollmentRequired":false,"emailReset":true}""") }

        val token = session.signIn("investor@example.test", "pw")

        assertEquals("m1", token)
        assertFalse(session.state.value is SessionState.SignedIn)
        assertNull(store.load())
        val wrong = runCatching { session.completeMfa(token!!, "000000") }.exceptionOrNull() as ApiException
        assertEquals("MFA_CODE_INVALID", wrong.error?.code)
        assertNull(store.load())

        session.completeMfa(token!!, " 123456 ")
        assertTrue(session.state.value is SessionState.SignedIn)
        assertEquals(Tokens("access-1", "refresh-1"), store.load())
    }

    @Test
    fun `an investor without their phone signs in with the emailed code`() = runBlocking {
        val store = MemoryTokenStore()
        val client = client(store)
        val api = SeaLeaseApi(client)
        val session = Session(api, client)

        api.requestMfaReset("m1")
        session.resetMfa("m1", "123456")

        assertTrue(session.state.value is SessionState.SignedIn)
    }

    @Test
    fun `an account without the investor portal never gets in`() = runBlocking {
        permissions = "KYC_REVIEW"
        loginAnswer = { json(200, """{"accessToken":"access-1","refreshToken":"refresh-1"}""") }
        val store = MemoryTokenStore()
        val client = client(store)
        val session = Session(SeaLeaseApi(client), client)

        val error = runCatching { session.signIn("staff@example.test", "pw") }.exceptionOrNull() as ApiException

        assertEquals("INVALID_CREDENTIALS", error.error?.code)
        assertFalse(session.state.value is SessionState.SignedIn)
        assertNull(store.load())
    }

    @Test
    fun `a staff session saved by an earlier version is ended at launch`() = runBlocking {
        permissions = "KYC_REVIEW"
        val store = MemoryTokenStore(Tokens("access-1", "refresh-1"))
        val client = client(store)
        val session = Session(SeaLeaseApi(client), client)

        session.restore()

        assertEquals(SessionState.SignedOut(), session.state.value)
        assertNull(store.load())
    }

    @Test
    fun `the backend's message becomes the error`() = runBlocking {
        val api = SeaLeaseApi(client(MemoryTokenStore()))
        try {
            api.portfolio()
            fail("expected the call to fail")
        } catch (e: ApiException) {
            assertEquals(404, e.status)
            assertEquals("It's no longer there.", e.message)
        }
    }
}
