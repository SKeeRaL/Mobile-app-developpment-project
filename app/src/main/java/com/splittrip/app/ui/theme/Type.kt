package com.splittrip.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.splittrip.app.R

/**
 * Archivo is only published as a variable font (weight and width axes); the four weights of DESIGN §1 are instances of
 * the same file (DECISIONS D-033).
 */
private fun archivo(weight: FontWeight) = Font(
    resId = R.font.archivo,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Archivo = FontFamily(
    archivo(FontWeight.Normal),
    archivo(FontWeight.Medium),
    archivo(FontWeight.Bold),
    archivo(FontWeight.ExtraBold),
)

/** Tabular figures for every money text, so columns of amounts align (DESIGN §1). */
const val TABULAR = "tnum"

@Immutable
data class SplitTripType(
    val display: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val label: TextStyle,
    val money: TextStyle,
    val moneyRow: TextStyle,
)

// Paragraph line breaking balances lines, so a sentence does not end with one word alone on its last line.
// Phrase word breaking keeps Korean words whole (lines break at spaces, as Korean is set); no effect on Latin text.
private val base = TextStyle(
    fontFamily = Archivo,
    lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase),
)

val DefaultType = SplitTripType(
    display = base.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headline = base.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    title = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    body = base.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyStrong = base.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    // +1.2sp tracking at 12sp = 0.1em; callers upper-case the text through stringResource + uppercase().
    label = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.1.em),
    money = base.copy(fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = TABULAR),
    moneyRow = base.copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = TABULAR),
)

/**
 * The type scale for a UI language. Korean has no capitals, so the wide tracking that makes upper-case labels read as
 * labels only spreads Hangul apart: labels lose it (D-051). Without capitals and tracking a 12sp Hangul label also
 * reads lighter than the Latin one, so Korean labels are one step larger (D-061).
 */
fun typeFor(language: String): SplitTripType =
    if (language == "ko") {
        DefaultType.copy(label = DefaultType.label.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.em))
    } else {
        DefaultType
    }

internal val LocalSplitTripType = staticCompositionLocalOf { DefaultType }
