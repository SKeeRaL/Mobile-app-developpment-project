package com.splittrip.app.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.core.os.ConfigurationCompat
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
) {
    val locale = currentLocale()
    val text = remember(amountMinor, currency, signed, locale) { MoneyFormat.format(amountMinor, currency, signed, locale) }
    Text(
        text = text,
        style = style.copy(fontFeatureSettings = TABULAR),
        color = color,
        textAlign = textAlign,
        softWrap = true,
        modifier = modifier,
    )
}

@Composable
fun currentLocale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
