package com.aiusagemonitor.shared.network

import com.aiusagemonitor.shared.model.ClientStatePayload
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

sealed class ApiErrorKind {
    data class InvalidUrl(val error: ServerUrlError) : ApiErrorKind()
    data object AuthRejected : ApiErrorKind()
    data class HttpStatus(val code: Int) : ApiErrorKind()
    data object HostNotFound : ApiErrorKind()
    data object Timeout : ApiErrorKind()
    data object IoFailure : ApiErrorKind()
    data object UnknownFormat : ApiErrorKind()
}

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class AuthError(
        val code: Int,
        val message: String,
        val kind: ApiErrorKind = ApiErrorKind.AuthRejected,
    ) : ApiResult<Nothing>()
    data class NetworkError(
        val message: String,
        val kind: ApiErrorKind = ApiErrorKind.IoFailure,
    ) : ApiResult<Nothing>()
}

// One instance for the whole process: each Json keeps its own serializer cache
private val SharedJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    // A state added by a newer server falls back to the default instead of losing the whole reading
    coerceInputValues = true
}

/**
 * Lightweight zero-dependency HTTP/HTTPS client talking to the Rust daemon (`GET /v1/snapshot`, `POST /v1/refresh`, `GET /v1/health`).
 * Works identically over Tailscale HTTPS or a USB tunnel.
 */
class DaemonApiClient(
    private val json: Json = SharedJson,
) {
    fun decodePayload(rawJson: String): ClientStatePayload =
        json.decodeFromString(ClientStatePayload.serializer(), rawJson)

    fun encodePayload(payload: ClientStatePayload): String =
        json.encodeToString(ClientStatePayload.serializer(), payload)

    suspend fun fetchSnapshot(baseUrl: String, bearerToken: String, timeoutMs: Int = 8_000): ApiResult<ClientStatePayload> =
        request(baseUrl, "/v1/snapshot", bearerToken, timeoutMs) { decodePayload(it) }

    suspend fun triggerRefresh(baseUrl: String, bearerToken: String, timeoutMs: Int = 6_000): ApiResult<Unit> =
        request(baseUrl, "/v1/refresh", bearerToken, timeoutMs, method = "POST") { }

    suspend fun checkHealth(baseUrl: String, timeoutMs: Int = 5_000): ApiResult<Unit> =
        request(baseUrl, "/v1/health", bearerToken = "", timeoutMs) { }

    private suspend fun <T> request(
        baseUrl: String,
        path: String,
        bearerToken: String,
        timeoutMs: Int,
        method: String = "GET",
        parse: (String) -> T,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        serverUrlError(baseUrl)?.let { err ->
            return@withContext ApiResult.NetworkError(
                message = serverUrlProblem(baseUrl) ?: "Invalid address",
                kind = ApiErrorKind.InvalidUrl(err),
            )
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(normalizeServerUrl(baseUrl) + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                // Never follow a redirect with the token in hand
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
            }
            when (val code = conn.responseCode) {
                in 200..299 -> ApiResult.Ok(parse(conn.inputStream.bufferedReader().use { it.readText() }))
                401, 403 -> ApiResult.AuthError(
                    code = code,
                    message = "Access token rejected. Run `ai-usage-daemon pair` on your PC and scan the QR code again",
                    kind = ApiErrorKind.AuthRejected,
                )
                else -> ApiResult.NetworkError(
                    message = "Server returned error $code",
                    kind = ApiErrorKind.HttpStatus(code),
                )
            }
        } catch (e: UnknownHostException) {
            ApiResult.NetworkError("Address not found. Is Tailscale connected?", ApiErrorKind.HostNotFound)
        } catch (e: SocketTimeoutException) {
            ApiResult.NetworkError("Server did not respond. Is it turned on?", ApiErrorKind.Timeout)
        } catch (e: IOException) {
            ApiResult.NetworkError(
                "Could not reach the server. Check your internet, Tailscale, and that your PC is on",
                ApiErrorKind.IoFailure,
            )
        } catch (e: Exception) {
            ApiResult.NetworkError(
                "Server returned an unknown format. Update the app and the service",
                ApiErrorKind.UnknownFormat,
            )
        } finally {
            conn?.disconnect()
        }
    }
}
