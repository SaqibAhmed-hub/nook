package com.nook.chat.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nook.chat.model.ModelManager
import com.nook.chat.model.ModelSpec
import com.nook.chat.model.ModelState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class ModelSetupViewModel(private val manager: ModelManager) : ViewModel() {

    val spec: ModelSpec get() = manager.spec

    val state: StateFlow<ModelState> =
        manager.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), manager.initialState())

    fun freeBytes(): Long = manager.freeBytes()
    fun requiredBytes(): Long = manager.requiredFreeBytes()
    fun hasEnoughSpace(): Boolean = manager.hasEnoughSpace()

    fun download(token: String) = manager.startDownload(token)
    fun cancel() = manager.cancelDownload()

    companion object {
        fun factory(manager: ModelManager): ViewModelProvider.Factory = viewModelFactory {
            initializer { ModelSetupViewModel(manager) }
        }
    }
}
