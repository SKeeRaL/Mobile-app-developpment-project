package com.splittrip.server.db

import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/** Ordered schema migrations, applied on start; the applied version is recorded in `schema_version` (SPEC 5). */
object Migrations {

    private val all: List<List<String>> = listOf(
        // v1 — initial schema (SPEC 5). `participants.linked_at` records when a user account was linked (DECISIONS D-021).
        listOf(
            """
            CREATE TABLE users (
                id TEXT PRIMARY KEY,
                email TEXT NOT NULL UNIQUE,
                display_name TEXT NOT NULL,
                password_hash TEXT NOT NULL,
                locale TEXT NOT NULL DEFAULT 'system',
                created_at TEXT NOT NULL
            )
            """,
            """
            CREATE TABLE trips (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                base_currency TEXT NOT NULL,
                start_date TEXT,
                end_date TEXT,
                owner_user_id TEXT NOT NULL REFERENCES users(id),
                invite_code TEXT NOT NULL UNIQUE,
                archived INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL
            )
            """,
            "CREATE INDEX idx_trips_owner ON trips(owner_user_id)",
            """
            CREATE TABLE participants (
                id TEXT PRIMARY KEY,
                trip_id TEXT NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
                name TEXT NOT NULL,
                user_id TEXT REFERENCES users(id) ON DELETE SET NULL,
                linked_at TEXT,
                created_at TEXT NOT NULL,
                UNIQUE (trip_id, user_id)
            )
            """,
            "CREATE INDEX idx_participants_trip ON participants(trip_id)",
            "CREATE INDEX idx_participants_user ON participants(user_id)",
            """
            CREATE TABLE expenses (
                id TEXT PRIMARY KEY,
                trip_id TEXT NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
                title TEXT NOT NULL,
                category TEXT NOT NULL,
                amount_minor INTEGER NOT NULL,
                currency TEXT NOT NULL,
                rate TEXT NOT NULL,
                rate_source TEXT NOT NULL,
                base_amount_minor INTEGER NOT NULL,
                paid_by_participant_id TEXT NOT NULL REFERENCES participants(id),
                mode TEXT NOT NULL,
                spent_on TEXT NOT NULL,
                note TEXT,
                created_by_user_id TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
            """,
            "CREATE INDEX idx_expenses_trip ON expenses(trip_id)",
            """
            CREATE TABLE expense_splits (
                expense_id TEXT NOT NULL REFERENCES expenses(id) ON DELETE CASCADE,
                participant_id TEXT NOT NULL REFERENCES participants(id),
                input_value INTEGER,
                share_minor INTEGER NOT NULL,
                base_share_minor INTEGER NOT NULL,
                PRIMARY KEY (expense_id, participant_id)
            )
            """,
            "CREATE INDEX idx_expense_splits_participant ON expense_splits(participant_id)",
            """
            CREATE TABLE payments (
                id TEXT PRIMARY KEY,
                trip_id TEXT NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
                from_participant_id TEXT NOT NULL REFERENCES participants(id),
                to_participant_id TEXT NOT NULL REFERENCES participants(id),
                amount_minor INTEGER NOT NULL,
                note TEXT,
                created_by_user_id TEXT NOT NULL,
                created_at TEXT NOT NULL
            )
            """,
            "CREATE INDEX idx_payments_trip ON payments(trip_id)",
            """
            CREATE TABLE rate_cache (
                base TEXT NOT NULL,
                quote TEXT NOT NULL,
                rate TEXT NOT NULL,
                as_of TEXT NOT NULL,
                fetched_at TEXT NOT NULL,
                source TEXT NOT NULL,
                PRIMARY KEY (base, quote)
            )
            """,
        ),
        // v2 — token version: bumped on password change so older JWTs stop working (DECISIONS D-026).
        listOf("ALTER TABLE users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0"),
        // v3 — categories named by the users, refining OTHER (DECISIONS D-067).
        listOf("ALTER TABLE expenses ADD COLUMN custom_category TEXT"),
    )

    val latestVersion: Int get() = all.size

    /** Applies every migration newer than the recorded version, each in its own transaction. Returns the new version. */
    fun migrate(db: Database): Int {
        transaction(db) { exec("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)") }
        val current = transaction(db) {
            val maxVersion = SchemaVersionTable.version.max()
            SchemaVersionTable.select(maxVersion).firstOrNull()?.get(maxVersion) ?: 0
        }
        for (version in (current + 1)..all.size) {
            transaction(db) {
                all[version - 1].forEach { exec(it.trimIndent()) }
                SchemaVersionTable.insert { it[SchemaVersionTable.version] = version }
            }
        }
        return all.size
    }
}
