package com.splittrip.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.SplitTripTheme

/** 1dp `rule` hairline: the default separator (DESIGN §1, no elevation anywhere). */
@Composable
fun Hairline(modifier: Modifier = Modifier) = Rule(Size.hairline, SplitTripTheme.colors.rule, modifier)

/** 2dp `ink` rule for emphasis (top of panels and top-level headers, like the deck's columns). */
@Composable
fun EmphasisRule(modifier: Modifier = Modifier) = Rule(Size.emphasisRule, SplitTripTheme.colors.ink, modifier)

@Composable
fun Rule(thickness: Dp, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(thickness).background(color))
}
