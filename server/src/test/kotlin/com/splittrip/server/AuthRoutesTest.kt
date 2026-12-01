package com.splittrip.server

import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.HealthDto
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.core.api.UserDto
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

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
        for (spoofed in listOf("Bob‮evil", "Two lines", "Zero​width", "Tab\tname")) {
            client.postJson("/api/v1/auth/register", RegisterRequest("spoof@example.com", "password-123", spoofed))
                .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        }
        assertEquals("😀".repeat(80), client.register("emoji@example.com", name = "😀".repeat(80)).user.displayName)
    }

    @Test
    fun `passwords are limited to the 71 bytes bcrypt really uses`() = withServer(dir) { _, client ->
        client.register("max@example.com", password = "a".repeat(71))
        val tooLong = client.postJson("/api/v1/auth/register", RegisterRequest("over@example.com", "a".repeat(72), "Over"))
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("password"), tooLong.error.fields?.keys)
        assertEquals(HttpStatusCode.OK, client.postJson("/api/v1/auth/login", LoginRequest("max@example.com", "a".repeat(71))).status)
        client.postJson("/api/v1/auth/login", LoginRequest("max@example.com", "a".repeat(200)))
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
    }

    @Test
    fun `concurrent registrations with one email give one account`() = withServer(dir) { _, client ->
        val statuses = coroutineScope {
            List(4) { async { client.postJson("/api/v1/auth/register", RegisterRequest("race@example.com", "password-123", "Racer")).status } }
                .awaitAll()
        }
        assertEquals(1, statuses.count { it == HttpStatusCode.Created }, "$statuses")
        assertEquals(3, statuses.count { it == HttpStatusCode.Conflict }, "$statuses")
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
        val missingBody = missing.assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("password", "displayName"), missingBody.error.fields?.keys)
        assertFalse(missingBody.error.message.contains("com.splittrip"), "no class names leak: ${missingBody.error.message}")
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
            client.postJson("/api/v1/auth/login", LoginRequest("  Dave@EXAMPLE.com ", "dave-password"))
                .assertError(HttpStatusCode.TooManyRequests, "RATE_LIMITED")
            client.postJson("/api/v1/auth/login", LoginRequest("other@example.com", "whatever-1"))
                .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
            repeat(20) {
                client.postJson("/api/v1/auth/login", LoginRequest("x".repeat(300), "whatever-1"))
                    .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
            }

            clock.instant = clock.instant.plus(Duration.ofMinutes(10)).plusSeconds(1)
            val afterWindow = client.postJson("/api/v1/auth/login", LoginRequest("dave@example.com", "dave-password"))
            assertEquals(HttpStatusCode.OK, afterWindow.status)
        }
    }

    @Test
    fun `successful logins do not use up the login limit`() = withServer(dir) { _, client ->
        client.register("erin@example.com", password = "erin-password")
        repeat(15) {
            assertEquals(HttpStatusCode.OK, client.postJson("/api/v1/auth/login", LoginRequest("erin@example.com", "erin-password")).status)
        }
        // A success forgets earlier failures too; ten new failures in a row are still refused after that.
        repeat(10) {
            client.postJson("/api/v1/auth/login", LoginRequest("erin@example.com", "wrong-password"))
                .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        }
        client.postJson("/api/v1/auth/login", LoginRequest("erin@example.com", "erin-password"))
            .assertError(HttpStatusCode.TooManyRequests, "RATE_LIMITED")
    }

    @Test
    fun `protected routes reject missing, forged, expired and garbage tokens`() = withServer(dir) { _, client ->
        val auth = client.register("eve@example.com")
        client.get("/api/v1/me").assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        client.get("/api/v1/me") { bearerAuth("garbage.token.value") }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val forged = JwtService("another-secret-another-secret-another-secret", Clock.systemUTC()).issue(auth.user.id, 0)
        client.get("/api/v1/me") { bearerAuth(forged) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val eightDaysAgo = Clock.fixed(Instant.now().minus(Duration.ofDays(8)), java.time.ZoneOffset.UTC)
        val expired = JwtService(TEST_SECRET, eightDaysAgo).issue(auth.user.id, 0)
        client.get("/api/v1/me") { bearerAuth(expired) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val unknownUser = JwtService(TEST_SECRET, Clock.systemUTC()).issue("00000000-0000-0000-0000-000000000000", 0)
        client.get("/api/v1/me") { bearerAuth(unknownUser) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")

        val hmac = Algorithm.HMAC256(TEST_SECRET)
        val inAWeek = Date.from(Instant.now().plus(Duration.ofDays(1)))
        val wrongIssuer = JWT.create().withIssuer("someone-else").withSubject(auth.user.id).withClaim("ver", 0).withExpiresAt(inAWeek).sign(hmac)
        val noSubject = JWT.create().withIssuer(JwtService.ISSUER).withClaim("ver", 0).withExpiresAt(inAWeek).sign(hmac)
        val noVersion = JWT.create().withIssuer(JwtService.ISSUER).withSubject(auth.user.id).withExpiresAt(inAWeek).sign(hmac)
        val unsigned = JWT.create().withIssuer(JwtService.ISSUER).withSubject(auth.user.id).withClaim("ver", 0).withExpiresAt(inAWeek)
            .sign(Algorithm.none())
        for (token in listOf(wrongIssuer, noSubject, noVersion, unsigned)) {
            client.get("/api/v1/me") { bearerAuth(token) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        }
        val valid = JWT.create().withIssuer(JwtService.ISSUER).withSubject(auth.user.id).withClaim("ver", 0).withExpiresAt(inAWeek).sign(hmac)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/me") { bearerAuth(valid) }.status, "control: a well-formed token works")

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
        assertEquals(HttpStatusCode.OK, ok.status)
        val fresh: AuthResponse = ok.body()
        client.get("/api/v1/me") { bearerAuth(auth.token) }.assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/me") { bearerAuth(fresh.token) }.status)
        client.postJson("/api/v1/auth/login", LoginRequest("grace@example.com", "old-password"))
            .assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        assertEquals(HttpStatusCode.OK, client.postJson("/api/v1/auth/login", LoginRequest("grace@example.com", "new-password")).status)
    }

    @Test
    fun `current-password checks are rate limited per user`() = withServer(dir) { _, client ->
        val auth = client.register("ivan@example.com", password = "ivan-password")
        repeat(10) {
            client.postJson("/api/v1/me/password", ChangePasswordRequest("guess-$it-guess", "new-password"), auth.token)
                .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        }
        client.sendJson(HttpMethod.Delete, "/api/v1/me", DeleteAccountRequest("ivan-password"), auth.token)
            .assertError(HttpStatusCode.TooManyRequests, "RATE_LIMITED")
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
        client.post("/api/v1/auth/login") {
            contentType(ContentType.Text.Plain)
            setBody("hello")
        }.assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.get("/api/v1/auth/login").assertError(HttpStatusCode.NotFound, "NOT_FOUND")
    }
}
