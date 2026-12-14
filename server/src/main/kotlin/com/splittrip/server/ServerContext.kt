package com.splittrip.server

import com.splittrip.server.auth.JwtService
import com.splittrip.server.auth.PasswordHasher
import com.splittrip.server.config.ServerConfig
import com.splittrip.server.db.DatabaseFactory
import com.splittrip.server.db.Migrations
import com.splittrip.server.expenses.ExpenseService
import com.splittrip.server.export.ExportService
import com.splittrip.server.ledger.LedgerService
import com.splittrip.server.payments.PaymentService
import com.splittrip.server.rates.ExchangeRateSource
import com.splittrip.server.rates.OpenErApiSource
import com.splittrip.server.rates.RateService
import com.splittrip.server.trips.TripService
import com.splittrip.server.users.AuthLimiters
import com.splittrip.server.users.UserService
import org.jetbrains.exposed.v1.jdbc.Database
import java.time.Clock

/** Manual dependency wiring of the server (one place, no DI framework). */
class ServerContext(
    val config: ServerConfig,
    val db: Database,
    val clock: Clock,
    rateSource: ExchangeRateSource,
) {
    val passwordHasher = PasswordHasher(config.bcryptCost)
    val jwt = JwtService(config.jwtSecret, clock)
    val users = UserService(db, passwordHasher, jwt, AuthLimiters(clock), clock)
    val trips = TripService(db, clock)
    val rates = RateService(db, rateSource, clock)
    val expenses = ExpenseService(db, rates, clock)
    val payments = PaymentService(db, clock)
    val ledger = LedgerService(db)
    val export = ExportService(db)

    companion object {
        /** Opens the database in `config.dataDir`, applies migrations and wires the services. */
        fun create(
            config: ServerConfig,
            clock: Clock = Clock.systemUTC(),
            rateSource: ExchangeRateSource = OpenErApiSource(config.ratesBaseUrl),
        ): ServerContext {
            val db = DatabaseFactory.connect(config.databaseFile)
            Migrations.migrate(db)
            return ServerContext(config, db, clock, rateSource)
        }
    }
}
