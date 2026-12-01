package com.splittrip.server

import com.splittrip.server.auth.RateLimiter
import com.splittrip.server.config.ServerConfig
import com.splittrip.server.db.DatabaseFactory
import com.splittrip.server.db.Migrations
import com.splittrip.server.db.SchemaVersionTable
import com.splittrip.server.db.Timestamps
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApplicationTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `version is semantic`() {
        assertTrue(Regex("""\d+\.\d+\.\d+""").matches(SERVER_VERSION))
    }

    @Test
    fun `config defaults and secret file`() {
        val config = ServerConfig.fromEnv(mapOf("DATA_DIR" to dir.toString()))
        assertEquals(8080, config.port)
        assertEquals(12, config.bcryptCost)
        assertFalse(config.seed)
        assertEquals(ServerConfig.DEFAULT_RATES_BASE_URL, config.ratesBaseUrl)
        val secretFile = dir.resolve(ServerConfig.SECRET_FILE)
        assertEquals(config.jwtSecret, Files.readString(secretFile))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(secretFile)))
        assertEquals(config.jwtSecret, ServerConfig.fromEnv(mapOf("DATA_DIR" to dir.toString())).jwtSecret, "secret is reused")
        assertFalse(config.toString().contains(config.jwtSecret), "toString never prints the secret")
    }

    @Test
    fun `config reads the environment and ignores invalid values`() {
        val env = mapOf(
            "DATA_DIR" to dir.toString(), "PORT" to "9090", "BCRYPT_COST" to "4", "SEED" to "TRUE",
            "JWT_SECRET" to "x".repeat(40), "RATES_BASE_URL" to "http://localhost:1/",
        )
        val config = ServerConfig.fromEnv(env)
        assertEquals(9090, config.port)
        assertEquals(4, config.bcryptCost)
        assertTrue(config.seed)
        assertEquals("x".repeat(40), config.jwtSecret)
        assertEquals("http://localhost:1/", config.ratesBaseUrl)
        val fallback = ServerConfig.fromEnv(mapOf("DATA_DIR" to dir.toString(), "PORT" to "70000", "BCRYPT_COST" to "99"))
        assertEquals(8080, fallback.port)
        assertEquals(12, fallback.bcryptCost)
        assertTrue(fallback.jwtSecret.length >= 32)
    }

    @Test
    fun `a too short JWT_SECRET stops the start instead of being ignored`() {
        assertFailsWith<IllegalArgumentException> { ServerConfig.fromEnv(mapOf("DATA_DIR" to dir.toString(), "JWT_SECRET" to "short")) }
    }

    @Test
    fun `rate limiter refuses past the limit, forgets after the window and never exceeds its key cap`() {
        val clock = MutableClock()
        val limiter = RateLimiter(clock, maxAttempts = 2, window = Duration.ofMinutes(10), maxKeys = 3)
        assertTrue(limiter.tryAcquire("a"))
        assertTrue(limiter.tryAcquire("a"))
        assertFalse(limiter.tryAcquire("a"))
        assertTrue(limiter.tryAcquire("b"))
        assertTrue(limiter.tryAcquire("c"))
        assertFalse(limiter.tryAcquire("d"), "full of live keys: new keys are refused")
        clock.instant = clock.instant.plus(Duration.ofMinutes(11))
        assertTrue(limiter.tryAcquire("d"), "expired keys are evicted to make room")
        assertTrue(limiter.tryAcquire("a"), "the window has passed")
    }

    @Test
    fun `migrations run once and are idempotent`() {
        val db = DatabaseFactory.connect(dir.resolve("m.db"))
        assertEquals(Migrations.latestVersion, Migrations.migrate(db))
        assertEquals(Migrations.latestVersion, Migrations.migrate(db))
        val versions = transaction(db) { SchemaVersionTable.selectAll().map { it[SchemaVersionTable.version] } }
        assertEquals((1..Migrations.latestVersion).toList(), versions)
    }

    @Test
    fun `timestamps are fixed width so text order is time order`() {
        val whole = Timestamps.now(Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC))
        val later = Timestamps.now(Clock.fixed(Instant.parse("2026-12-01T10:00:00.120Z"), ZoneOffset.UTC))
        assertEquals("2026-12-01T10:00:00.000Z", whole)
        assertEquals("2026-12-01T10:00:00.120Z", later)
        assertTrue(whole < later)
    }
}
