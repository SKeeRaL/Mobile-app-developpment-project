package com.splittrip.server.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date

/** BCrypt hashing (SPEC 7). Passwords are never logged nor returned. */
class PasswordHasher(private val cost: Int) {
    fun hash(password: String): String = BCrypt.withDefaults().hashToString(cost, password.toCharArray())

    fun verify(password: String, hash: String): Boolean =
        BCrypt.verifyer().verify(password.toCharArray(), hash.toCharArray()).verified

    /** Spends the same time as a real check when the account does not exist (no user enumeration by timing). */
    fun verifyAgainstDummy(password: String) {
        verify(password, dummyHash)
    }

    private val dummyHash: String by lazy { hash("splittrip-dummy-password") }
}

/** HS256 JWTs with a 7-day expiry and the user id as `sub` (SPEC 7). */
class JwtService(secret: String, private val clock: Clock) {
    private val algorithm = Algorithm.HMAC256(secret)

    val verifier: JWTVerifier = (JWT.require(algorithm).withIssuer(ISSUER) as JWTVerifier.BaseVerification).build(clock)

    fun issue(userId: String): String {
        val now = Instant.now(clock)
        return JWT.create()
            .withIssuer(ISSUER)
            .withSubject(userId)
            .withIssuedAt(Date.from(now))
            .withExpiresAt(Date.from(now.plus(VALIDITY)))
            .sign(algorithm)
    }

    companion object {
        const val ISSUER = "splittrip"
        val VALIDITY: Duration = Duration.ofDays(7)
    }
}

/** In-memory sliding-window limiter: at most [maxAttempts] per key within [window] (SPEC 7: 10 per 10 min). */
class LoginRateLimiter(
    private val clock: Clock,
    private val maxAttempts: Int = 10,
    private val window: Duration = Duration.ofMinutes(10),
) {
    private val attempts = HashMap<String, ArrayDeque<Instant>>()

    /** Records an attempt for [key]; returns false when the key is over the limit (the attempt is then refused). */
    @Synchronized
    fun tryAcquire(key: String): Boolean {
        val now = Instant.now(clock)
        val cutoff = now.minus(window)
        if (attempts.size > MAX_KEYS) attempts.entries.removeIf { (_, times) -> times.last() <= cutoff }
        val times = attempts.getOrPut(key) { ArrayDeque() }
        while (times.isNotEmpty() && times.first() <= cutoff) times.removeFirst()
        if (times.size >= maxAttempts) return false
        times.addLast(now)
        return true
    }

    private companion object {
        const val MAX_KEYS = 10_000
    }
}
