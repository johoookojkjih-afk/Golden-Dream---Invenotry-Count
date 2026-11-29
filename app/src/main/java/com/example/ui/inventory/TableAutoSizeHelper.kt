package com.example.ui.inventory

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Picks the single visually widest string candidate in O(N) without allocations,
 * weighting CJK/wide glyphs higher than ASCII digits and lowercase characters.
 */
internal fun longestVisualCandidate(strings: Sequence<String>, fallback: String = ""): String {
    var best = fallback
    var bestScore = visualScore(fallback)
    for (candidate in strings) {
        val score = visualScore(candidate)
        if (score > bestScore) {
            best = candidate
            bestScore = score
        }
    }
    return best
}

private fun visualScore(text: String): Float {
    if (text.isEmpty()) return 0f
    var score = 0f
    for (i in text.indices) {
        val code = text[i].code
        score += when {
            code > 0x2E7F -> 1.95f
            text[i].isUpperCase() -> 1.20f
            text[i].isDigit() -> 1.05f
            text[i] == '.' || text[i] == ',' || text[i] == ' ' -> 0.55f
            else -> 0.95f
        }
    }
    return score
}

internal fun measureSingleLineDp(
    textMeasurer: TextMeasurer,
    density: Density,
    text: String,
    style: TextStyle,
): Dp {
    if (text.isEmpty()) return 0.dp
    val px = textMeasurer.measure(
        text = AnnotatedString(text),
        style = style,
        maxLines = 1,
        softWrap = false,
    ).size.width
    return with(density) { px.toDp() }
}

internal fun measureFittedColumnDp(
    textMeasurer: TextMeasurer,
    density: Density,
    headerText: String,
    headerStyle: TextStyle,
    contentCandidate: String,
    contentStyle: TextStyle,
    extraPadding: Dp = 8.dp,
    minWidth: Dp = 36.dp,
    maxWidth: Dp = 240.dp,
): Dp {
    val headerDp = measureSingleLineDp(textMeasurer, density, headerText, headerStyle)
    val contentDp = measureSingleLineDp(textMeasurer, density, contentCandidate, contentStyle)
    return (maxOf(headerDp, contentDp) + extraPadding).coerceIn(minWidth, maxWidth)
}
