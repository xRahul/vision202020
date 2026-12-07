package `in`.rahulja.vision202020.ui

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue

/**
 * Fails when a label is narrower than its natural single-line width. A squeezed label wraps
 * (the "last letter drops to the next line" defect) or gets clipped, and both show up as a
 * node narrower than the text needs.
 */
@OptIn(ExperimentalTextApi::class)
fun ComposeTestRule.assertLabelFitsOnOneLine(
    label: String,
    style: TextStyle,
    measurer: TextMeasurer
) {
    val naturalWidth = measurer.measure(AnnotatedString(label), style).size.width
    val labelNode = onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(
        "\"$label\" is ${labelNode.size.width}px wide but needs ${naturalWidth}px - " +
            "label is squeezed, wrapped or clipped",
        labelNode.size.width >= naturalWidth - 1
    )
}

fun ComposeTestRule.assertTouchTargetAtLeast(
    node: SemanticsNodeInteraction,
    description: String,
    minDp: Int = 48
) {
    val semantics = node.fetchSemanticsNode()
    val minPx = with(density) { minDp.dp.toPx() }
    assertTrue(
        "\"$description\" touch target is ${semantics.size.width}x${semantics.size.height}px, " +
            "needs at least ${minPx}px",
        semantics.size.width >= minPx && semantics.size.height >= minPx
    )
}
