package com.sealease.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Authenticator
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

val ApiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

/** A failed call, with the backend's own message when it sent one. status 0: the server could not be reached. */
class ApiException(val status: Int, val error: ApiErrorBody? = null, cause: Throwable? = null) :
    Exception(error?.message ?: defaultMessage(status), cause) {

    val fieldErrors: Map<String, String> get() = error?.fieldErrors.orEmpty().associate { it.field to it.message }

    private companion object {
        fun defaultMessage(status: Int) = when (status) {
            0 -> "Can't reach SeaLease. Check your connection and try again."
            401 -> "Your session has ended. Please sign in again."
            403 -> "You don't have permission to do that."
            404 -> "It's no longer there."
            in 200..299 -> "The app couldn't read SeaLease's answer. Update the app, or try again later."
            in 500..599 -> "SeaLease is having trouble right now. Please try again in a minute."
            else -> "Something went wrong ($status)."
        }
    }
}

private val JSON = "application/json".toMediaType()

/** For the JSON part of a multipart upload. */
val JSON_TYPE = "application/json".toMediaType()

/** One part of a multipart upload. */
sealed interface Part {
    class Json(val name: String, val json: String) : Part
    class File(val name: String, val fileName: String, val mimeType: String, val bytes: ByteArray) : Part
    class Text(val name: String, val value: String) : Part
}

/** The header the backend reads an idempotency key from (IdempotencyKey.HEADER). */
const val IDEMPOTENCY_KEY = "Idempotency-Key"

/**
 * The SeaLease API over HTTPS. Signs requests with the access token, and when one expires (401) swaps the refresh
 * token for new ones and retries, once. The backend rotates refresh tokens and treats a reused one as theft (it ends
 * every session), so refreshes are made one at a time and a request that lost the race reuses the winner's tokens.
 */
class ApiClient(
    baseUrl: String,
    private val store: TokenStore,
    /** Called when the session cannot be renewed (signed out elsewhere, expired): show sign-in. */
    private val onSessionEnded: () -> Unit,
    builder: OkHttpClient.Builder = OkHttpClient.Builder(),
    /** Where failed calls are reported (debug builds log them); never given request bodies or tokens. */
    private val log: (String, Throwable?) -> Unit = { _, _ -> },
) {
    val baseUrl: HttpUrl = baseUrl.toHttpUrl()

    @Volatile
    private var tokens: Tokens? = null
    private val refreshLock = Any()

    val signedIn: Boolean get() = tokens != null

    private val http: OkHttpClient = builder
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("X-Correlation-Id", UUID.randomUUID().toString())
            if (chain.request().header("Accept") == null) request.header("Accept", "application/json")
            val access = tokens?.accessToken
            if (access != null && chain.request().tag(Public::class.java) == null) {
                request.header("Authorization", "Bearer $access")
            }
            chain.proceed(request.build())
        }
        .authenticator(Renewal())
        .build()

    /** Marks a request that must go without the session's token (sign-in, refresh). */
    private object Public

    suspend fun restore(): Boolean {
        tokens = store.load()
        return tokens != null
    }

    suspend fun startSession(newTokens: Tokens) {
        store.save(newTokens)
        tokens = newTokens
    }

    /**
     * Renews the session's tokens now (after a password change, whose old token still says a new password is needed).
     * Returns false when it could not be renewed; the session is then left as it was.
     */
    suspend fun renewSession(): Boolean {
        val current = tokens ?: return false
        return try {
            val renewed = send("POST", "/api/v1/auth/refresh", RefreshTokenRequest(current.refreshToken),
                RefreshTokenRequest.serializer(), LoginResponse.serializer(), public = true)
            startSession(Tokens(renewed.accessToken ?: return false, renewed.refreshToken ?: return false))
            true
        } catch (_: ApiException) {
            false
        }
    }

    /** Signs out here and, best effort, on the server too, so the refresh token stops working. */
    suspend fun endSession() {
        val refresh = tokens?.refreshToken
        tokens = null
        store.clear()
        if (refresh != null) {
            try {
                send("POST", "/api/v1/auth/logout", RefreshTokenRequest(refresh), RefreshTokenRequest.serializer(), Unit.serializer(), public = true)
            } catch (_: ApiException) {
                // Signed out here regardless; the server's copy of the session expires on its own.
            }
        }
    }

    suspend inline fun <reified T> get(path: String, query: Map<String, String?> = emptyMap()): T =
        send("GET", path, null, null, serializer<T>(), query = query)

    /** A public read (no token sent): settings anyone may see. */
    suspend inline fun <reified T> getPublic(path: String): T =
        send("GET", path, null, null, serializer<T>(), public = true)

    suspend inline fun <reified B, reified T> post(path: String, body: B): T =
        send("POST", path, body, serializer<B>(), serializer<T>())

    suspend inline fun <reified T> post(path: String): T =
        send("POST", path, null, null, serializer<T>())

    /**
     * A POST that must happen once however often it is sent (placing an order, starting a payment): the backend
     * answers a repeat of the same key with the first result instead of doing it again.
     */
    suspend inline fun <reified B, reified T> postOnce(path: String, body: B, idempotencyKey: String): T =
        send("POST", path, body, serializer<B>(), serializer<T>(), headers = mapOf(IDEMPOTENCY_KEY to idempotencyKey))

    suspend inline fun <reified B, reified T> put(path: String, body: B): T =
        send("PUT", path, body, serializer<B>(), serializer<T>())

    suspend inline fun <reified T> put(path: String): T = send("PUT", path, null, null, serializer<T>())

    suspend fun delete(path: String) {
        send("DELETE", path, null, null, Unit.serializer())
    }

    /**
     * A multipart upload, as the KYC and bank account endpoints take them: a JSON part with the details, files, and
     * plain fields.
     */
    suspend inline fun <reified T> postMultipart(path: String, parts: List<Part>): T {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        parts.forEach { part ->
            when (part) {
                is Part.Json -> form.addFormDataPart(part.name, null, part.json.toRequestBody(JSON_TYPE))
                is Part.File -> form.addFormDataPart(part.name, part.fileName, part.bytes.toRequestBody(part.mimeType.toMediaType()))
                is Part.Text -> form.addFormDataPart(part.name, part.value)
            }
        }
        return execute(request("POST", path, emptyMap(), form.build(), public = false), serializer<T>())
    }

    /** The sign-in calls: no token sent, and a 401 there means wrong details, not an expired session. */
    suspend inline fun <reified B, reified T> postPublic(path: String, body: B): T =
        send("POST", path, body, serializer<B>(), serializer<T>(), public = true)

    suspend fun <B, T> send(
        method: String,
        path: String,
        body: B?,
        bodySerializer: KSerializer<B>?,
        responseSerializer: KSerializer<T>,
        query: Map<String, String?> = emptyMap(),
        public: Boolean = false,
        headers: Map<String, String> = emptyMap(),
    ): T {
        val requestBody = when {
            body != null && bodySerializer != null -> ApiJson.encodeToString(bodySerializer, body).toRequestBody(JSON)
            method == "POST" || method == "PUT" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        val request = request(method, path, query, requestBody, public).newBuilder()
            .apply { headers.forEach { (name, value) -> header(name, value) } }.build()
        return execute(request, responseSerializer)
    }

    /** A file (a KYC document, an invoice or agreement PDF): its type and bytes. */
    suspend fun download(path: String, query: Map<String, String?> = emptyMap()): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(request("GET", path, query, null, public = false).newBuilder().header("Accept", "*/*").build()).execute()
        } catch (e: IOException) {
            throw ApiException(0, cause = e)
        }
        response.use {
            if (!it.isSuccessful) throw ApiException(it.code)
            (it.header("Content-Type") ?: "application/octet-stream") to it.body.bytes()
        }
    }

    fun request(method: String, path: String, query: Map<String, String?>, body: RequestBody?, public: Boolean): Request {
        val url = baseUrl.newBuilder().encodedPath(path).apply {
            query.forEach { (name, value) -> if (value != null) addQueryParameter(name, value) }
        }.build()
        return Request.Builder().url(url).method(method, body).apply { if (public) tag(Public::class.java, Public) }.build()
    }

    suspend fun <T> execute(request: Request, responseSerializer: KSerializer<T>): T = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            log("${request.method} ${request.url.encodedPath} failed", e)
            throw ApiException(0, cause = e)
        }
        response.use {
            val text = it.body.string()
            if (!it.isSuccessful) log("${request.method} ${request.url.encodedPath} -> ${it.code}", null)
            if (!it.isSuccessful) {
                val error = runCatching { ApiJson.decodeFromString(ApiErrorBody.serializer(), text) }.getOrNull()
                throw ApiException(it.code, error)
            }
            @Suppress("UNCHECKED_CAST")
            when {
                responseSerializer == Unit.serializer() -> Unit as T
                // 204 No Content: "nothing yet" where the caller asked for a nullable answer.
                text.isBlank() && responseSerializer.descriptor.isNullable -> null as T
                text.isBlank() -> Unit as T
                else -> try {
                    ApiJson.decodeFromString(responseSerializer, text)
                } catch (e: SerializationException) {
                    // Screens handle an ApiException; anything else closes the app. The cause quotes the answer: not logged.
                    log("${request.method} ${request.url.encodedPath} gave an answer the app cannot read", null)
                    throw ApiException(it.code, cause = e)
                }
            }
        }
    }

    /** Renews the session on a 401 and retries the request once with the new access token. */
    private inner class Renewal : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            val request = response.request
            if (request.tag(Public::class.java) != null) return null
            if (response.priorResponse != null) return null // Already retried once with fresh tokens.
            val used = request.header("Authorization")?.removePrefix("Bearer ")

            synchronized(refreshLock) {
                val current = tokens ?: return null
                // Another request renewed the session while this one waited: just use the new token.
                if (current.accessToken != used) return request.withToken(current.accessToken)

                val renewed = try {
                    runBlocking {
                        send("POST", "/api/v1/auth/refresh", RefreshTokenRequest(current.refreshToken),
                            RefreshTokenRequest.serializer(), LoginResponse.serializer(), public = true)
                    }
                } catch (e: ApiException) {
                    // Offline or the server is down: keep the session and let the call fail; it can be retried.
                    if (e.status == 0 || e.status >= 500) return null
                    tokens = null
                    runBlocking { store.clear() }
                    onSessionEnded()
                    return null
                }
                val next = Tokens(renewed.accessToken ?: return null, renewed.refreshToken ?: return null)
                tokens = next
                runBlocking { store.save(next) }
                return request.withToken(next.accessToken)
            }
        }

        private fun Request.withToken(access: String) = newBuilder().header("Authorization", "Bearer $access").build()
    }
}
