package com.splittrip.server.users

import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.SUPPORTED_LOCALES
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.core.api.UserDto
import com.splittrip.server.auth.JwtService
import com.splittrip.server.auth.PasswordHasher
import com.splittrip.server.auth.RateLimiter
import com.splittrip.server.db.Timestamps
import com.splittrip.server.db.newId
import com.splittrip.server.db.tx
import com.splittrip.server.http.ApiException
import com.splittrip.server.http.Limits
import com.splittrip.server.http.validate
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.Database
import java.time.Clock

/** The limiters guarding password checks and account creation (SPEC 7, DECISIONS D-023/D-026). */
class AuthLimiters(
    /** Login attempts per (remote address, email). */
    val login: RateLimiter,
    /** Registrations per remote address (each one costs a BCrypt hash). */
    val register: RateLimiter,
    /** Current-password checks per user (password change, account deletion). */
    val passwordCheck: RateLimiter,
) {
    constructor(clock: Clock) : this(RateLimiter(clock), RateLimiter(clock, maxAttempts = 20), RateLimiter(clock))
}

/** Registration, login and profile management (SPEC 6–7). */
class UserService(
    private val db: Database,
    private val hasher: PasswordHasher,
    private val jwt: JwtService,
    private val limiters: AuthLimiters,
    private val clock: Clock,
) {

    suspend fun register(request: RegisterRequest, clientAddress: String): AuthResponse {
        val email = normalizeEmail(request.email)
        val displayName = request.displayName.trim()
        validate {
            check(Limits.isEmail(email), "email", "Enter a valid email address")
            check(Limits.isPassword(request.password), "password", "Use 8 to ${Limits.PASSWORD_MAX_BYTES} characters")
            check(Limits.isName(displayName), "displayName", "Enter a name of 1 to ${Limits.NAME_MAX} characters")
        }
        if (!limiters.register.tryAcquire(clientAddress)) throw ApiException.rateLimited()
        val user = UserRecord(
            id = newId(),
            email = email,
            displayName = displayName,
            passwordHash = hasher.hash(request.password),
            locale = "system",
            createdAt = Timestamps.now(clock),
        )
        try {
            db.tx {
                if (UserRepository.findByEmail(email) != null) throw emailTaken()
                UserRepository.insert(user)
            }
        } catch (e: ExposedSQLException) {
            // Two concurrent registrations with the same email: the UNIQUE constraint wins.
            if (db.tx { UserRepository.findByEmail(email) } != null) throw emailTaken() else throw e
        }
        return AuthResponse(jwt.issue(user.id, user.tokenVersion), user.toDto())
    }

    suspend fun login(request: LoginRequest, clientAddress: String): AuthResponse {
        val email = normalizeEmail(request.email)
        if (!Limits.isEmail(email)) {
            // Cannot be an account: answer like a wrong password, without taking a limiter slot.
            hasher.verifyAgainstDummy()
            throw wrongCredentials()
        }
        val limiterKey = "$clientAddress|$email"
        if (!limiters.login.tryAcquire(limiterKey)) throw ApiException.rateLimited()
        val user = db.tx { UserRepository.findByEmail(email) }
        if (user == null) {
            hasher.verifyAgainstDummy()
            throw wrongCredentials()
        }
        if (!hasher.verify(request.password, user.passwordHash)) throw wrongCredentials()
        // Logging in and out repeatedly (a demo rehearsal from one emulator) must not lock the account out.
        limiters.login.reset(limiterKey)
        return AuthResponse(jwt.issue(user.id, user.tokenVersion), user.toDto())
    }

    /** A token is valid only for an existing account and the account's current token version. */
    suspend fun isTokenCurrent(userId: String, tokenVersion: Int): Boolean =
        db.tx { UserRepository.tokenVersion(userId) } == tokenVersion

    suspend fun me(userId: String): UserDto = db.tx { UserRepository.findById(userId) }?.toDto() ?: throw ApiException.unauthorized()

    suspend fun updateMe(userId: String, request: UpdateMeRequest): UserDto {
        val displayName = request.displayName?.trim()
        validate {
            if (displayName != null) check(Limits.isName(displayName), "displayName", "Enter a name of 1 to ${Limits.NAME_MAX} characters")
            if (request.locale != null) check(request.locale in SUPPORTED_LOCALES, "locale", "Use one of ${SUPPORTED_LOCALES.joinToString()}")
        }
        return db.tx {
            UserRepository.updateProfile(userId, displayName, request.locale)
            UserRepository.findById(userId)
        }?.toDto() ?: throw ApiException.unauthorized()
    }

    /**
     * Changes the password and invalidates every token issued before; the caller gets a fresh token back.
     * A wrong current password is a 400 on the field, not a 401: the app treats 401 as "session expired".
     */
    suspend fun changePassword(userId: String, request: ChangePasswordRequest): AuthResponse {
        validate { check(Limits.isPassword(request.newPassword), "newPassword", "Use 8 to ${Limits.PASSWORD_MAX_BYTES} characters") }
        val user = checkCurrentPassword(userId, request.currentPassword, "currentPassword")
        val hash = hasher.hash(request.newPassword)
        val newVersion = user.tokenVersion + 1
        db.tx { UserRepository.updatePasswordHash(userId, hash, newVersion) }
        return AuthResponse(jwt.issue(userId, newVersion), user.toDto())
    }

    suspend fun deleteAccount(userId: String, request: DeleteAccountRequest) {
        checkCurrentPassword(userId, request.password, "password")
        db.tx { UserRepository.delete(userId) }
    }

    private suspend fun checkCurrentPassword(userId: String, password: String, field: String): UserRecord {
        if (!limiters.passwordCheck.tryAcquire(userId)) throw ApiException.rateLimited()
        val user = db.tx { UserRepository.findById(userId) } ?: throw ApiException.unauthorized()
        if (!hasher.verify(password, user.passwordHash)) {
            throw ApiException.validation("Password is incorrect", mapOf(field to "Incorrect password"))
        }
        return user
    }

    private fun normalizeEmail(raw: String) = raw.trim().lowercase()

    private fun emailTaken() = ApiException.conflict("EMAIL_TAKEN", "An account already uses this email")

    private fun wrongCredentials() = ApiException.unauthorized("Wrong email or password")
}
