package com.splittrip.server

import kotlin.test.Test
import kotlin.test.assertTrue

class ApplicationTest {
    @Test
    fun `version is semantic`() {
        assertTrue(Regex("""\d+\.\d+\.\d+""").matches(SERVER_VERSION))
    }
}
