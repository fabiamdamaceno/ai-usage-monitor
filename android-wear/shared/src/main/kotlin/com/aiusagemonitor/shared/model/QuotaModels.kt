package com.aiusagemonitor.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val SCHEMA_VERSION: Int = 1

@Serializable
enum class SyncState {
    @SerialName("fresh") FRESH,
    @SerialName("aging") AGING,
    @SerialName("stale") STALE,
    @SerialName("syncing") SYNCING,
    @SerialName("auth_expired") AUTH_EXPIRED,
    @SerialName("offline") OFFLINE,
    @SerialName("unconfigured") UNCONFIGURED,
}

@Serializable
enum class PaceStatus {
    @SerialName("ok") OK,
    @SerialName("warn") WARN,
    @SerialName("critical") CRITICAL,
    @SerialName("exhausted") EXHAUSTED,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class ProviderKind {
    CODEX,
    GEMINI,
    CLAUDE,

    /** A provider added by a newer server: shown with its own name and a neutral icon. */
    UNKNOWN,
}

@Serializable
data class ClientStatePayload(
    val snapshot: QuotaSnapshot,
    val sparkline5h: List<SparkPoint> = emptyList(),
    val daily7d: List<DailyBar> = emptyList(),
    val historySummary: HistorySummary = HistorySummary(),
    val cycleSeries: Map<String, List<CyclePoint>> = emptyMap(),
)

@Serializable
data class QuotaSnapshot(
    val schemaVersion: Int = SCHEMA_VERSION,
    val fetchedAt: Long = 0L,
    val syncState: SyncState = SyncState.UNCONFIGURED,
    val errorMessage: String? = null,
    val providers: List<ProviderQuotaSnapshot> = emptyList(),
)

@Serializable
data class ProviderQuotaSnapshot(
    val id: String,
    val displayName: String,
    val planLabel: String? = null,
    val authMode: String = "subscription",
    val ordinaryUsageAllowed: Boolean? = null,
    val buckets: List<QuotaBucket> = emptyList(),
    val credits: CreditsInfo? = null,
    val estimate: PaceEstimate? = null,
    /** When this provider was last read successfully (may be older than the snapshot). */
    val fetchedAt: Long = 0L,
    /** True when the daemon could not refresh this provider and is repeating its last reading. */
    val stale: Boolean = false,
) {
    val kind: ProviderKind
        get() {
            val k = id.lowercase()
            return when {
                "codex" in k || "openai" in k -> ProviderKind.CODEX
                "gemini" in k || "antigravity" in k -> ProviderKind.GEMINI
                "claude" in k || "anthropic" in k -> ProviderKind.CLAUDE
                else -> ProviderKind.UNKNOWN
            }
        }

    val shortName: String
        get() = when (kind) {
            ProviderKind.CODEX -> "Codex"
            ProviderKind.GEMINI -> "Gemini"
            ProviderKind.CLAUDE -> "Claude"
            ProviderKind.UNKNOWN -> displayName.ifBlank { id }
        }

    val primaryBucketWindows: List<QuotaWindow>
        get() = buckets.firstOrNull()?.windows.orEmpty()

    // Looked up by name only: a lone weekly quota must never be shown as the 5h one
    val window5h: QuotaWindow?
        get() = primaryBucketWindows.firstOrNull { it.id == "5h" }

    val window7d: QuotaWindow?
        get() = primaryBucketWindows.firstOrNull { it.id == "7d" }

    /** A spent weekly quota blocks the provider even while the 5h window shows plenty left. */
    val isWeeklyExhausted: Boolean
        get() = window7d?.paceStatus == PaceStatus.EXHAUSTED

    /** The quota to show first where only one fits: the 5h one, unless the week is spent. */
    val headlineWindow: QuotaWindow?
        get() = if (isWeeklyExhausted) window7d else window5h ?: bindingWindow

    /** The other quota, shown next to [headlineWindow] in small text. */
    val secondaryWindow: QuotaWindow?
        get() = (if (isWeeklyExhausted) window5h else window7d)?.takeIf { it.id != headlineWindow?.id }

    /** The most serious state among the quotas, so the icon never looks fine while one is running out. */
    val worstStatus: PaceStatus
        get() = listOf(PaceStatus.EXHAUSTED, PaceStatus.CRITICAL, PaceStatus.WARN)
            .firstOrNull { status -> primaryBucketWindows.any { it.paceStatus == status } } ?: PaceStatus.OK

    val bindingWindow: QuotaWindow?
        get() = primaryBucketWindows.firstOrNull { it.isBinding } ?: primaryBucketWindows.firstOrNull()
}

@Serializable
data class QuotaBucket(
    val id: String,
    val name: String? = null,
    val windows: List<QuotaWindow> = emptyList(),
)

@Serializable
data class QuotaWindow(
    val id: String,
    val durationMins: Int,
    val usedPercent: Double,
    val remainingPercent: Double,
    val resetsAt: Long,
    val secondsUntilReset: Long,
    val timeRemainingPercent: Double,
    val paceDeltaPercent: Double,
    val paceStatus: PaceStatus = PaceStatus.UNKNOWN,
    val isBinding: Boolean = false,
)

@Serializable
data class CreditsInfo(
    val hasCredits: Boolean = false,
    val unlimited: Boolean = false,
    val balanceRaw: String? = null,
    val balanceNumeric: Double? = null,
)

@Serializable
data class PaceEstimate(
    val burnRatePctPerHour: Double? = null,
    val projectedExhaustionSecs: Long? = null,
    val sustainableDailyPct: Double? = null,
    val confidence: String = "none",
)

@Serializable
data class SparkPoint(
    val label: String,
    val usedPercent: Double,
    val remainingPercent: Double,
    val isEstimate: Boolean = false,
)

@Serializable
data class DailyBar(
    val date: String,
    val label: String,
    val peakUsedPercent: Double,
    val isEstimate: Boolean = false,
)

@Serializable
data class HistorySummary(
    val avgDaily4wPct: Double? = null,
    val exhaustedCycles30d: Int = 0,
)

@Serializable
data class CyclePoint(
    val fetchedAt: Long,
    val remainingPercent: Double,
)
