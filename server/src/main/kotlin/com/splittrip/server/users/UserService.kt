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
import com.splittrip.server.auth.LoginRateLimiter
import com.splittrip.server.auth.PasswordHasher
import com.splittrip.server.db.Timestamps
import com.splittrip.server.db.newId
import com.splittrip.server.db.tx
import com.splittrip.server.http.ApiException
import com.splittrip.server.http.Limits
import com.splittrip.server.http.validate
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.Database
import java.time.Clock

/** Registration, login and profile management (SPEC 6–7). */
class UserService(
    private val db: Database,
    private val hasher: PasswordHasher,
    private val jwt: JwtService,
    private val limiter: LoginRateLimiter,
    private val clock: Clock,
) {

    suspend fun register(request: RegisterRequest): AuthResponse {
        val email = normalizeEmail(request.email)
        val displayName = request.displayName.trim()
        validate {
            check(Limits.isEmail(email), "email", "Enter a valid email address")
            check(Limits.isPassword(request.password), "password", "Use at least ${Limits.PASSWORD_MIN} characters (72 bytes max)")
            check(Limits.isName(displayName), "displayName", "Enter a name of 1 to ${Limits.NAME_MAX} characters")
        }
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
        return AuthResponse(jwt.issue(user.id), user.toDto())
    }

    suspend fun login(request: LoginRequest, clientAddress: String): AuthResponse {
        val email = normalizeEmail(request.email)
        if (!limiter.tryAcquire("$clientAddress|$email")) throw ApiException.rateLimited()
        val user = db.tx { UserRepository.findByEmail(email) }
        if (user == null) {
            hasher.verifyAgainstDummy(request.password)
            throw wrongCredentials()
        }
        if (!hasher.verify(request.password, user.passwordHash)) throw wrongCredentials()
        return AuthResponse(jwt.issue(user.id), user.toDto())
    }

    suspend fun exists(userId: String): Boolean = db.tx { UserRepository.exists(userId) }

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

    /** A wrong current password is a 400 on the field, not a 401: the app treats 401 as "session expired". */
    suspend fun changePassword(userId: String, request: ChangePasswordRequest) {
        validate { check(Limits.isPassword(request.newPassword), "newPassword", "Use at least ${Limits.PASSWORD_MIN} characters (72 bytes max)") }
        val user = db.tx { UserRepository.findById(userId) } ?: throw ApiException.unauthorized()
        if (!hasher.verify(request.currentPassword, user.passwordHash)) {
            throw ApiException.validation("Current password is incorrect", mapOf("currentPassword" to "Incorrect password"))
        }
        val hash = hasher.hash(request.newPassword)
        db.tx { UserRepository.updatePasswordHash(userId, hash) }
    }

    suspend fun deleteAccount(userId: String, request: DeleteAccountRequest) {
        val user = db.tx { UserRepository.findById(userId) } ?: throw ApiException.unauthorized()
        if (!hasher.verify(request.password, user.passwordHash)) {
            throw ApiException.validation("Password is incorrect", mapOf("password" to "Incorrect password"))
        }
        db.tx { UserRepository.delete(userId) }
    }

    private fun normalizeEmail(raw: String) = raw.trim().lowercase()

    private fun emailTaken() = ApiException.conflict("EMAIL_TAKEN", "An account already uses this email")

    private fun wrongCredentials() = ApiException.unauthorized("Wrong email or password")
}
