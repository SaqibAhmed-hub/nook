package com.nook.chat.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nook.chat.R
import com.nook.chat.a2ui.A2uiAction
import com.nook.chat.a2ui.ResponseParser
import com.nook.chat.a2ui.ResponseSegment
import com.nook.chat.domain.ChatMessage
import com.nook.chat.domain.Role
import com.nook.chat.ui.a2ui.A2uiSurfaceView
import com.nook.chat.ui.common.LanternDot
import com.nook.chat.ui.common.MarkdownText
import com.nook.chat.ui.theme.LocalNookColors
import com.nook.chat.ui.theme.NookShapes
import java.io.File

@Composable
fun MessageItem(
    message: ChatMessage,
    onA2uiAction: (A2uiAction) -> Unit,
    modifier: Modifier = Modifier,
    /** Pre-parsed reply (with repeated cards removed); parsed here when null. */
    segments: List<ResponseSegment>? = null,
) {
    when (message.role) {
        Role.USER -> UserMessage(message, modifier)
        Role.ASSISTANT -> AssistantMessage(
            text = message.text,
            streaming = false,
            onA2uiAction = onA2uiAction,
            modifier = modifier,
            segments = segments,
            footer = { AssistantFooter(message) },
        )
    }
}

@Composable
fun UserMessage(message: ChatMessage, modifier: Modifier = Modifier) {
    val colors = LocalNookColors.current
    Column(
        modifier = modifier.fillMaxWidth().testTag("user_message"),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        message.imagePath?.let { path ->
            val description = stringResource(R.string.message_user_image)
            AsyncImage(
                model = File(path),
                contentDescription = description,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .sizeIn(maxWidth = 220.dp, maxHeight = 220.dp)
                    .clip(NookShapes.Thumbnail),
            )
        }
        if (message.text.isNotBlank()) {
            Box(
                Modifier
                    .widthIn(max = 320.dp)
                    .background(colors.userBubble, NookShapes.UserBubble)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                SelectionContainer {
                    Text(message.text, style = MaterialTheme.typography.bodyLarge, color = colors.onUserBubble)
                }
            }
        }
    }
}

/**
 * Assistant replies are laid out like a document (no bubble): long answers and
 * A2UI cards get the full width, and the user's bubbles stay easy to scan.
 */
@Composable
fun AssistantMessage(
    text: String,
    streaming: Boolean,
    onA2uiAction: (A2uiAction) -> Unit,
    modifier: Modifier = Modifier,
    segments: List<ResponseSegment>? = null,
    hideSignatures: Set<String> = emptySet(),
    footer: @Composable () -> Unit = {},
) {
    val parsed = remember(text, streaming, hideSignatures, segments) {
        segments ?: ResponseParser.parse(text, streaming, hideSignatures)
    }
    Column(
        modifier = modifier.fillMaxWidth().testTag(if (streaming) "streaming_message" else "assistant_message"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (streaming && parsed.isEmpty()) {
            LanternDot()
        }
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                parsed.forEach { segment ->
                    when (segment) {
                        is ResponseSegment.Markdown -> MarkdownText(segment.text)
                        is ResponseSegment.Ui -> A2uiSurfaceView(segment.surface, onA2uiAction)
                        ResponseSegment.PendingUi -> BuildingLayout()
                    }
                }
            }
        }
        if (streaming && parsed.isNotEmpty() && parsed.last() !is ResponseSegment.PendingUi) {
            LanternDot()
        }
        footer()
    }
}

@Composable
private fun BuildingLayout() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("a2ui_pending"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LanternDot(size = 7.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.message_building_layout),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AssistantFooter(message: ChatMessage) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        when {
            message.fromCache -> CacheBadge()
            message.stoppedEarly -> Text(
                stringResource(R.string.message_stopped),
                style = MaterialTheme.typography.labelMedium,
                color = muted,
            )
            message.totalMs != null -> Text(
                text = stringResource(
                    R.string.message_timing,
                    seconds(message.firstTokenMs ?: message.totalMs),
                    seconds(message.totalMs),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                modifier = Modifier.testTag("message_timing"),
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = { clipboard.setText(AnnotatedString(ResponseParser.plainText(message.text))) },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_copy),
                contentDescription = stringResource(R.string.message_copy),
                tint = muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun CacheBadge() {
    val lantern = LocalNookColors.current.lantern
    val label = stringResource(R.string.message_from_cache)
    Row(
        modifier = Modifier
            .background(lantern.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("cache_badge"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_bolt), contentDescription = null, tint = lantern, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun seconds(ms: Long): String = stringResource(R.string.seconds_format, ms / 1000.0)
