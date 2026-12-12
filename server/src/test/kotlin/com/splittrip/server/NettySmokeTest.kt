package com.splittrip.server

import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.HealthDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** Starts the real Netty engine on a free port and calls `/health` over a socket. */
class NettySmokeTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `netty serves health`() = runBlocking {
        val context = ServerContext.create(testConfig(dir))
        val server = embeddedServer(Netty, port = 0) { splitTripModule(context) }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            HttpClient(OkHttp) { install(ContentNegotiation) { json(ApiJson) } }.use { client ->
                val health: HealthDto = client.get("http://127.0.0.1:$port/health").body()
                assertEquals("ok", health.status)
            }
        } finally {
            server.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        }
    }
}
