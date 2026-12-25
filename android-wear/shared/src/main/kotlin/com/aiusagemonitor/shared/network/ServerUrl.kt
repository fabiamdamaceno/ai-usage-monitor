package com.aiusagemonitor.shared.network

import java.net.URI

private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost")

fun normalizeServerUrl(raw: String): String = raw.trim().trimEnd('/')

/** Explains why [raw] cannot be used as the server address, or returns null when it is fine. */
fun serverUrlProblem(raw: String): String? {
    val url = normalizeServerUrl(raw)
    if (url.isEmpty()) return "Informe o endereço do servidor"
    val uri = runCatching { URI(url) }.getOrNull()
    val host = uri?.host
    return when {
        host == null || uri.userInfo != null -> "Endereço inválido"
        uri.scheme == "https" -> null
        uri.scheme == "http" && host in LOOPBACK_HOSTS -> null
        else -> "Use um endereço https://, para a senha não trafegar aberta na rede"
    }
}
