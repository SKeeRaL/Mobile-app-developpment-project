package com.splittrip.server.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.nio.file.Path
import java.sql.Connection
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

object DatabaseFactory {
    /** Opens (creating if needed) the SQLite file with foreign keys on, WAL and immediate write transactions. */
    fun connect(file: Path): Database {
        val config = SQLiteConfig().apply {
            enforceForeignKeys(true)
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            setBusyTimeout(BUSY_TIMEOUT_MS)
            setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE)
        }
        val dataSource = SQLiteDataSource(config).apply { url = "jdbc:sqlite:${file.toAbsolutePath()}" }
        return Database.connect(
            datasource = dataSource,
            databaseConfig = DatabaseConfig { defaultIsolationLevel = Connection.TRANSACTION_SERIALIZABLE },
        )
    }

    private const val BUSY_TIMEOUT_MS = 5_000
}

/** Runs [block] in a database transaction on the IO dispatcher. */
suspend fun <T> Database.tx(block: JdbcTransaction.() -> T): T =
    withContext(Dispatchers.IO) { transaction(this@tx) { block() } }

/** Fixed-width ISO-8601 UTC timestamps (millisecond precision) so that text order equals time order. */
object Timestamps {
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun now(clock: Clock): String = format(Instant.now(clock))

    fun format(instant: Instant): String = FORMAT.format(instant)

    fun parse(text: String): Instant = Instant.from(FORMAT.parse(text))
}

fun newId(): String = UUID.randomUUID().toString()

private val ID_PATTERN = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

/** True for an id in the format produced by [newId] (lower-case UUID text). */
fun isId(value: String): Boolean = ID_PATTERN.matches(value)
