package com.nook.chat.ui.setup

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nook.chat.BuildConfig
import com.nook.chat.R
import com.nook.chat.model.ModelState
import com.nook.chat.ui.theme.LocalNookColors
import com.nook.chat.util.formatBytes

@Composable
fun ModelSetupRoute(viewModel: ModelSetupViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    var token by rememberSaveable { mutableStateOf(BuildConfig.HF_TOKEN) }

    // Ask for notification permission so download progress is visible; download either way.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.download(token)
    }
    val startDownload = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.download(token)
        }
    }

    ModelSetupScreen(
        modelName = viewModel.spec.displayName,
        modelSize = formatBytes(viewModel.spec.approxSizeBytes),
        state = state,
        token = token,
        onTokenChange = { token = it },
        freeSpace = formatBytes(viewModel.freeBytes()),
        requiredSpace = formatBytes(viewModel.requiredBytes()),
        hasEnoughSpace = viewModel.hasEnoughSpace(),
        onOpenLicense = { uriHandler.openUri(viewModel.spec.licenseUrl) },
        onDownload = startDownload,
        onCancel = viewModel::cancel,
    )
}

@Composable
fun ModelSetupScreen(
    modelName: String,
    modelSize: String,
    state: ModelState,
    token: String,
    onTokenChange: (String) -> Unit,
    freeSpace: String,
    requiredSpace: String,
    hasEnoughSpace: Boolean,
    onOpenLicense: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    var showToken by rememberSaveable { mutableStateOf(false) }
    val busy = state is ModelState.Downloading || state is ModelState.Queued

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp)
            .testTag("setup_screen"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.setup_body, modelName, modelSize),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // These three are a real sequence, so they are numbered.
        Step(1, stringResource(R.string.setup_step_license)) {
            OutlinedButton(onClick = onOpenLicense) { Text(stringResource(R.string.setup_step_license_action)) }
        }
        Step(2, stringResource(R.string.setup_step_token)) {
            OutlinedTextField(
                value = token,
                onValueChange = onTokenChange,
                label = { Text(stringResource(R.string.setup_token_label)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(
                            painterResource(if (showToken) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                            contentDescription = stringResource(if (showToken) R.string.setup_token_hide else R.string.setup_token_show),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("token_field"),
            )
        }
        Step(3, stringResource(R.string.setup_step_download)) {
            when (state) {
                is ModelState.Downloading -> DownloadProgress(state, onCancel)
                ModelState.Queued -> {
                    Text(stringResource(R.string.setup_waiting), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.setup_cancel)) }
                }
                else -> {
                    if (state is ModelState.Failed) {
                        Text(stringResource(R.string.setup_failed_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                        Text(state.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("setup_error"))
                    }
                    Text(
                        if (hasEnoughSpace) stringResource(R.string.setup_free_space, freeSpace)
                        else stringResource(R.string.setup_not_enough_space, requiredSpace),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasEnoughSpace) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    Text(stringResource(R.string.setup_wifi_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = onDownload,
                        enabled = hasEnoughSpace && token.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("download_button"),
                    ) {
                        Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(if (state is ModelState.Failed) R.string.setup_retry else R.string.setup_download_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, title: String, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = LocalNookColors.current.lantern,
            modifier = Modifier.padding(top = 1.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun DownloadProgress(state: ModelState.Downloading, onCancel: () -> Unit) {
    LinearProgressIndicator(
        progress = { state.fraction },
        modifier = Modifier.fillMaxWidth().height(6.dp).testTag("download_progress"),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.setup_progress, formatBytes(state.downloadedBytes), formatBytes(state.totalBytes)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onCancel) { Text(stringResource(R.string.setup_cancel)) }
    }
}
