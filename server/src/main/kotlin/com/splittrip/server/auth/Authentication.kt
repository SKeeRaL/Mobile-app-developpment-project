package com.splittrip.server.auth

import com.splittrip.server.http.ApiException
import com.splittrip.server.http.respondError
import com.splittrip.server.users.UserService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal

/** The authenticated caller. */
data class UserPrincipal(val userId: String)

const val AUTH_JWT = "jwt"

/** Bearer JWT authentication; a token whose user no longer exists is rejected like an invalid one. */
fun Application.installAuthentication(jwtService: JwtService, users: UserService) {
    install(Authentication) {
        jwt(AUTH_JWT) {
            verifier(jwtService.verifier)
            validate { credential ->
                val userId = credential.payload.subject
                if (userId != null && users.exists(userId)) UserPrincipal(userId) else null
            }
            challenge { _, _ ->
                call.respondError(HttpStatusCode.Unauthorized, "UNAUTHORIZED", "Missing, invalid or expired token")
            }
        }
    }
}

fun ApplicationCall.currentUserId(): String = principal<UserPrincipal>()?.userId ?: throw ApiException.unauthorized()
