package com.splittrip.server

import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.HealthDto
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.core.api.UserDto
import com.splittrip.server.auth.JwtService
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthRoutesTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `health answers on both paths without auth`() = withServer(dir) { _, client ->
        for (path in listOf("/health", "/api/v1/health")) {
            val response = client.get(path)
            assertEquals(HttpStatusCode.OK, response.status)
            val health: HealthDto = response.body()
            assertEquals("ok", health.status)
            assertEquals(SERVER_VERSION, health.version)
        }
    }

    @Test
    fun `register returns a token that opens me`() = withServer(dir) { _, client ->
        val auth = client.register("  Alice@Example.COM ", name = "  Alice ")
        assertEquals("alice@example.com", auth.user.email)
        assertEquals("Alice", auth.user.displayName)
        assertEquals("system", auth.user.locale)
        val me = client.get("/api/v1/me") { bearerAuth(auth.token) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals(auth.user, me.body<UserDto>())
    }

    @Test
    fun `register rejects a duplicate email whatever its case`() = withServer(dir) { _, client ->
        client.register("bob@example.com")
        client.postJson("/api/v1/auth/register", RegisterRequest("BOB@example.com", "password-123", "Bob 2"))
            .assertError(HttpStatusCode.Conflict, "EMAIL_TAKEN")
    }

    @Test
    fun `register validates every field at once`() = withServer(dir) { _, client ->
        val error = client.postJson("/api/v1/auth/register", RegisterRequest("not-an-email", "short", "   "))
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("email", "password", "displayName"), error.error.fields?.keys)
        val tooLong = client.postJson("/api/v1/auth/register", RegisterRequest("long@example.com", "é".repeat(40), "Long"))
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("password"), tooLong.error.fields?.keys)
        val longName = client.postJson("/api/v1/auth/register", RegisterRequest("name@example.com", "password-123", "x".repeat(81)))
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("displayName"), longName.error.fields?.keys)
    }

    @Test
    fun `malformed or incomplete bodies are validation errors`() = withServer(dir) { _, client ->
        val broken = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("{not json")
        }
        broken.assertError(HttpStatusCode.BadRequest, "VALIDATION")
        val missing = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"a@b.co"}""")
        }
        missing.assertError(HttpStatusCode.BadRequest, "VALIDATION")
    }

    @Test
    fun `login succeeds with the right password only`() = withServer(dir) { _, client ->
        val registered = client.register("carol@example.com", password = "correct-horse")
        val ok = client.postJson("/api/v1/auth/login", LoginRequest("CAROL@example.com", "correct-horse"))
        assertEquals(HttpStatusCode.OK, ok.status)
        assertEquals(registered.user, ok.body<AuthResponse>().user)
        client.postJson("/api/v1/auth/login", LoginRequest("carol@example.com", "wrong-horse"))
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        client.postJson("/api/v1/auth/login", LoginRequest("nobody@example.com", "correct-horse"))
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
    }

    @Test
    fun `login is rate limited per address and email`() {
        val clock = MutableClock()
        withServer(dir, clock) { _, client ->
            client.register("dave@example.com", password = "dave-password")
            repeat(10) {
                client.postJson("/api/v1/auth/login", LoginRequest("dave@example.com", "nope-nope"))
                    .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
            }
            client.postJson("/api/v1/auth/login", LoginRequest("dave@example.com", "dave-password"))
                .assertError(HttpStatusCode.TooManyRequests, "RATE_LIMITED")
            client.postJson("/api/v1/auth/login", LoginRequest("other@example.com", "whatever-1"))
                .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

            clock.instant = clock.instant.plus(Duration.ofMinutes(10)).plusSeconds(1)
            val afterWindow = client.postJson("/api/v1/auth/login", LoginRequest("dave@example.com", "dave-password"))
            assertEquals(HttpStatusCode.OK, afterWindow.status)
        }
    }

    @Test
    fun `protected routes reject missing, forged, expired and garbage tokens`() = withServer(dir) { _, client ->
        val auth = client.register("eve@example.com")
        client.get("/api/v1/me").assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        client.get("/api/v1/me") { bearerAuth("garbage.token.value") }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val forged = JwtService("another-secret-another-secret-another-secret", Clock.systemUTC()).issue(auth.user.id)
        client.get("/api/v1/me") { bearerAuth(forged) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val eightDaysAgo = Clock.fixed(Instant.now().minus(Duration.ofDays(8)), java.time.ZoneOffset.UTC)
        val expired = JwtService(TEST_SECRET, eightDaysAgo).issue(auth.user.id)
        client.get("/api/v1/me") { bearerAuth(expired) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val unknownUser = JwtService(TEST_SECRET, Clock.systemUTC()).issue("00000000-0000-0000-0000-000000000000")
        client.get("/api/v1/me") { bearerAuth(unknownUser) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        client.get("/api/v1/me") { header(HttpHeaders.Authorization, "Basic dXNlcjpwYXNz") }
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
    }

    @Test
    fun `profile can be updated and is validated`() = withServer(dir) { _, client ->
        val auth = client.register("frank@example.com", name = "Frank")
        val updated = client.sendJson(HttpMethod.Patch, "/api/v1/me", UpdateMeRequest(displayName = " Frankie ", locale = "ko"), auth.token)
        assertEquals(HttpStatusCode.OK, updated.status)
        val user: UserDto = updated.body()
        assertEquals("Frankie", user.displayName)
        assertEquals("ko", user.locale)

        val nameOnly = client.sendJson(HttpMethod.Patch, "/api/v1/me", UpdateMeRequest(displayName = "F"), auth.token).body<UserDto>()
        assertEquals("ko", nameOnly.locale)

        val bad = client.sendJson(HttpMethod.Patch, "/api/v1/me", UpdateMeRequest(displayName = "", locale = "de"), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("displayName", "locale"), bad.error.fields?.keys)
        client.sendJson(HttpMethod.Patch, "/api/v1/me", UpdateMeRequest(locale = "fr"), null)
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
    }

    @Test
    fun `password change needs the current password`() = withServer(dir) { _, client ->
        val auth = client.register("grace@example.com", password = "old-password")
        val wrong = client.postJson("/api/v1/me/password", ChangePasswordRequest("not-it-at-all", "new-password"), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("currentPassword"), wrong.error.fields?.keys)
        client.postJson("/api/v1/me/password", ChangePasswordRequest("old-password", "short"), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")

        val ok = client.postJson("/api/v1/me/password", ChangePasswordRequest("old-password", "new-password"), auth.token)
        assertEquals(HttpStatusCode.NoContent, ok.status)
        client.postJson("/api/v1/auth/login", LoginRequest("grace@example.com", "old-password"))
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        assertEquals(HttpStatusCode.OK, client.postJson("/api/v1/auth/login", LoginRequest("grace@example.com", "new-password")).status)
    }

    @Test
    fun `account deletion needs the password and frees the email`() = withServer(dir) { _, client ->
        val auth = client.register("heidi@example.com", password = "heidi-password")
        client.sendJson(HttpMethod.Delete, "/api/v1/me", DeleteAccountRequest("wrong-password"), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")

        val deleted = client.sendJson(HttpMethod.Delete, "/api/v1/me", DeleteAccountRequest("heidi-password"), auth.token)
        assertEquals(HttpStatusCode.NoContent, deleted.status)
        client.get("/api/v1/me") { bearerAuth(auth.token) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        client.postJson("/api/v1/auth/login", LoginRequest("heidi@example.com", "heidi-password"))
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        val again = client.register("heidi@example.com")
        assertNotEquals(auth.user.id, again.user.id)
    }

    @Test
    fun `oversized bodies and unknown routes get error bodies`() = withServer(dir) { _, client ->
        val huge = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"a@b.co","password":"${"x".repeat(70_000)}","displayName":"A"}""")
        }
        huge.assertError(HttpStatusCode.PayloadTooLarge, "PAYLOAD_TOO_LARGE")
        client.get("/api/v1/does-not-exist").assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        val text = client.post("/api/v1/auth/login") {
            contentType(ContentType.Text.Plain)
            setBody("hello")
        }
        assertTrue(text.status.value in setOf(400, 415), "got ${text.status}")
    }
}
