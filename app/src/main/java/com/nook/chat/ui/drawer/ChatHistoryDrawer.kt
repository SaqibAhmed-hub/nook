package com.nook.chat.ui.drawer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nook.chat.R
import com.nook.chat.domain.Conversation
import com.nook.chat.domain.HistoryGroup
import com.nook.chat.domain.groupConversations

@Composable
fun ChatHistoryDrawer(
    conversations: List<Conversation>,
    activeConversationId: Long?,
    onNewChat: () -> Unit,
    onSelect: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis(),
) {
    var pendingDelete by remember { mutableStateOf<Conversation?>(null) }
    val groups = remember(conversations, nowMillis) { groupConversations(conversations, nowMillis) }

    ModalDrawerSheet(modifier = modifier.testTag("history_drawer")) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
            Text(stringResource(R.string.drawer_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onNewChat, modifier = Modifier.fillMaxWidth().testTag("drawer_new_chat")) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.chat_new))
            }
        }
        if (conversations.isEmpty()) {
            Text(
                stringResource(R.string.drawer_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            groups.forEach { (group, items) ->
                item(key = "header-$group") {
                    Text(
                        text = stringResource(group.labelRes()),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 6.dp),
                    )
                }
                items(items, key = { it.id }) { conversation ->
                    NavigationDrawerItem(
                        label = {
                            Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        selected = conversation.id == activeConversationId,
                        onClick = { onSelect(conversation.id) },
                        badge = {
                            IconButton(
                                onClick = { pendingDelete = conversation },
                                modifier = Modifier.size(32.dp).testTag("delete_${conversation.id}"),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_delete),
                                    contentDescription = stringResource(R.string.drawer_delete),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("conversation_${conversation.id}"),
                    )
                }
            }
        }
    }

    pendingDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.drawer_delete_title)) },
            text = { Text(stringResource(R.string.drawer_delete_body, conversation.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(conversation.id)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete"),
                ) { Text(stringResource(R.string.drawer_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.drawer_delete_cancel)) }
            },
        )
    }
}

private fun HistoryGroup.labelRes(): Int = when (this) {
    HistoryGroup.TODAY -> R.string.drawer_group_today
    HistoryGroup.YESTERDAY -> R.string.drawer_group_yesterday
    HistoryGroup.PREVIOUS_WEEK -> R.string.drawer_group_week
    HistoryGroup.OLDER -> R.string.drawer_group_older
}
