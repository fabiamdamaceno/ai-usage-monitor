package com.aiusagemonitor.shared

import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.network.DaemonApiClient
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceEngineTest {

    @Test
    fun freshnessTransitionsMatchSpec() {
        val now = 1_797_700_000L
        assertEquals(SyncState.FRESH, PaceEngine.evaluateFreshness(now - 30, now))
        assertEquals(SyncState.AGING, PaceEngine.evaluateFreshness(now - 240, now))
        assertEquals(SyncState.STALE, PaceEngine.evaluateFreshness(now - 900, now))
        assertTrue(PaceEngine.isStale(SyncState.STALE))
        assertTrue(PaceEngine.isStale(SyncState.OFFLINE))
        assertFalse(PaceEngine.isStale(SyncState.FRESH))
    }

    @Test
    fun readingTimeCarriesTheDateWhenItIsNotFromToday() {
        val utc = ZoneId.of("UTC")
        val readAt = 1_797_700_000L // 2026-12-19 17:06 UTC
        assertEquals("at 5:06 PM", PaceEngine.formatReadAt(readAt, readAt + 3_600, utc, AppLanguage.EN))
        assertEquals("Dec 19, 5:06 PM", PaceEngine.formatReadAt(readAt, readAt + 86_400, utc, AppLanguage.EN))
        assertEquals("às 17:06", PaceEngine.formatReadAt(readAt, readAt + 3_600, utc, AppLanguage.PT))
        assertEquals("19/12 17:06", PaceEngine.formatReadAt(readAt, readAt + 86_400, utc, AppLanguage.PT))
    }

    @Test
    fun freshInstallDefaultsToEnglishAndLegacyInstallKeepsPortuguese() {
        assertEquals(AppLanguage.EN, AppLanguage.resolveInitial(savedCode = null, hasExistingData = false))
        assertEquals(AppLanguage.PT, AppLanguage.resolveInitial(savedCode = null, hasExistingData = true))
        assertEquals(AppLanguage.EN, AppLanguage.resolveInitial(savedCode = "en", hasExistingData = true))
        assertEquals(AppLanguage.PT, AppLanguage.resolveInitial(savedCode = "pt", hasExistingData = false))
    }

    @Test
    fun formatsAgesAndDecimalsPerLanguage() {
        assertEquals("45s ago", PaceEngine.formatAge(45, AppLanguage.EN))
        assertEquals("há 45s", PaceEngine.formatAge(45, AppLanguage.PT))
        assertEquals("2h15m ago", PaceEngine.formatAge(8_100, AppLanguage.EN))
        assertEquals("há 2h15m", PaceEngine.formatAge(8_100, AppLanguage.PT))
        assertEquals("14.2", PaceEngine.formatDecimal(14.2, 1, AppLanguage.EN))
        assertEquals("14,2", PaceEngine.formatDecimal(14.2, 1, AppLanguage.PT))
        assertEquals("25.00", PaceEngine.formatDecimal(25.0, 2, AppLanguage.EN))
        assertEquals("25,00", PaceEngine.formatDecimal(25.0, 2, AppLanguage.PT))
    }

    @Test
    fun shortRenewalMarksOldDataWithoutRelyingOnColor() {
        assertEquals("1h34m", QuotaText.shortRenewal(5_640, stale = false))
        assertEquals("⊘ 1h34m", QuotaText.shortRenewal(5_640, stale = true))
        assertEquals("⊘", QuotaText.shortRenewal(0, stale = true))
    }

    @Test
    fun decodesRealMultiProviderDaemonPayloadWithCycleSeries() {
        val raw = """
            {
              "snapshot": {
                "schemaVersion": 1,
                "fetchedAt": 1797745000,
                "syncState": "fresh",
                "errorMessage": null,
                "providers": [
                  {
                    "id": "openai-codex",
                    "displayName": "ChatGPT & Codex",
                    "planLabel": "plus",
                    "authMode": "subscription",
                    "ordinaryUsageAllowed": true,
                    "buckets": [{
                      "id": "codex",
                      "windows": [
                        {
                          "id": "5h",
                          "durationMins": 300,
                          "usedPercent": 44.0,
                          "remainingPercent": 56.0,
                          "resetsAt": 1797753100,
                          "secondsUntilReset": 8100,
                          "timeRemainingPercent": 45.0,
                          "paceDeltaPercent": 11.0,
                          "paceStatus": "ok",
                          "isBinding": true
                        },
                        {
                          "id": "7d",
                          "durationMins": 10080,
                          "usedPercent": 34.0,
                          "remainingPercent": 66.0,
                          "resetsAt": 1798324000,
                          "secondsUntilReset": 579000,
                          "timeRemainingPercent": 95.7,
                          "paceDeltaPercent": -29.7,
                          "paceStatus": "warn",
                          "isBinding": false
                        }
                      ]
                    }],
                    "credits": { "hasCredits": true, "unlimited": false, "balanceRaw": "25.0", "balanceNumeric": 25.0 },
                    "estimate": { "burnRatePctPerHour": 14.2, "projectedExhaustionSecs": 14100, "sustainableDailyPct": 11.0, "confidence": "high" }
                  },
                  {
                    "id": "google_antigravity",
                    "displayName": "Google Antigravity / Gemini",
                    "planLabel": "Antigravity",
                    "buckets": [{
                      "id": "gemini_models",
                      "windows": [
                        {
                          "id": "5h",
                          "durationMins": 300,
                          "usedPercent": 59.0,
                          "remainingPercent": 41.0,
                          "resetsAt": 1797748720,
                          "secondsUntilReset": 3720,
                          "timeRemainingPercent": 20.7,
                          "paceDeltaPercent": 20.3,
                          "paceStatus": "ok",
                          "isBinding": true
                        }
                      ]
                    }]
                  }
                ]
              },
              "cycleSeries": {
                "openai-codex:5h": [
                  { "fetchedAt": 1797744000, "remainingPercent": 60.0 },
                  { "fetchedAt": 1797745000, "remainingPercent": 56.0 }
                ]
              }
            }
        """.trimIndent()

        val client = DaemonApiClient()
        val payload = client.decodePayload(raw)
        assertEquals(2, payload.snapshot.providers.size)
        assertEquals(ProviderKind.CODEX, payload.snapshot.providers[0].kind)
        assertEquals("Codex", payload.snapshot.providers[0].shortName)
        assertEquals(ProviderKind.GEMINI, payload.snapshot.providers[1].kind)
        assertEquals("Gemini", payload.snapshot.providers[1].shortName)
        assertEquals(2, payload.cycleSeries["openai-codex:5h"]?.size)
        assertEquals("2h15m", PaceEngine.formatCountdown(8100))
    }

    @Test
    fun decodesClaudeProviderWithStaleFlagAndDefaults() {
        val raw = """
            {
              "snapshot": {
                "fetchedAt": 1797745000,
                "syncState": "fresh",
                "providers": [
                  { "id": "anthropic-claude", "displayName": "Claude (Anthropic)", "fetchedAt": 1797744000, "stale": true },
                  { "id": "openai-codex", "displayName": "ChatGPT & Codex" }
                ]
              }
            }
        """.trimIndent()
        val (claude, codex) = DaemonApiClient().decodePayload(raw).snapshot.providers
        assertEquals(ProviderKind.CLAUDE, claude.kind)
        assertEquals("Claude", claude.shortName)
        assertEquals(true, claude.stale)
        assertEquals(1797744000L, claude.fetchedAt)
        assertEquals(false, codex.stale)
    }

    @Test
    fun shortCountdownDropsOnlyRedundantUnits() {
        assertEquals("4h25", PaceEngine.formatShortCountdown(4 * 3600L + 25 * 60L))
        assertEquals("1d23h", PaceEngine.formatShortCountdown(47 * 3600L))
        assertEquals("52m", PaceEngine.formatShortCountdown(52 * 60L))
    }
}
