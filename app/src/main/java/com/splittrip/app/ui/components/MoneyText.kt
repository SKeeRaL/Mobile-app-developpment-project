package com.splittrip.app.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.splittrip.app.R
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.theme.TABULAR
import com.splittrip.core.Currency
import java.util.Locale

/**
 * DESIGN §2 MoneyText: locale grouping, symbol first, U+2212 minus, `+` when [signed], always tabular figures and never
 * truncated (it may wrap, it is never ellipsised).
 */
@Composable
fun MoneyText(
    amountMinor: Long,
    currency: Currency,
    modifier: Modifier = Modifier,
    signed: Boolean = false,
    style: TextStyle = SplitTripTheme.type.moneyRow,
    color: Color = SplitTripTheme.colors.ink,
    textAlign: TextAlign = TextAlign.End,
    /**
     * Hero amounts: kept on one line, the font steps down (to half size) when the number is wider than the space,
     * instead of breaking it between two digits.
     */
    fitWidth: Boolean = false,
) {
    val locale = currentLocale()
    val text = remember(amountMinor, currency, signed, locale) { MoneyFormat.format(amountMinor, currency, signed, locale) }
    // TalkBack hears words ("minus 40,000 won"), never a symbol it may skip or a U+2212 it may not pronounce.
    val spoken = spokenMoney(amountMinor, currency, signed)
    val semantics = modifier.semantics { contentDescription = spoken }
    if (fitWidth) {
        BasicText(
            text = text,
            style = style.copy(fontFeatureSettings = TABULAR, color = color, textAlign = textAlign),
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.5f, maxFontSize = style.fontSize),
            modifier = semantics,
        )
        return
    }
    Text(
        text = text,
        style = style.copy(fontFeatureSettings = TABULAR),
        color = color,
        textAlign = textAlign,
        softWrap = true,
        modifier = semantics,
    )
}

/**
 * An amount as words for screen readers: "minus 40,000 won", "12.50 euros", "plus 50,000 won" when [signed]
 * (en/ko/fr currency names are plural resources; zero never has a sign word, like [MoneyFormat.format]).
 * [magnitudeOnly] drops the sign word, for sentences whose words already say the direction ("You owe 40,000 won").
 */
@Composable
fun spokenMoney(amountMinor: Long, currency: Currency, signed: Boolean = false, magnitudeOnly: Boolean = false): String {
    val number = MoneyFormat.spokenNumber(amountMinor, currency, currentLocale())
    val words = pluralStringResource(currencyName(currency), MoneyFormat.pluralQuantity(amountMinor, currency), number)
    return when {
        magnitudeOnly -> words
        amountMinor < 0 -> stringResource(R.string.money_spoken_minus, words)
        amountMinor > 0 && signed -> stringResource(R.string.money_spoken_plus, words)
        else -> words
    }
}

private fun currencyName(currency: Currency): Int = when (currency) {
    Currency.KRW -> R.plurals.currency_krw
    Currency.JPY -> R.plurals.currency_jpy
    Currency.USD -> R.plurals.currency_usd
    Currency.EUR -> R.plurals.currency_eur
    Currency.GBP -> R.plurals.currency_gbp
    Currency.CNY -> R.plurals.currency_cny
}

/** The UI locale, observed so that formatting updates when the user switches language. */
@Composable
fun currentLocale(): Locale = LocalLocale.current.platformLocale
