package com.nook.chat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nook.chat.di.AppContainer
import com.nook.chat.model.ModelState
import com.nook.chat.ui.chat.ChatRoute
import com.nook.chat.ui.chat.ChatViewModel
import com.nook.chat.ui.setup.ModelSetupRoute
import com.nook.chat.ui.setup.ModelSetupViewModel

/** Shows model setup until the weights are on the device, then the chat. */
@Composable
fun NookRoot(container: AppContainer) {
    val manager = container.modelManager
    val initial = remember { manager.initialState() }
    val modelState by manager.state.collectAsStateWithLifecycle(initialValue = initial)

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (val state = modelState) {
            is ModelState.Ready -> ChatRoute(
                viewModel = viewModel(factory = ChatViewModel.factory(container, state.path)),
            )
            else -> ModelSetupRoute(
                viewModel = viewModel(factory = ModelSetupViewModel.factory(manager)),
            )
        }
    }
}
