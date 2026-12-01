package com.splittrip.app.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.splittrip.app.ui.components.BalanceBar
import com.splittrip.app.ui.components.DialogPanel
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.InitialsSquare
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.ListRow
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SecondaryButton
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SegmentedControl
import com.splittrip.app.ui.components.SelectChip
import com.splittrip.app.ui.components.SplitTripSnackbar
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.TextTabs
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Currency

// Debug-only gallery of the DESIGN §2 components with sample data (rendered by ComponentsScreenshotTest and @Preview).

@Composable
fun GalleryControls() {
    Column(Modifier.fillMaxSize().background(SplitTripTheme.colors.paper)) {
        ScreenHeader(title = "Components", label = "Design system", topLevel = true, actions = {
            InitialsSquare("Erwan Itier", onClick = {}, contentDescription = "Profile")
        })
        TextTabs(listOf("Expenses", "Balances", "Settle up", "People"), selectedIndex = 1, onSelect = {})
        Column(Modifier.padding(horizontal = Space.gutter), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Spacer(Modifier.height(Space.s))
            PrimaryButton("Add expense", onClick = {}, accent = true)
            PrimaryButton("Create account", onClick = {})
            SecondaryButton("Log in", onClick = {})
            Row { TextAction("Mark as paid", onClick = {}); TextAction("Delete", onClick = {}, destructive = true) }
            LabeledTextField(value = "erwan@demo.splittrip", onValueChange = {}, label = "Email")
            LabeledTextField(value = "short", onValueChange = {}, label = "Password", password = true, error = "Use at least 8 characters.")
            SectionLabel("Paid by")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                SelectChip("Erwan", selected = true, onClick = {})
                SelectChip("Noah", selected = false, onClick = {})
                SelectChip("리쥔이", selected = false, onClick = {})
            }
            SegmentedControl(listOf("Equal", "Exact", "Percent", "Shares"), selected = "Exact", onSelect = {}, label = { it })
        }
    }
}

@Composable
fun GalleryData() {
    val colors = SplitTripTheme.colors
    // No LoadingLine here: an infinite animation never lets Robolectric go idle, so every capture would wait for its timeout.
    Column(Modifier.fillMaxSize().background(colors.paper)) {
        Spacer(Modifier.height(Space.s))
        Column(Modifier.padding(horizontal = Space.gutter)) {
            SectionLabel("Total spent · KRW")
            MoneyText(210_000, Currency.KRW, style = SplitTripTheme.type.money, textAlign = androidx.compose.ui.text.style.TextAlign.Start)
        }
        ListRow(title = "Hotel", subtitle = "Paid by Chloe", trailing = { MoneyText(120_000, Currency.KRW) }, onClick = {})
        ListRow(title = "Museum passes", subtitle = "Paid by Noah", trailing = {
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(9_000, Currency.EUR)
                MoneyText(11_111_111, Currency.KRW, color = colors.muted, style = SplitTripTheme.type.body.copy(fontWeight = FontWeight.Normal))
            }
        })
        ListRow(title = "Jeju weekend", subtitle = "12–15 Mar · 3 people", trailing = {
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(-40_000, Currency.KRW, signed = true)
                SectionLabel("You owe")
            }
        })
        Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            listOf("Alice" to -40_000L, "Bob" to -10_000L, "Chloe" to 50_000L).forEach { (name, net) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = SplitTripTheme.type.bodyStrong, color = colors.ink, modifier = Modifier.width(64.dp))
                    BalanceBar(net, 50_000, Modifier.weight(1f))
                    MoneyText(net, Currency.KRW, signed = true, modifier = Modifier.width(110.dp))
                }
            }
        }
        Hairline()
        EmptyState(title = "No trips yet.", message = "Create a trip and add the people you travel with.", actionLabel = "New trip", onAction = {})
        DialogPanel("Delete expense?", "Hotel · ₩120,000 will be removed for everyone.", Modifier.padding(horizontal = Space.gutter)) {
            TextAction("Cancel", {})
            TextAction("Delete", {}, destructive = true)
        }
        Spacer(Modifier.height(Space.m))
        SplitTripSnackbar("Payment recorded", Modifier.fillMaxWidth())
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun GalleryControlsPreview() = SplitTripTheme(darkTheme = false) { GalleryControls() }

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun GalleryDataPreview() = SplitTripTheme(darkTheme = true) { GalleryData() }
