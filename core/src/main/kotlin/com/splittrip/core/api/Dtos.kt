package com.splittrip.core.api

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.SplitMode
import kotlinx.serialization.Serializable

// Wire format shared by the server and the app (SPEC 6). Money fields are integers in minor units, named `…Minor`.
// Dates are ISO-8601 strings: `yyyy-MM-dd` for calendar dates, UTC instants for timestamps. Rates are decimal strings
// so that no precision is lost in JSON (DECISIONS D-016).

// ---------------------------------------------------------------- common

@Serializable
data class HealthDto(val status: String, val version: String, val time: String)

@Serializable
data class ErrorBody(val error: ErrorDetail)

@Serializable
data class ErrorDetail(val code: String, val message: String, val fields: Map<String, String>? = null)

// ---------------------------------------------------------------- auth and profile

@Serializable
data class RegisterRequest(val email: String, val password: String, val displayName: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class UserDto(val id: String, val email: String, val displayName: String, val locale: String, val createdAt: String)

/** Accepted values of the profile `locale` (`system` follows the device). */
val SUPPORTED_LOCALES: Set<String> = setOf("system", "en", "ko", "fr")

@Serializable
data class AuthResponse(val token: String, val user: UserDto)

@Serializable
data class UpdateMeRequest(val displayName: String? = null, val locale: String? = null)

@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

@Serializable
data class DeleteAccountRequest(val password: String)

// ---------------------------------------------------------------- trips and participants

@Serializable
data class TripSummaryDto(
    val id: String,
    val name: String,
    val baseCurrency: Currency,
    val startDate: String? = null,
    val endDate: String? = null,
    val memberCount: Int,
    val totalMinor: Long,
    val myNetMinor: Long,
    val archived: Boolean,
)

@Serializable
data class CreateTripRequest(
    val name: String,
    val baseCurrency: Currency,
    val startDate: String? = null,
    val endDate: String? = null,
    /** Other people of the trip; the caller is added automatically as the first, linked participant. */
    val participantNames: List<String> = emptyList(),
)

/**
 * Partial update: absent fields are left unchanged. `clearDates = true` removes both dates. The base currency can only
 * change while the trip has no expense and no payment (stored base amounts are never recomputed; DECISIONS D-020).
 */
@Serializable
data class UpdateTripRequest(
    val name: String? = null,
    val baseCurrency: Currency? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val clearDates: Boolean = false,
    val archived: Boolean? = null,
)

@Serializable
data class ParticipantDto(val id: String, val name: String, val userId: String? = null)

@Serializable
data class TripDetailDto(
    val id: String,
    val name: String,
    val baseCurrency: Currency,
    val startDate: String? = null,
    val endDate: String? = null,
    val ownerUserId: String,
    val inviteCode: String,
    val archived: Boolean,
    val createdAt: String,
    val participants: List<ParticipantDto>,
)

@Serializable
data class JoinTripRequest(val code: String, val claimParticipantId: String? = null)

@Serializable
data class JoinPreviewRequest(val code: String)

/** A person as seen before joining: no account id, only whether someone already took this place. */
@Serializable
data class JoinPreviewParticipantDto(val id: String, val name: String, val linked: Boolean)

/**
 * What an invite code leads to, so the app can offer "this is me" among the unlinked people before joining
 * (DECISIONS D-041). [myParticipantId] is set when the caller is already in the trip.
 */
@Serializable
data class JoinPreviewDto(
    val tripId: String,
    val name: String,
    val baseCurrency: Currency,
    val startDate: String? = null,
    val endDate: String? = null,
    val participants: List<JoinPreviewParticipantDto>,
    val myParticipantId: String? = null,
)

@Serializable
data class ParticipantRequest(val name: String)

// ---------------------------------------------------------------- expenses

/** `value` is null in EQUAL mode; minor units (EXACT), basis points (PERCENT) or share units (SHARES) otherwise. */
@Serializable
data class SplitInputDto(val participantId: String, val value: Long? = null)

@Serializable
data class ExpenseRequest(
    val title: String,
    val category: Category,
    val amountMinor: Long,
    val currency: Currency,
    val paidByParticipantId: String,
    val mode: SplitMode,
    val splits: List<SplitInputDto>,
    val spentOn: String,
    val note: String? = null,
    /** Manual rate (units of base per 1 unit of [currency]) as a decimal string; sets the source to MANUAL. */
    val rateOverride: String? = null,
    /** A category named by the users (1–30 characters); only with [category] = OTHER, which it refines (D-067). */
    val customCategory: String? = null,
    /**
     * PUT only, optional: the `updatedAt` of the expense as the client last read it. When someone saved it since, the
     * server refuses with `409 EXPENSE_STALE` instead of overwriting their change (optimistic locking, D-072).
     */
    val expectedUpdatedAt: String? = null,
    /**
     * POST only, optional: a UUID the client made once for this form. Sending the same request again (an answer lost on
     * the network, a second tap) returns the expense created the first time instead of a duplicate (D-074).
     */
    val clientRequestId: String? = null,
)

@Serializable
data class ExpenseSplitDto(val participantId: String, val value: Long? = null, val shareMinor: Long, val baseShareMinor: Long)

@Serializable
data class ExpenseDto(
    val id: String,
    val tripId: String,
    val title: String,
    val category: Category,
    val amountMinor: Long,
    val currency: Currency,
    val rate: String,
    val rateSource: RateSource,
    val baseAmountMinor: Long,
    val paidByParticipantId: String,
    val mode: SplitMode,
    val splits: List<ExpenseSplitDto>,
    val spentOn: String,
    val note: String? = null,
    val createdByUserId: String,
    val createdAt: String,
    val updatedAt: String,
    val customCategory: String? = null,
)

// ---------------------------------------------------------------- balances, settlement, payments, summary

@Serializable
data class BalanceDto(val participantId: String, val name: String, val netMinor: Long)

@Serializable
data class BalancesResponse(val baseCurrency: Currency, val balances: List<BalanceDto>)

@Serializable
data class TransferDto(val fromParticipantId: String, val toParticipantId: String, val amountMinor: Long)

@Serializable
data class SettlementDto(
    val baseCurrency: Currency,
    val strategy: SettlementStrategy,
    val transfers: List<TransferDto>,
    val naiveCount: Int,
    val savedCount: Int,
)

@Serializable
data class PaymentRequest(
    val fromParticipantId: String,
    val toParticipantId: String,
    val amountMinor: Long,
    val note: String? = null,
    /** Optional UUID the client made once for this payment: a repeat returns the first payment, not a second one (D-074). */
    val clientRequestId: String? = null,
)

@Serializable
data class PaymentDto(
    val id: String,
    val tripId: String,
    val fromParticipantId: String,
    val toParticipantId: String,
    val amountMinor: Long,
    val note: String? = null,
    val createdByUserId: String,
    val createdAt: String,
)

@Serializable
data class CategoryTotalDto(val category: Category, val totalMinor: Long)

@Serializable
data class SummaryDto(val baseCurrency: Currency, val totalMinor: Long, val categories: List<CategoryTotalDto>)

// ---------------------------------------------------------------- rates

/**
 * `rates[c]` = worth of 1 unit of currency `c` expressed in [base], as a decimal string (SPEC 6 and 8).
 * [source] is LIVE, CACHE or FALLBACK here; MANUAL only ever appears on an expense.
 */
@Serializable
data class RatesDto(val base: Currency, val asOf: String, val source: RateSource, val rates: Map<String, String>)
