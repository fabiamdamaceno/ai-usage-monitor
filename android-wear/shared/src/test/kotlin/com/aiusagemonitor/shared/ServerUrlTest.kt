package com.aiusagemonitor.shared

import com.aiusagemonitor.shared.network.ServerUrlError
import com.aiusagemonitor.shared.network.normalizeServerUrl
import com.aiusagemonitor.shared.network.serverUrlError
import com.aiusagemonitor.shared.network.serverUrlProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {
    @Test
    fun acceptsHttpsAndUsbTunnelOnly() {
        assertNull(serverUrlProblem("https://pi.example.ts.net/"))
        assertNull(serverUrlProblem(" http://127.0.0.1:8787 "))
        for (bad in listOf("", "pi.example.ts.net", "http://192.0.2.10:8787", "http://127.0.0.1@example.com", "ftp://x.com")) {
            assertNotNull(bad, serverUrlProblem(bad))
        }
        assertEquals(ServerUrlError.EMPTY, serverUrlError(""))
        assertEquals(ServerUrlError.INVALID, serverUrlError("pi.example.ts.net"))
        assertEquals(ServerUrlError.INSECURE_HTTP, serverUrlError("http://192.0.2.10:8787"))
    }

    @Test
    fun normalizesSpacesAndTrailingSlash() {
        assertEquals("https://pi.example.ts.net", normalizeServerUrl(" https://pi.example.ts.net/ "))
    }
}
