package com.splittrip.server.users

import com.splittrip.core.api.UserDto
import com.splittrip.server.db.ParticipantsTable
import com.splittrip.server.db.TripsTable
import com.splittrip.server.db.UsersTable
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

data class UserRecord(
    val id: String,
    val email: String,
    val displayName: String,
    val passwordHash: String,
    val locale: String,
    val createdAt: String,
    val tokenVersion: Int = 0,
) {
    fun toDto() = UserDto(id = id, email = email, displayName = displayName, locale = locale, createdAt = createdAt)
}

/** User persistence. Every function must run inside a transaction. */
object UserRepository {

    fun insert(user: UserRecord) {
        UsersTable.insert {
            it[id] = user.id
            it[email] = user.email
            it[displayName] = user.displayName
            it[passwordHash] = user.passwordHash
            it[locale] = user.locale
            it[createdAt] = user.createdAt
        }
    }

    fun findById(userId: String): UserRecord? =
        UsersTable.selectAll().where { UsersTable.id eq userId }.firstOrNull()?.toUser()

    fun findByEmail(email: String): UserRecord? =
        UsersTable.selectAll().where { UsersTable.email eq email }.firstOrNull()?.toUser()

    /** The current token version of [userId], or `null` if the account does not exist. */
    fun tokenVersion(userId: String): Int? =
        UsersTable.select(UsersTable.tokenVersion).where { UsersTable.id eq userId }.firstOrNull()?.get(UsersTable.tokenVersion)

    fun updateProfile(userId: String, displayName: String?, locale: String?) {
        if (displayName == null && locale == null) return
        UsersTable.update({ UsersTable.id eq userId }) { row ->
            displayName?.let { row[UsersTable.displayName] = it }
            locale?.let { row[UsersTable.locale] = it }
        }
    }

    /** Stores the new hash and bumps the token version (every JWT issued before becomes invalid). */
    fun updatePasswordHash(userId: String, hash: String, newTokenVersion: Int) {
        UsersTable.update({ UsersTable.id eq userId }) {
            it[passwordHash] = hash
            it[tokenVersion] = newTokenVersion
        }
    }

    /**
     * Deletes an account (SPEC 5): each trip the user owns goes to the earliest-linked other member, or is deleted
     * with everything under it when there is none; the user's participants are unlinked (names kept).
     */
    fun delete(userId: String) {
        val ownedTrips = TripsTable.select(TripsTable.id).where { TripsTable.ownerUserId eq userId }.map { it[TripsTable.id] }
        for (tripId in ownedTrips) {
            val heir = ParticipantsTable.select(ParticipantsTable.userId)
                .where { (ParticipantsTable.tripId eq tripId) and ParticipantsTable.userId.isNotNull() and (ParticipantsTable.userId neq userId) }
                .orderBy(ParticipantsTable.linkedAt to SortOrder.ASC_NULLS_LAST, ParticipantsTable.id to SortOrder.ASC)
                .limit(1)
                .firstOrNull()
                ?.get(ParticipantsTable.userId)
            if (heir != null) {
                TripsTable.update({ TripsTable.id eq tripId }) { it[ownerUserId] = heir }
            } else {
                TripsTable.deleteWhere { TripsTable.id eq tripId }
            }
        }
        ParticipantsTable.update({ ParticipantsTable.userId eq userId }) {
            it[ParticipantsTable.userId] = null
            it[linkedAt] = null
        }
        UsersTable.deleteWhere { UsersTable.id eq userId }
    }

    private fun ResultRow.toUser() = UserRecord(
        id = this[UsersTable.id],
        email = this[UsersTable.email],
        displayName = this[UsersTable.displayName],
        passwordHash = this[UsersTable.passwordHash],
        locale = this[UsersTable.locale],
        createdAt = this[UsersTable.createdAt],
        tokenVersion = this[UsersTable.tokenVersion],
    )
}
