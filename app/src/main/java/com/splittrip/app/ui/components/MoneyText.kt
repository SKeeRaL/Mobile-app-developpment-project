package com.splittrip.app.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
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
    if (fitWidth) {
        BasicText(
            text = text,
            style = style.copy(fontFeatureSettings = TABULAR, color = color, textAlign = textAlign),
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.5f, maxFontSize = style.fontSize),
            modifier = modifier,
        )
        return
    }
    Text(
        text = text,
        style = style.copy(fontFeatureSettings = TABULAR),
        color = color,
        textAlign = textAlign,
        softWrap = true,
        modifier = modifier,
    )
}

/** The UI locale, observed so that formatting updates when the user switches language. */
@Composable
fun currentLocale(): Locale = LocalLocale.current.platformLocale
