package com.aiusagemonitor.shared

import com.aiusagemonitor.shared.domain.BackgroundSyncPlan
import com.aiusagemonitor.shared.domain.RenewalRule
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaBucket
import com.aiusagemonitor.shared.model.QuotaWindow
import com.aiusagemonitor.shared.network.DaemonApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundRulesTest {
    private fun window(id: String, remaining: Double, resetsAt: Long, status: PaceStatus = PaceStatus.OK) =
        QuotaWindow(id, 300, 100.0 - remaining, remaining, resetsAt, 0L, 50.0, 0.0, status)

    private fun provider(vararg windows: QuotaWindow) =
        ProviderQuotaSnapshot("openai-codex", "Codex", buckets = listOf(QuotaBucket("codex", windows = windows.toList())))

    @Test
    fun renewedFiveHoursAreNotAnnouncedWhileTheWeekIsSpent() {
        val before = window("5h", 10.0, 1_000L)
        val after = window("5h", 100.0, 19_000L)
        assertTrue(RenewalRule.shouldAnnounce(before, after, provider(after, window("7d", 40.0, 90_000L))))
        val spent = provider(after, window("7d", 0.0, 90_000L, PaceStatus.EXHAUSTED))
        assertFalse(RenewalRule.shouldAnnounce(before, after, spent))
    }

    @Test
    fun renewedWeekIsAnnounced() {
        val after = window("7d", 100.0, 700_000L)
        assertTrue(RenewalRule.shouldAnnounce(window("7d", 0.0, 90_000L), after, provider(after)))
        assertFalse(RenewalRule.shouldAnnounce(after, after, provider(after)))
    }

    @Test
    fun theSameResetAFewSecondsApartIsOneCycle() {
        // 1_800 is a multiple of 300: rounding used to split this pair in two
        assertTrue(RenewalRule.isSameCycle(1_799L, 1_800L))
        assertFalse(RenewalRule.isSameCycle(1_800L, 1_800L + 18_000L))
    }

    @Test
    fun aSpentWeekSilencesFiveHourWarnings() {
        val five = window("5h", 10.0, 1_000L, PaceStatus.CRITICAL)
        val spent = window("7d", 0.0, 90_000L, PaceStatus.EXHAUSTED)
        assertTrue(RenewalRule.shouldWarn(five, provider(five, window("7d", 40.0, 90_000L))))
        assertFalse(RenewalRule.shouldWarn(five, provider(five, spent)))
        assertTrue(RenewalRule.shouldWarn(spent, provider(five, spent)))
    }

    private fun plan(server: Boolean = true, widget: Boolean = true, watch: Boolean = false, failures: Int = 0) =
        BackgroundSyncPlan.of(server, widget, watch, intervalMins = 2, failuresInARow = failures)

    @Test
    fun phoneIsOnlyWokenForAWatchAndLessThanTenTimesAnHour() {
        assertEquals(BackgroundSyncPlan(2, null), plan())
        assertEquals(BackgroundSyncPlan(2, 8), plan(watch = true))
        assertTrue(60 / plan(watch = true).wakingMins!! < 10)
        assertEquals(BackgroundSyncPlan(null, null), plan(widget = false))
        assertEquals(BackgroundSyncPlan(null, null), plan(server = false, watch = true))
    }

    @Test
    fun failuresSpaceOutTheNextReads() {
        assertEquals(listOf(5, 15, 30, 30), listOf(1, 2, 3, 9).map { plan(failures = it).whileAwakeMins })
        assertEquals(BackgroundSyncPlan(30, 30), plan(watch = true, failures = 4))
    }

    @Test
    fun aNewerServerDoesNotBreakAnOlderApp() {
        val raw = """
            {"snapshot": {"fetchedAt": 1, "syncState": "paused", "providers": [
              {"id": "xai-grok", "displayName": "Grok", "buckets": [{"id": "g", "windows": [
                {"id": "5h", "durationMins": 300, "usedPercent": 1, "remainingPercent": 99, "resetsAt": 1,
                 "secondsUntilReset": 1, "timeRemainingPercent": 1, "paceDeltaPercent": 1, "paceStatus": "boost"}]}]}
            ]}}
        """.trimIndent()
        val grok = DaemonApiClient().decodePayload(raw).snapshot.providers.single()
        assertEquals(ProviderKind.UNKNOWN, grok.kind)
        assertEquals("Grok", grok.shortName)
        assertEquals(PaceStatus.UNKNOWN, grok.window5h?.paceStatus)
    }
}
