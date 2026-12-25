package com.aiusagemonitor.shared

import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.network.DaemonApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceEngineTest {

    @Test
    fun paceRelativeRulesMatchRustDaemon() {
        // 18% left with 25m until reset (8.3% time) -> green OK
        assertEquals(PaceStatus.OK, PaceEngine.evaluatePaceStatus(18.0, 8.3))
        // Early weekly window buffer: 84% left with 96.2% time -> green OK
        assertEquals(PaceStatus.OK, PaceEngine.evaluatePaceStatus(84.0, 96.2))
        // Mid-window accelerated burn: 46% left with 76.7% time -> WARN
        assertEquals(PaceStatus.WARN, PaceEngine.evaluatePaceStatus(46.0, 76.7))
        // Near limit with time left: 12% left with 34% time -> CRITICAL
        assertEquals(PaceStatus.CRITICAL, PaceEngine.evaluatePaceStatus(12.0, 34.0))
        // Exhausted: 0% -> EXHAUSTED
        assertEquals(PaceStatus.EXHAUSTED, PaceEngine.evaluatePaceStatus(0.0, 26.0))
    }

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
