package com.splittrip.app.ui.expense

import androidx.annotation.StringRes
import com.splittrip.app.R
import com.splittrip.app.ui.format.AmountInput
import com.splittrip.core.Category
import com.splittrip.core.ComputedExpense
import com.splittrip.core.Currency
import com.splittrip.core.ExpenseCalculator
import com.splittrip.core.Money
import com.splittrip.core.RateConverter
import com.splittrip.core.RateSource
import com.splittrip.core.SplitCalculator
import com.splittrip.core.SplitMode
import com.splittrip.core.TextRules
import com.splittrip.core.Validated
import com.splittrip.core.ValidationError
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.RatesDto
import com.splittrip.core.api.SplitInputDto
import com.splittrip.core.api.TripDetailDto
import java.math.BigDecimal
import java.time.LocalDate

/** What the form is about: the trip (people, base currency), today's rates if they loaded, and the expense being edited. */
data class ExpenseContext(val trip: TripDetailDto, val rates: RatesDto?, val original: ExpenseDto?) {
    val base: Currency get() = trip.baseCurrency
}

/** Where the rate of the preview comes from, for the rate row (SPEC 8: the app shows the source). */
sealed interface RateInfo {
    /** Expense in the base currency: no rate row (DECISIONS D-028). */
    data object None : RateInfo

    data class Known(val rate: BigDecimal, val source: RateSource, val asOf: String?, val saved: Boolean) : RateInfo

    /** The rates did not load: the server will choose the rate when the expense is saved. */
    data object Unknown : RateInfo
}

/** Live split: shares in the expense currency; base amounts only when the rate is known. */
data class Preview(val sharesMinor: Map<String, Long>, val baseTotalMinor: Long?, val baseSharesMinor: Map<String, Long>?)

/** "REMAINING" indicator of EXACT (minor units of the expense currency) and PERCENT (basis points). */
data class Remaining(val mode: SplitMode, val value: Long)

/**
 * The typed state of the Add / Edit expense form. Text stays text until it is parsed for the preview or the request, so
 * that what the user typed is never rewritten. Per-person inputs are kept per mode: switching modes and back loses nothing.
 */
data class ExpenseForm(
    val amount: String,
    val currency: Currency,
    val title: String,
    val category: Category,
    val spentOn: LocalDate,
    val payerId: String?,
    val sharedIds: Set<String>,
    val mode: SplitMode,
    val inputs: Map<SplitMode, Map<String, String>>,
    val note: String,
    /** A manual rate typed by the user; `null` = automatic (live/cached, or the rate saved with the expense). */
    val rateOverride: String?,
) {
    fun amountMinor(): Long? = AmountInput.parseMinor(amount, currency)

    fun inputText(participantId: String): String = inputs[mode]?.get(participantId).orEmpty()

    /** The people sharing the expense, in the trip's order. */
    fun shared(context: ExpenseContext): List<String> = context.trip.participants.map { it.id }.filter { it in sharedIds }

    /** Parsed per-person values of the current mode; `null` for EQUAL. A value that does not parse is absent. */
    fun parsedInputs(context: ExpenseContext): Map<String, Long?>? = when (mode) {
        SplitMode.EQUAL -> null
        else -> shared(context).associateWith { parseInput(mode, inputText(it), currency) }
    }

    fun rateInfo(context: ExpenseContext): RateInfo {
        if (currency == context.base) return RateInfo.None
        rateOverride?.let { text ->
            return parseRateInput(text)?.let { RateInfo.Known(it, RateSource.MANUAL, null, saved = false) } ?: RateInfo.Unknown
        }
        val original = context.original
        // PUT keeps the stored rate unless the currency or the date changes (SPEC 6).
        if (original != null && original.currency == currency && original.spentOn == spentOn.toString()) {
            RateConverter.parseRate(original.rate)?.let { return RateInfo.Known(it, original.rateSource, null, saved = true) }
        }
        val rates = context.rates ?: return RateInfo.Unknown
        val rate = rates.rates[currency.name]?.let(RateConverter::parseRate) ?: return RateInfo.Unknown
        return RateInfo.Known(rate, rates.source, rates.asOf, saved = false)
    }

    /** Remaining to allocate in EXACT / PERCENT (values that do not parse count as 0). */
    fun remaining(context: ExpenseContext): Remaining? {
        val values = parsedInputs(context) ?: return null
        // Saturating sum: absurd typed values must not overflow into a "remaining" that looks valid.
        val allocated = values.values.fold(0L) { sum, v -> (BigDecimal.valueOf(sum) + BigDecimal.valueOf(v ?: 0L)).min(MAX_SUM).toLong() }
        return when (mode) {
            SplitMode.EXACT -> Remaining(mode, (amountMinor() ?: 0L) - allocated)
            SplitMode.PERCENT -> Remaining(mode, Money.FULL_BASIS_POINTS - allocated)
            else -> null
        }
    }

    /**
     * The live preview with the same `:core` code the server trusts (SPEC 3): shares in the expense currency and, when
     * the rate is known, in the base currency. `null` while the amount or the inputs do not make a valid split.
     */
    fun preview(context: ExpenseContext): Preview? {
        val amount = amountMinor()?.takeIf { Money.isValidAmount(it) } ?: return null
        val shared = shared(context)
        val inputs = parsedInputs(context)?.let { values -> if (values.values.any { it == null }) return null else values.mapValues { it.value!! } }
        val rate = (rateInfo(context) as? RateInfo.Known)?.rate
        if (rate != null || currency == context.base) {
            val computed: ComputedExpense =
                ExpenseCalculator.compute(amount, currency, context.base, rate ?: BigDecimal.ONE, mode, shared, inputs).getOrNull()
                    ?: return null
            return Preview(computed.sharesMinor, computed.baseTotalMinor, computed.baseSharesMinor)
        }
        val shares = SplitCalculator.split(amount, mode, shared, inputs).getOrNull() ?: return null
        return Preview(shares, baseTotalMinor = null, baseSharesMinor = null)
    }

    /**
     * Whether dropping the manual rate would change anything. Editing an expense saved with a manual rate keeps that rate
     * on the server unless the currency or the date changes (SPEC 6 PUT), so "use the automatic rate" is not offered then
     * (DECISIONS D-045): the user changes the rate itself instead.
     */
    fun canUseAutomaticRate(context: ExpenseContext): Boolean {
        if (rateOverride == null) return false
        val original = context.original ?: return true
        return !(original.rateSource == RateSource.MANUAL && original.currency == currency && original.spentOn == spentOn.toString())
    }

    /** The amount in the base currency (SPEC 4.4); it depends only on amount and rate, not on how it is split. */
    fun baseTotal(context: ExpenseContext): Long? {
        val amount = amountMinor()?.takeIf { Money.isValidAmount(it) } ?: return null
        val rate = (rateInfo(context) as? RateInfo.Known)?.rate ?: return null
        return RateConverter.toBaseMinor(amount, currency, context.base, rate).getOrNull()
    }

    /** Client-side checks before calling the server; the same rules, so a valid form is accepted. */
    fun validate(context: ExpenseContext): FormErrors {
        val amount = amountMinor()
        val amountError = when {
            amount == null -> R.string.error_amount_invalid
            !Money.isValidAmount(amount) -> R.string.error_amount_range
            else -> null
        }
        val title = title.trim()
        val titleError = when {
            TextRules.isName(title, TextRules.TITLE_MAX) -> null
            title.isNotEmpty() && TextRules.hasInvisible(title) -> R.string.error_text_invisible
            else -> R.string.error_expense_title
        }
        val payerError = if (payerId == null || context.trip.participants.none { it.id == payerId }) R.string.error_payer_required else null
        val note = note.trim()
        val noteError = when {
            !TextRules.isNoteLength(note) -> R.string.error_note_long
            !TextRules.isNoteText(note) -> R.string.error_text_invisible
            else -> null
        }
        val rateError = rateOverride?.let { text ->
            val rate = parseRateInput(text)
            if (rate == null || !RateConverter.isValidRate(rate, currency, context.base)) R.string.error_rate_invalid else null
        }
        var splitError = splitError(context)
        var baseError: Int? = null
        if (amountError == null && splitError == null && rateError == null) {
            val rate = (rateInfo(context) as? RateInfo.Known)?.rate
            if (rate != null || currency == context.base) {
                val inputs = parsedInputs(context)?.mapValues { it.value!! }
                val result = ExpenseCalculator.compute(amount!!, currency, context.base, rate ?: BigDecimal.ONE, mode, shared(context), inputs)
                (result as? Validated.Invalid)?.error?.let { error ->
                    if (error is ValidationError.BaseAmountOutOfRange) baseError = R.string.error_amount_range else splitError = error.messageRes()
                }
            }
        }
        return FormErrors(
            amount = amountError ?: baseError,
            title = titleError,
            payer = payerError,
            split = splitError,
            rate = rateError,
            note = noteError,
        )
    }

    private fun splitError(context: ExpenseContext): Int? {
        if (sharedIds.isEmpty() || shared(context).isEmpty()) return R.string.error_split_none
        val values = parsedInputs(context) ?: return null
        if (values.values.any { it == null }) return R.string.error_split_input
        val amount = amountMinor() ?: return null
        val inputs = values.mapValues { it.value!! }
        return (SplitCalculator.split(amount.coerceIn(Money.MIN_AMOUNT_MINOR, Money.MAX_AMOUNT_MINOR), mode, shared(context), inputs)
            as? Validated.Invalid)?.error?.messageRes()
    }

    fun toRequest(context: ExpenseContext): ExpenseRequest {
        val values = parsedInputs(context)
        return ExpenseRequest(
            title = title.trim(),
            category = category,
            amountMinor = amountMinor() ?: 0L,
            currency = currency,
            paidByParticipantId = payerId.orEmpty(),
            mode = mode,
            splits = shared(context).map { SplitInputDto(it, values?.get(it)) },
            spentOn = spentOn.toString(),
            note = note.trim().ifEmpty { null },
            rateOverride = rateOverride?.let { parseRateInput(it) }?.toPlainString(),
        )
    }

    companion object {
        private val MAX_SUM = BigDecimal.valueOf(Long.MAX_VALUE / 2)

        /** A new expense: paid by me, shared by everyone, equal split, today, in [currency]. */
        fun new(context: ExpenseContext, myParticipantId: String?, currency: Currency, today: LocalDate) = ExpenseForm(
            amount = "",
            currency = currency,
            title = "",
            category = Category.OTHER,
            spentOn = today,
            payerId = myParticipantId ?: context.trip.participants.firstOrNull()?.id,
            sharedIds = context.trip.participants.map { it.id }.toSet(),
            mode = SplitMode.EQUAL,
            inputs = emptyMap(),
            note = "",
            rateOverride = null,
        )

        /** The edit form of [expense], with its values written back as editable text. */
        fun of(expense: ExpenseDto): ExpenseForm = ExpenseForm(
            amount = AmountInput.formatMinor(expense.amountMinor, expense.currency),
            currency = expense.currency,
            title = expense.title,
            category = expense.category,
            spentOn = LocalDate.parse(expense.spentOn),
            payerId = expense.paidByParticipantId,
            sharedIds = expense.splits.map { it.participantId }.toSet(),
            mode = expense.mode,
            inputs = if (expense.mode == SplitMode.EQUAL) {
                emptyMap()
            } else {
                mapOf(expense.mode to expense.splits.associate { it.participantId to formatInput(expense.mode, it.value ?: 0L, expense.currency) })
            },
            note = expense.note.orEmpty(),
            rateOverride = if (expense.rateSource == RateSource.MANUAL) expense.rate else null,
        )

        /** A typed rate: like amounts, one `,` may be the decimal mark (French keypads); then the core rate syntax. */
        fun parseRateInput(text: String): BigDecimal? {
            val trimmed = text.trim()
            val normalized = if (trimmed.count { it == ',' } == 1 && '.' !in trimmed) trimmed.replace(',', '.') else trimmed
            return RateConverter.parseRate(normalized)
        }

        fun parseInput(mode: SplitMode, text: String, currency: Currency): Long? = when (mode) {
            SplitMode.EQUAL -> null
            SplitMode.EXACT -> AmountInput.parseMinor(text, currency)
            SplitMode.PERCENT -> AmountInput.parseBasisPoints(text)
            SplitMode.SHARES -> AmountInput.parseWhole(text)
        }

        fun formatInput(mode: SplitMode, value: Long, currency: Currency): String = when (mode) {
            SplitMode.EQUAL -> ""
            SplitMode.EXACT -> AmountInput.formatMinor(value, currency)
            SplitMode.PERCENT -> AmountInput.formatBasisPoints(value)
            SplitMode.SHARES -> value.toString()
        }
    }
}

/** Field errors of the form; [isEmpty] = the request can be sent. */
data class FormErrors(
    @param:StringRes val amount: Int? = null,
    @param:StringRes val title: Int? = null,
    @param:StringRes val payer: Int? = null,
    @param:StringRes val split: Int? = null,
    @param:StringRes val rate: Int? = null,
    @param:StringRes val note: Int? = null,
) {
    val isEmpty: Boolean get() = listOf(amount, title, payer, split, rate, note).all { it == null }
}

@StringRes
fun ValidationError.messageRes(): Int = when (this) {
    is ValidationError.AmountOutOfRange, ValidationError.BaseAmountOutOfRange -> R.string.error_amount_range
    ValidationError.NoParticipants -> R.string.error_split_none
    is ValidationError.ExactSumMismatch -> R.string.error_split_exact
    is ValidationError.PercentSumMismatch -> R.string.error_split_percent
    is ValidationError.NonPositiveShares -> R.string.error_split_shares
    is ValidationError.InvalidRate -> R.string.error_rate_invalid
    is ValidationError.NegativeInput, is ValidationError.MissingInput, is ValidationError.InputsMismatch,
    is ValidationError.DuplicateParticipant, ValidationError.InputsNotAllowed, ValidationError.SamePayerAndPayee,
    -> R.string.error_split_input
}
