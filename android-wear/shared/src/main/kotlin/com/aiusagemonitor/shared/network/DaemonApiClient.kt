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

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class AuthError(val code: Int, val message: String) : ApiResult<Nothing>()
    data class NetworkError(val message: String) : ApiResult<Nothing>()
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
        serverUrlProblem(baseUrl)?.let { return@withContext ApiResult.NetworkError(it) }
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
                401, 403 -> ApiResult.AuthError(code, "Senha de acesso recusada. Rode `ai-usage-daemon pair` no computador e leia o QR code de novo")
                else -> ApiResult.NetworkError("O servidor respondeu com erro $code")
            }
        } catch (e: UnknownHostException) {
            ApiResult.NetworkError("Endereço não encontrado. O Tailscale está ligado?")
        } catch (e: SocketTimeoutException) {
            ApiResult.NetworkError("O servidor não respondeu. Ele está ligado?")
        } catch (e: IOException) {
            ApiResult.NetworkError("Não consegui falar com o servidor. Confira a internet, o Tailscale e se o computador está ligado")
        } catch (e: Exception) {
            ApiResult.NetworkError("O servidor respondeu em um formato desconhecido. Atualize o app e o serviço")
        } finally {
            conn?.disconnect()
        }
    }
}
