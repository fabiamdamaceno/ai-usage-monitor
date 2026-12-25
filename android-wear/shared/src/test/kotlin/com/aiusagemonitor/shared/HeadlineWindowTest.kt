package com.aiusagemonitor.shared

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
    fun aLoneWeeklyQuotaIsNeverShownAsTheFiveHourOne() {
        val weekly = provider(window("7d", PaceStatus.OK))
        assertNull(weekly.window5h)
        assertEquals("7d", weekly.headlineWindow?.id)
        assertNull(weekly.secondaryWindow)
    }
}
