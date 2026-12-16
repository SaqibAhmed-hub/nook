package com.nook.chat.di

import android.app.Application
import com.nook.chat.data.cache.ResponseCache
import com.nook.chat.data.cache.RoomResponseCache
import com.nook.chat.data.image.FileImageStore
import com.nook.chat.data.image.ImageStore
import com.nook.chat.data.local.NookDatabase
import com.nook.chat.data.repository.ChatRepository
import com.nook.chat.data.repository.RoomChatRepository
import com.nook.chat.llm.LiteRtLlmEngine
import com.nook.chat.llm.LlmEngine
import com.nook.chat.model.ModelCatalog
import com.nook.chat.model.ModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency container. Everything here is app-scoped so the model
 * stays loaded across screens and configuration changes.
 */
class AppContainer(private val app: Application) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: NookDatabase by lazy { NookDatabase.build(app) }

    val chatRepository: ChatRepository by lazy {
        RoomChatRepository(database.conversationDao(), database.messageDao())
    }

    val responseCache: ResponseCache by lazy {
        RoomResponseCache(database.responseCacheDao())
    }

    val imageStore: ImageStore by lazy { FileImageStore(app) }

    val modelManager: ModelManager by lazy { ModelManager(app, ModelCatalog.default) }

    val llmEngine: LlmEngine by lazy { LiteRtLlmEngine(app, ModelCatalog.default.id) }

    fun prewarmEngineIfModelPresent() {
        if (modelManager.isModelReady()) {
            val path = modelManager.modelFile.absolutePath
            appScope.launch { llmEngine.load(path) }
        }
    }
}
