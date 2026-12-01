package com.splittrip.server.users

import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.server.auth.currentUserId
import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/** Public routes: `POST /auth/register`, `POST /auth/login`. */
fun Route.authRoutes(users: UserService) {
    route("/auth") {
        post("/register") {
            call.respond(HttpStatusCode.Created, users.register(call.receive<RegisterRequest>()))
        }
        post("/login") {
            call.respond(users.login(call.receive<LoginRequest>(), call.request.origin.remoteAddress))
        }
    }
}

/** Authenticated profile routes under `/me`. */
fun Route.meRoutes(users: UserService) {
    route("/me") {
        get { call.respond(users.me(call.currentUserId())) }
        patch { call.respond(users.updateMe(call.currentUserId(), call.receive<UpdateMeRequest>())) }
        post("/password") {
            users.changePassword(call.currentUserId(), call.receive<ChangePasswordRequest>())
            call.respond(HttpStatusCode.NoContent)
        }
        delete {
            users.deleteAccount(call.currentUserId(), call.receive<DeleteAccountRequest>())
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
