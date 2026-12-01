package com.splittrip.server.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.splittrip.server.http.Limits
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date

/** BCrypt hashing (SPEC 7). Passwords are never logged nor returned. */
class PasswordHasher(private val cost: Int) {
    /** Only call with a password accepted by [Limits.isPassword] (BCrypt rejects more than 71 bytes). */
    fun hash(password: String): String = BCrypt.withDefaults().hashToString(cost, password.toCharArray())

    /**
     * True when [password] matches [hash]. A password longer than BCrypt accepts can never match: it is checked against
     * a dummy hash instead (same cost, so no timing difference) and rejected.
     */
    fun verify(password: String, hash: String): Boolean {
        if (!Limits.fitsBcrypt(password)) {
            verifyAgainstDummy()
            return false
        }
        return BCrypt.verifyer().verify(password.toCharArray(), hash.toCharArray()).verified
    }

    /** Spends the time of a real check when there is nothing to check (no user enumeration by timing). */
    fun verifyAgainstDummy() {
        BCrypt.verifyer().verify(DUMMY_PASSWORD.toCharArray(), dummyHash.toCharArray())
    }

    private val dummyHash: String by lazy { hash(DUMMY_PASSWORD) }

    private companion object {
        const val DUMMY_PASSWORD = "splittrip-dummy-password"
    }
}

/**
 * HS256 JWTs with a 7-day expiry, the user id as `sub` and the account's token version as `ver` (SPEC 7, D-026).
 * The verifier checks signature, algorithm, issuer and expiry; the version is checked against the database on each call.
 */
class JwtService(secret: String, private val clock: Clock) {
    private val algorithm = Algorithm.HMAC256(secret)

    val verifier: JWTVerifier = (JWT.require(algorithm).withIssuer(ISSUER) as JWTVerifier.BaseVerification).build(clock)

    fun issue(userId: String, tokenVersion: Int): String {
        val now = Instant.now(clock)
        return JWT.create()
            .withIssuer(ISSUER)
            .withSubject(userId)
            .withClaim(VERSION_CLAIM, tokenVersion)
            .withIssuedAt(Date.from(now))
            .withExpiresAt(Date.from(now.plus(VALIDITY)))
            .sign(algorithm)
    }

    companion object {
        const val ISSUER = "splittrip"
        const val VERSION_CLAIM = "ver"
        val VALIDITY: Duration = Duration.ofDays(7)
    }
}

/**
 * In-memory sliding-window limiter: at most [maxAttempts] per key within [window] (SPEC 7: 10 per 10 min).
 * Holds at most [maxKeys] keys; when full of live keys it refuses new ones (fail closed) instead of growing.
 */
class RateLimiter(
    private val clock: Clock,
    private val maxAttempts: Int = 10,
    private val window: Duration = Duration.ofMinutes(10),
    private val maxKeys: Int = 10_000,
) {
    private val attempts = HashMap<String, ArrayDeque<Instant>>()

    /** Records an attempt for [key]; returns false when the key is over the limit (the attempt is then refused). */
    @Synchronized
    fun tryAcquire(key: String): Boolean {
        val now = Instant.now(clock)
        val cutoff = now.minus(window)
        if (key !in attempts && attempts.size >= maxKeys) {
            attempts.entries.removeIf { (_, times) -> times.last() <= cutoff }
            if (attempts.size >= maxKeys) return false
        }
        val times = attempts.getOrPut(key) { ArrayDeque() }
        while (times.isNotEmpty() && times.first() <= cutoff) times.removeFirst()
        if (times.size >= maxAttempts) return false
        times.addLast(now)
        return true
    }

    /** Forgets the attempts of [key] (a successful login: only failed guesses count towards the limit). */
    @Synchronized
    fun reset(key: String) {
        attempts.remove(key)
    }
}
