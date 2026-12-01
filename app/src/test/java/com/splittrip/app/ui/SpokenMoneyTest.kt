package com.splittrip.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Currency
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M6 accessibility: TalkBack reads amounts as words ("minus 40,000 won"), with the currency name agreeing in number. */
@RunWith(RobolectricTestRunner::class)
class SpokenMoneyTest {
    @get:Rule
    val compose = createComposeRule()

    private fun assertSpoken(expected: String, amountMinor: Long, currency: Currency, signed: Boolean = false) {
        compose.setContent { SplitTripTheme { MoneyText(amountMinor, currency, signed = signed) } }
        compose.onNodeWithContentDescription(expected).assertExists()
    }

    @Test
    @Config(qualifiers = "en")
    fun english() {
        assertSpoken("minus 40,000 won", -40_000, Currency.KRW)
    }

    @Test
    @Config(qualifiers = "en")
    fun `english signed plural`() {
        assertSpoken("plus 12.50 euros", 1_250, Currency.EUR, signed = true)
    }

    @Test
    @Config(qualifiers = "en")
    fun `english singular drops the zero cents`() {
        assertSpoken("1 US dollar", 100, Currency.USD)
    }

    @Test
    @Config(qualifiers = "en")
    fun `english fraction is plural`() {
        assertSpoken("1.50 pounds", 150, Currency.GBP)
    }

    @Test
    @Config(qualifiers = "en")
    fun `english zero has no sign`() {
        assertSpoken("0 yen", 0, Currency.JPY, signed = true)
    }

    @Test
    @Config(qualifiers = "fr")
    fun french() {
        // French groups digits with a narrow no-break space (U+202F).
        assertSpoken("moins 40 000 wons", -40_000, Currency.KRW)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `french fraction below two is singular`() {
        assertSpoken("1,50 euro", 150, Currency.EUR)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `french whole millions`() {
        assertSpoken("2 000 000 d’euros", 200_000_000, Currency.EUR)
    }

    @Test
    @Config(qualifiers = "ko")
    fun korean() {
        assertSpoken("마이너스 40,000원", -40_000, Currency.KRW)
    }
}
