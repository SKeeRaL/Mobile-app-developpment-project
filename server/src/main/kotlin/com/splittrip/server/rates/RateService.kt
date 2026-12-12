package com.splittrip.server.rates

import com.splittrip.core.Currency
import com.splittrip.core.RateConverter
import com.splittrip.core.RateSource
import com.splittrip.core.api.RatesDto
import com.splittrip.server.db.RateCacheTable
import com.splittrip.server.db.Timestamps
import com.splittrip.server.db.tx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.slf4j.LoggerFactory
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** The canonical form of a rate: no trailing zeros, never a negative scale (`1500.00` → `1500`, `0.50` → `0.5`). */
fun BigDecimal.normalizedRate(): BigDecimal {
    val stripped = stripTrailingZeros()
    return stripped.setScale(maxOf(0, stripped.scale()))
}

/** A rate ready to snapshot on an expense: units of the base currency per 1 unit of the expense currency (SPEC 4.4). */
data class Quote(val rate: BigDecimal, val source: RateSource)

/**
 * Exchange rates with cache and fallback (SPEC 8): a table younger than [ttl] is served as LIVE; when it is older the
 * live source is asked again; if that fails the last cached table (memory or `rate_cache`, any age) is served as CACHE,
 * and without any cache the bundled [FallbackRates] as FALLBACK. After a failure the live source is left alone for
 * [retryAfterFailure] so that a dead provider does not slow every request down.
 */
class RateService(
    private val db: Database,
    private val source: ExchangeRateSource,
    private val clock: Clock,
    private val ttl: Duration = Duration.ofHours(6),
    private val retryAfterFailure: Duration = Duration.ofMinutes(5),
) {
    private class Cached(val table: RateTable, val fetchedAt: Instant)

    private val mutex = Mutex()
    private var cached: Cached? = null
    private var cacheLoaded = false
    private var lastFailure: Instant? = null

    /** The current table and how fresh it is. */
    suspend fun table(): Pair<RateTable, RateSource> = mutex.withLock {
        val now = Instant.now(clock)
        if (!cacheLoaded) {
            cached = loadCache()
            cacheLoaded = true
        }
        cached?.takeIf { Duration.between(it.fetchedAt, now) < ttl }?.let { return@withLock it.table to RateSource.LIVE }
        val failedRecently = lastFailure?.let { Duration.between(it, now) < retryAfterFailure } ?: false
        if (!failedRecently) {
            val fresh = try {
                Cached(source.fetch().also(::requireUsable), now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailure = now
                log.warn("live exchange rates unavailable: {}", e.toString())
                null
            }
            if (fresh != null) {
                cached = fresh
                lastFailure = null
                saveCache(fresh)
                return@withLock fresh.table to RateSource.LIVE
            }
        }
        cached?.let { it.table to RateSource.CACHE } ?: (FallbackRates.TABLE to RateSource.FALLBACK)
    }

    /** The rate to snapshot for an expense in [currency] in a trip whose base is [base]. */
    suspend fun quote(currency: Currency, base: Currency): Quote {
        if (currency == base) return Quote(BigDecimal.ONE, RateSource.NONE)
        val (table, source) = table()
        return Quote(crossRate(table, currency, base), source)
    }

    /** `GET /rates?base=…`: the worth of 1 unit of every other currency, expressed in [base]. */
    suspend fun rates(base: Currency): RatesDto {
        val (table, source) = table()
        val rates = Currency.entries.filter { it != base }.associate { it.name to crossRate(table, it, base).toPlainString() }
        return RatesDto(base = base, asOf = table.asOf, source = source, rates = rates)
    }

    /** The persisted table, or `null` when there is none or it cannot be used (a bad cache is ignored, never fatal). */
    private suspend fun loadCache(): Cached? = try {
        db.tx {
            val rows = RateCacheTable.selectAll().where { RateCacheTable.base eq PIVOT }.toList()
            val perUsd = rows.mapNotNull { row ->
                Currency.fromCode(row[RateCacheTable.quote])?.let { it to BigDecimal(row[RateCacheTable.rate]) }
            }.toMap()
            if (rows.isEmpty() || !Currency.entries.all { (perUsd[it]?.signum() ?: 0) > 0 }) {
                null
            } else {
                val first = rows.first()
                Cached(RateTable(first[RateCacheTable.asOf], perUsd).also(::requireUsable), Timestamps.parse(first[RateCacheTable.fetchedAt]))
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.warn("ignoring unusable rate cache: {}", e.toString())
        null
    }

    /** Persists a fresh table; a failure only costs the cache after a restart, so it is logged, not propagated. */
    private suspend fun saveCache(fresh: Cached) {
        try {
            db.tx {
                RateCacheTable.deleteWhere { RateCacheTable.base eq PIVOT }
                fresh.table.perUsd.forEach { (currency, value) ->
                    RateCacheTable.insert {
                        it[base] = PIVOT
                        it[quote] = currency.name
                        it[rate] = value.toPlainString()
                        it[asOf] = fresh.table.asOf
                        it[fetchedAt] = Timestamps.format(fresh.fetchedAt)
                        it[rateSource] = RateSource.LIVE.name
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("could not persist the rate cache: {}", e.toString())
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(RateService::class.java)
        private const val PIVOT = "USD"

        /** Rejects a table from which some pair would not give a valid core rate (absurd provider data). */
        private fun requireUsable(table: RateTable) {
            Currency.entries.forEach { currency -> Currency.entries.forEach { base -> crossRate(table, currency, base) } }
        }

        /**
         * Units of [base] per 1 unit of [currency] = `perUsd[base] / perUsd[currency]`, rounded HALF_UP to
         * [RateConverter.MAX_RATE_SCALE] decimals, without trailing zeros (scale ≥ 0, so `1500` stays `1500`).
         */
        fun crossRate(table: RateTable, currency: Currency, base: Currency): BigDecimal {
            if (currency == base) return BigDecimal.ONE
            val rate = table.perUsd.getValue(base)
                .divide(table.perUsd.getValue(currency), RateConverter.MAX_RATE_SCALE, RoundingMode.HALF_UP)
                .normalizedRate()
            check(RateConverter.isValidRate(rate, currency, base)) { "rate $currency→$base out of range: $rate" }
            return rate
        }
    }
}
