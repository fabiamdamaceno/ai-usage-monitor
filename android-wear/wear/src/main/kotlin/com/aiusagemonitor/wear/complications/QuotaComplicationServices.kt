package com.aiusagemonitor.wear.complications

import com.aiusagemonitor.shared.model.ProviderKind

class Codex5hComplicationService : BaseQuotaComplicationService() {
    override val targetKind: ProviderKind = ProviderKind.CODEX
    override val targetWindowId: String = "5h"
}

class Codex7dComplicationService : BaseQuotaComplicationService() {
    override val targetKind: ProviderKind = ProviderKind.CODEX
    override val targetWindowId: String = "7d"
}

class Gemini5hComplicationService : BaseQuotaComplicationService() {
    override val targetKind: ProviderKind = ProviderKind.GEMINI
    override val targetWindowId: String = "5h"
}

class Gemini7dComplicationService : BaseQuotaComplicationService() {
    override val targetKind: ProviderKind = ProviderKind.GEMINI
    override val targetWindowId: String = "7d"
}

class Claude5hComplicationService : BaseQuotaComplicationService() {
    override val targetKind: ProviderKind = ProviderKind.CLAUDE
    override val targetWindowId: String = "5h"
}

class Claude7dComplicationService : BaseQuotaComplicationService() {
    override val targetKind: ProviderKind = ProviderKind.CLAUDE
    override val targetWindowId: String = "7d"
}
