package com.aiusagemonitor.shared

import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaBucket
import com.aiusagemonitor.shared.model.QuotaWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadlineWindowTest {
    private fun window(id: String, status: PaceStatus) =
        QuotaWindow(id, 300, 0.0, 100.0, 0L, 0L, 50.0, 0.0, status)

    private fun provider(vararg windows: QuotaWindow) =
        ProviderQuotaSnapshot("openai-codex", "Codex", buckets = listOf(QuotaBucket("codex", windows = windows.toList())))

    @Test
    fun spentWeekComesBeforeTheFiveHourQuota() {
        val spent = provider(window("5h", PaceStatus.OK), window("7d", PaceStatus.EXHAUSTED))
        assertEquals("7d", spent.headlineWindow?.id)
        assertEquals("5h", spent.secondaryWindow?.id)
    }

    @Test
    fun fiveHourQuotaComesFirstOtherwise() {
        val normal = provider(window("5h", PaceStatus.WARN), window("7d", PaceStatus.OK))
        assertEquals("5h", normal.headlineWindow?.id)
        assertEquals("7d", normal.secondaryWindow?.id)
        assertNull(provider(window("5h", PaceStatus.OK)).secondaryWindow)
    }

    @Test
    fun worstStatusLooksAtEveryQuota() {
        assertEquals(PaceStatus.CRITICAL, provider(window("5h", PaceStatus.OK), window("7d", PaceStatus.CRITICAL)).worstStatus)
        assertEquals(PaceStatus.EXHAUSTED, provider(window("5h", PaceStatus.EXHAUSTED), window("7d", PaceStatus.WARN)).worstStatus)
        assertEquals(PaceStatus.OK, provider(window("5h", PaceStatus.OK)).worstStatus)
    }

    @Test
    fun describesAQuotaWithoutRelyingOnColor() {
        val win = QuotaWindow("5h", 300, 90.0, 10.0, 14_340L, 0L, 80.0, -70.0, PaceStatus.CRITICAL)
        val prov = provider(win)
        assertEquals("Codex, 5 hours, 10% left, critical, resets in 3h59m", QuotaText.describe(prov, win, 0L, false, AppLanguage.EN))
        assertEquals("Codex, 5 hours, 10% left, old data, already reset", QuotaText.describe(prov, win, 20_000L, true, AppLanguage.EN))
        assertEquals("Codex, 5 horas, restam 10%, crítico, renova em 3h59m", QuotaText.describe(prov, win, 0L, false, AppLanguage.PT))
        assertEquals("Codex, 5 horas, restam 10%, dado antigo, já renovou", QuotaText.describe(prov, win, 20_000L, true, AppLanguage.PT))
    }

    @Test
    fun aLoneWeeklyQuotaIsNeverShownAsTheFiveHourOne() {
        val weekly = provider(window("7d", PaceStatus.OK))
        assertNull(weekly.window5h)
        assertEquals("7d", weekly.headlineWindow?.id)
        assertNull(weekly.secondaryWindow)
    }
}
