package com.splittrip.server.db

import org.jetbrains.exposed.v1.core.Table

// Exposed mappings of the schema created by [Migrations] (SPEC 5). The DDL lives in the migrations; these objects only
// describe the columns for type-safe queries. Ids are UUID text, timestamps ISO-8601 UTC text, money INTEGER minor units.

object SchemaVersionTable : Table("schema_version") {
    val version = integer("version")
}

object UsersTable : Table("users") {
    val id = text("id")
    val email = text("email")
    val displayName = text("display_name")
    val passwordHash = text("password_hash")
    val locale = text("locale")
    val createdAt = text("created_at")
    val tokenVersion = integer("token_version")
    override val primaryKey = PrimaryKey(id)
}

object TripsTable : Table("trips") {
    val id = text("id")
    val name = text("name")
    val baseCurrency = text("base_currency")
    val startDate = text("start_date").nullable()
    val endDate = text("end_date").nullable()
    val ownerUserId = text("owner_user_id")
    val inviteCode = text("invite_code")
    val archived = bool("archived")
    val createdAt = text("created_at")
    override val primaryKey = PrimaryKey(id)
}

object ParticipantsTable : Table("participants") {
    /** SQLite's implicit rowid: insertion order (participants created in one request share a timestamp). */
    val seq = long("rowid").databaseGenerated()
    val id = text("id")
    val tripId = text("trip_id")
    val name = text("name")
    val userId = text("user_id").nullable()
    val linkedAt = text("linked_at").nullable()
    val createdAt = text("created_at")
    override val primaryKey = PrimaryKey(id)
}

object ExpensesTable : Table("expenses") {
    val id = text("id")
    val tripId = text("trip_id")
    val title = text("title")
    val category = text("category")
    val amountMinor = long("amount_minor")
    val currency = text("currency")
    val rate = text("rate")
    val rateSource = text("rate_source")
    val baseAmountMinor = long("base_amount_minor")
    val paidByParticipantId = text("paid_by_participant_id")
    val mode = text("mode")
    val spentOn = text("spent_on")
    val note = text("note").nullable()
    val customCategory = text("custom_category").nullable()
    val createdByUserId = text("created_by_user_id")
    val createdAt = text("created_at")
    val updatedAt = text("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object ExpenseSplitsTable : Table("expense_splits") {
    val expenseId = text("expense_id")
    val participantId = text("participant_id")
    val inputValue = long("input_value").nullable()
    val shareMinor = long("share_minor")
    val baseShareMinor = long("base_share_minor")
    override val primaryKey = PrimaryKey(expenseId, participantId)
}

object PaymentsTable : Table("payments") {
    val id = text("id")
    val tripId = text("trip_id")
    val fromParticipantId = text("from_participant_id")
    val toParticipantId = text("to_participant_id")
    val amountMinor = long("amount_minor")
    val note = text("note").nullable()
    val createdByUserId = text("created_by_user_id")
    val createdAt = text("created_at")
    override val primaryKey = PrimaryKey(id)
}

object RateCacheTable : Table("rate_cache") {
    val base = text("base")
    val quote = text("quote")
    val rate = text("rate")
    val asOf = text("as_of")
    val fetchedAt = text("fetched_at")
    val rateSource = text("source")
    override val primaryKey = PrimaryKey(base, quote)
}
