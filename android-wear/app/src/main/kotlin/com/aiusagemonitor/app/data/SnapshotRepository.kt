package com.aiusagemonitor.app.data

import android.content.Context
import com.aiusagemonitor.app.R
import com.aiusagemonitor.app.notifications.QuotaNotifier
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.CreditsInfo
import com.aiusagemonitor.shared.model.CyclePoint
import com.aiusagemonitor.shared.model.PaceEstimate
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaBucket
import com.aiusagemonitor.shared.model.QuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.network.ApiResult
import com.aiusagemonitor.shared.network.DaemonApiClient
import java.io.File

class SnapshotRepository(
    private val context: Context,
    private val api: DaemonApiClient = DaemonApiClient(),
) {
    val prefs = AppPrefs(context)
    private val cacheFile: File get() = File(context.filesDir, "latest_state.json")

    private fun resContext(): Context = AppLocale.localizedContext(context, prefs.language)

    fun loadCached(): ClientStatePayload? {
        if (prefs.useSimulatedPreview && prefs.daemonUrl.isBlank()) {
            return buildDemoPayload()
        }
        if (!cacheFile.exists()) return null
        return runCatching { api.decodePayload(cacheFile.readText()) }.getOrNull()
    }

    fun saveCached(payload: ClientStatePayload) {
        runCatching {
            val tmp = File(context.filesDir, "latest_state.json.tmp")
            tmp.writeText(api.encodePayload(payload))
            tmp.renameTo(cacheFile)
        }
    }

    suspend fun syncFromDaemon(triggerRemoteRefresh: Boolean = false): ClientStatePayload {
        val url = prefs.daemonUrl
        val token = prefs.bearerToken
        val now = System.currentTimeMillis() / 1000L
        val resCtx = resContext()

        if (url.isBlank()) {
            return if (prefs.useSimulatedPreview) {
                buildDemoPayload()
            } else {
                ClientStatePayload(
                    snapshot = QuotaSnapshot(
                        fetchedAt = now,
                        syncState = SyncState.UNCONFIGURED,
                        errorMessage = resCtx.getString(R.string.home_connect_hint),
                    )
                )
            }
        }

        if (triggerRemoteRefresh) {
            api.triggerRefresh(url, token)
        }

        val previous = loadCached()
        return when (val res = api.fetchSnapshot(url, token)) {
            is ApiResult.Ok -> {
                prefs.syncFailures = 0
                saveCached(res.data)
                QuotaNotifier.evaluateAndNotify(context, previous, res.data)
                res.data
            }
            is ApiResult.AuthError -> keepLast(
                previous,
                SyncState.AUTH_EXPIRED,
                AppLocale.apiErrorMessage(resCtx, res.kind),
                now,
            )
            is ApiResult.NetworkError -> keepLast(
                previous,
                SyncState.OFFLINE,
                AppLocale.apiErrorMessage(resCtx, res.kind),
                now,
            )
        }
    }

    /** Repeats the last reading, with its original age, and why it could not be updated. */
    private fun keepLast(previous: ClientStatePayload?, state: SyncState, reason: String, now: Long): ClientStatePayload {
        prefs.syncFailures += 1
        val base = previous ?: ClientStatePayload(QuotaSnapshot(fetchedAt = now))
        val updated = base.copy(snapshot = base.snapshot.copy(syncState = state, errorMessage = reason))
        saveCached(updated)
        return updated
    }

    suspend fun testConnection(url: String, token: String): String {
        val resCtx = resContext()
        return when (val h = api.checkHealth(url)) {
            is ApiResult.Ok -> {
                when (val s = api.fetchSnapshot(url, token)) {
                    is ApiResult.Ok -> {
                        val count = s.data.snapshot.providers.size
                        if (count == 1) {
                            resCtx.getString(R.string.conn_connected_one)
                        } else {
                            resCtx.getString(R.string.conn_connected_many, count)
                        }
                    }
                    is ApiResult.AuthError -> AppLocale.apiErrorMessage(resCtx, s.kind)
                    is ApiResult.NetworkError -> resCtx.getString(
                        R.string.conn_read_failed,
                        AppLocale.apiErrorMessage(resCtx, s.kind),
                    )
                }
            }
            is ApiResult.AuthError -> AppLocale.apiErrorMessage(resCtx, h.kind)
            is ApiResult.NetworkError -> AppLocale.apiErrorMessage(resCtx, h.kind)
        }
    }

    companion object {
        /** Explicit simulated preview dataset (only shown when user opts into preview mode before configuring a server). */
        fun buildDemoPayload(): ClientStatePayload {
            val now = System.currentTimeMillis() / 1000L
            val c5Reset = now + 8_100L
            val c7Reset = now + 579_000L
            val g5Reset = now + 3_720L
            val g7Reset = now + 590_400L
            val c5Start = c5Reset - 18_000L
            val g5Start = g5Reset - 18_000L
            val a5Reset = now + 12_600L
            val a7Reset = now + 345_600L
            val a5Start = a5Reset - 18_000L

            return ClientStatePayload(
                snapshot = QuotaSnapshot(
                    fetchedAt = now - 12L,
                    syncState = SyncState.FRESH,
                    providers = listOf(
                        ProviderQuotaSnapshot(
                            id = "openai-codex",
                            displayName = "ChatGPT & Codex",
                            planLabel = "plus",
                            buckets = listOf(
                                QuotaBucket(
                                    id = "codex",
                                    windows = listOf(
                                        QuotaWindow("5h", 300, 44.0, 56.0, c5Reset, 8_100, 45.0, 11.0, PaceStatus.OK, true),
                                        QuotaWindow("7d", 10080, 34.0, 66.0, c7Reset, 579_000, 95.7, -29.7, PaceStatus.WARN, false),
                                    )
                                )
                            ),
                            credits = CreditsInfo(true, false, "25.00", 25.0),
                            estimate = PaceEstimate(14.0, 14_400, 11.0, "high"),
                        ),
                        ProviderQuotaSnapshot(
                            id = "google_antigravity",
                            displayName = "Google Antigravity / Gemini",
                            planLabel = "Antigravity",
                            buckets = listOf(
                                QuotaBucket(
                                    id = "gemini_models",
                                    windows = listOf(
                                        QuotaWindow("5h", 300, 59.0, 41.0, g5Reset, 3_720, 20.7, 20.3, PaceStatus.OK, true),
                                        QuotaWindow("7d", 10080, 15.0, 85.0, g7Reset, 590_400, 97.6, -12.6, PaceStatus.OK, false),
                                    )
                                )
                            ),
                            estimate = PaceEstimate(9.5, null, 14.0, "high"),
                        ),
                        ProviderQuotaSnapshot(
                            id = "anthropic-claude",
                            displayName = "Claude (Anthropic)",
                            buckets = listOf(
                                QuotaBucket(
                                    id = "claude",
                                    windows = listOf(
                                        QuotaWindow("5h", 300, 22.0, 78.0, a5Reset, 12_600, 70.0, 8.0, PaceStatus.OK, false),
                                        QuotaWindow("7d", 10080, 38.0, 62.0, a7Reset, 345_600, 57.1, 4.9, PaceStatus.OK, true),
                                    )
                                )
                            ),
                            estimate = PaceEstimate(14.7, null, 15.5, "high"),
                        ),
                    )
                ),
                cycleSeries = mapOf(
                    "openai-codex:5h" to listOf(
                        CyclePoint(c5Start + 600, 96.0),
                        CyclePoint(c5Start + 3600, 82.0),
                        CyclePoint(c5Start + 6600, 68.0),
                        CyclePoint(now, 56.0),
                    ),
                    "google_antigravity:5h" to listOf(
                        CyclePoint(g5Start + 1200, 92.0),
                        CyclePoint(g5Start + 7200, 64.0),
                        CyclePoint(now, 41.0),
                    ),
                    "anthropic-claude:5h" to listOf(
                        CyclePoint(a5Start + 600, 97.0),
                        CyclePoint(a5Start + 3000, 88.0),
                        CyclePoint(now, 78.0),
                    ),
                )
            )
        }
    }
}
