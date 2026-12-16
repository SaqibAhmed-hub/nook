package com.nook.chat.ui.a2ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.nook.chat.a2ui.A2uiAction
import com.nook.chat.a2ui.A2uiButton
import com.nook.chat.a2ui.A2uiCard
import com.nook.chat.a2ui.A2uiColumn
import com.nook.chat.a2ui.A2uiDivider
import com.nook.chat.a2ui.A2uiList
import com.nook.chat.a2ui.A2uiNode
import com.nook.chat.a2ui.A2uiRow
import com.nook.chat.a2ui.A2uiSurface
import com.nook.chat.a2ui.A2uiText
import com.nook.chat.a2ui.TextVariant
import com.nook.chat.ui.common.InlineMarkdownText

/**
 * Renders an A2UI surface with native Material 3 components. Unknown components
 * are dropped by the parser, so this never executes or displays model-provided code.
 */
@Composable
fun A2uiSurfaceView(
    surface: A2uiSurface,
    onAction: (A2uiAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().testTag("a2ui_surface")) {
        A2uiNodeView(surface.root, onAction)
    }
}

@Composable
private fun A2uiNodeView(node: A2uiNode, onAction: (A2uiAction) -> Unit) {
    when (node) {
        is A2uiText -> InlineMarkdownText(
            text = node.text,
            style = node.variant.style(),
            color = if (node.variant == TextVariant.CAPTION) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
        )
        is A2uiColumn -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            node.children.forEach { A2uiNodeView(it, onAction) }
        }
        is A2uiRow -> Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            node.children.forEach { A2uiNodeView(it, onAction) }
        }
        is A2uiList -> if (node.horizontal) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) { node.children.forEach { A2uiNodeView(it, onAction) } }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                node.children.forEach { A2uiNodeView(it, onAction) }
            }
        }
        is A2uiCard -> OutlinedCard(
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.padding(16.dp)) { node.child?.let { A2uiNodeView(it, onAction) } }
        }
        is A2uiDivider -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        is A2uiButton -> {
            val click = { onAction(node.action) }
            val tag = Modifier.testTag("a2ui_button_${node.id}")
            if (node.primary) Button(onClick = click, modifier = tag) { Text(node.label) }
            else FilledTonalButton(onClick = click, modifier = tag) { Text(node.label) }
        }
    }
}

@Composable
private fun TextVariant.style(): TextStyle = when (this) {
    TextVariant.H1 -> MaterialTheme.typography.headlineSmall
    TextVariant.H2 -> MaterialTheme.typography.titleLarge
    TextVariant.H3 -> MaterialTheme.typography.titleMedium
    TextVariant.H4, TextVariant.H5 -> MaterialTheme.typography.titleSmall
    TextVariant.BODY -> MaterialTheme.typography.bodyMedium
    TextVariant.CAPTION -> MaterialTheme.typography.bodySmall
}
