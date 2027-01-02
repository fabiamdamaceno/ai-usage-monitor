package com.aiusagemonitor.shared.network

import com.aiusagemonitor.shared.domain.AppLanguage
import java.net.URI

private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost")

enum class ServerUrlError {
    EMPTY,
    INVALID,
    INSECURE_HTTP,
}

fun normalizeServerUrl(raw: String): String = raw.trim().trimEnd('/')

fun serverUrlError(raw: String): ServerUrlError? {
    val url = normalizeServerUrl(raw)
    if (url.isEmpty()) return ServerUrlError.EMPTY
    val uri = runCatching { URI(url) }.getOrNull()
    val host = uri?.host
    return when {
        host == null || uri.userInfo != null -> ServerUrlError.INVALID
        uri.scheme == "https" -> null
        uri.scheme == "http" && host in LOOPBACK_HOSTS -> null
        else -> ServerUrlError.INSECURE_HTTP
    }
}

/** Explains why [raw] cannot be used as the server address, or returns null when it is fine. */
fun serverUrlProblem(raw: String, lang: AppLanguage = AppLanguage.EN): String? =
    when (serverUrlError(raw)) {
        null -> null
        ServerUrlError.EMPTY -> if (lang == AppLanguage.PT) {
            "Informe o endereço do servidor"
        } else {
            "Enter the server address"
        }
        ServerUrlError.INVALID -> if (lang == AppLanguage.PT) {
            "Endereço inválido"
        } else {
            "Invalid address"
        }
        ServerUrlError.INSECURE_HTTP -> if (lang == AppLanguage.PT) {
            "Use um endereço https://, para a senha não trafegar aberta na rede"
        } else {
            "Use an https:// address so your token is never sent in plain text"
        }
    }
