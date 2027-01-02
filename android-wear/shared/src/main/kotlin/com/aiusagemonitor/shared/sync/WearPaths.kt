package com.aiusagemonitor.shared.sync

/** Wearable Data Layer contract between the phone and watch apps. */
object WearPaths {
    const val SNAPSHOT = "/ai_usage/snapshot"
    const val CONFIG = "/ai_usage/config"
    const val SYNC_REQUEST = "/ai_usage/sync"

    const val KEY_PAYLOAD_JSON = "payload_json"
    const val KEY_PUSHED_AT = "pushed_at"
    const val KEY_DAEMON_URL = "daemon_url"
    const val KEY_BEARER_TOKEN = "bearer_token"
    const val KEY_LANGUAGE = "language"
}
