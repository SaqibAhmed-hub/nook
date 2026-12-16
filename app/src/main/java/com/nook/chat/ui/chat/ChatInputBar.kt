package com.nook.chat.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nook.chat.R
import com.nook.chat.ui.theme.NookShapes
import java.io.File

/**
 * Composer: photo and camera buttons, a growing text field, and one action
 * button that is Send while idle and Stop while a reply is streaming.
 */
@Composable
fun ChatInputBar(
    isGenerating: Boolean,
    pendingImagePath: String?,
    isImportingImage: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onRemoveImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val canSend = !isGenerating && !isImportingImage && (text.isNotBlank() || pendingImagePath != null)

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = NookShapes.Composer,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(6.dp)) {
            if (pendingImagePath != null || isImportingImage) {
                AttachmentPreview(pendingImagePath, isImportingImage, onRemoveImage)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = onPickImage, enabled = !isGenerating, modifier = Modifier.testTag("attach_image")) {
                    Icon(painterResource(R.drawable.ic_image), contentDescription = stringResource(R.string.input_attach))
                }
                IconButton(onClick = onTakePhoto, enabled = !isGenerating, modifier = Modifier.testTag("take_photo")) {
                    Icon(painterResource(R.drawable.ic_camera), contentDescription = stringResource(R.string.input_camera))
                }
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.input_placeholder)) },
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f).testTag("chat_input"),
                )
                if (isGenerating) {
                    FilledIconButton(
                        onClick = onStop,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.onSurface,
                            contentColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier.padding(4.dp).testTag("stop_button"),
                    ) {
                        Icon(painterResource(R.drawable.ic_stop), contentDescription = stringResource(R.string.input_stop))
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            onSend(text)
                            text = ""
                        },
                        enabled = canSend,
                        modifier = Modifier.padding(4.dp).testTag("send_button"),
                    ) {
                        Icon(painterResource(R.drawable.ic_send), contentDescription = stringResource(R.string.input_send))
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentPreview(path: String?, importing: Boolean, onRemove: () -> Unit) {
    Box(Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp).testTag("pending_image")) {
        if (path != null) {
            AsyncImage(
                model = File(path),
                contentDescription = stringResource(R.string.message_user_image),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(72.dp).clip(NookShapes.Thumbnail),
            )
            SmallFloatingActionButton(
                onClick = onRemove,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(26.dp).testTag("remove_image"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.input_remove_image),
                    modifier = Modifier.size(14.dp),
                )
            }
        } else if (importing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(8.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.input_image_preparing), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
